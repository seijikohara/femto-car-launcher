package io.github.seijikohara.femto.data.infopanel

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** The outcome of one call from a source, as [InfoPanelProvider] reports it back. */
internal sealed interface PublishResult {
    /** Accepted and shown. */
    data object Ok : PublishResult

    /** Accepted and kept, but not shown until the driver approves the app in Settings. */
    data object PendingApproval : PublishResult

    /** The driver refused this app; nothing was kept. */
    data object Denied : PublishResult

    /** Too many calls; nothing was kept. The source may retry after [retryAfterMs]. */
    data class RateLimited(
        val retryAfterMs: Long,
    ) : PublishResult

    /** The source or its channel would exceed [InfoLimits.MAX_SOURCES] / [InfoLimits.MAX_CHANNELS_PER_APP]. */
    data object TooManySources : PublishResult

    data class Invalid(
        val message: String,
    ) : PublishResult
}

/**
 * The process-wide, in-memory state of the info panel: what each source published, plus the per-app publish rate
 * budget. Nothing is persisted: a source republishes when the launcher asks it to after a restart (see
 * [InfoPanelContract.ACTION_REFRESH]), and a value from before a restart would be of unknown age anyway.
 *
 * Calls arrive on binder threads, so every mutation goes through [MutableStateFlow.update] or the bucket lock.
 */
internal class InfoPanelStore(
    private val clocks: InfoClocks,
    // The driver's decision for an app; read on every call, so a change in Settings applies to the next publish.
    private val approvalOf: (packageName: String) -> SourceApproval,
) {
    private val state = MutableStateFlow<Map<SourceId, InfoSource>>(emptyMap())
    private val buckets = HashMap<String, TokenBucket>()

    /** Every held source, approved or pending, with expired values left in (readers age them; see [infoPanelSnapshots]). */
    val sources: StateFlow<Map<SourceId, InfoSource>> = state.asStateFlow()

    fun publish(
        packageName: String,
        json: String,
    ): PublishResult =
        gate(packageName) { approval ->
            val update =
                try {
                    parseInfoPayload(json, clocks)
                } catch (e: InvalidPayloadException) {
                    return@gate PublishResult.Invalid(e.message.orEmpty())
                }
            val id = SourceId(packageName, update.channel)
            var admitted = true
            state.update { current ->
                val nowMs = clocks.elapsedRealtimeMs()
                admitted = id in current || admits(current, packageName)
                if (!admitted) return@update current
                val base = current[id]?.withoutExpired(nowMs)?.takeUnless { update.replace }
                current + (id to merged(id, base, update))
            }
            when {
                !admitted -> PublishResult.TooManySources
                approval == SourceApproval.APPROVED -> PublishResult.Ok
                else -> PublishResult.PendingApproval
            }
        }

    /** Drops the named entry and line keys of one channel; unknown keys are ignored. */
    fun remove(
        packageName: String,
        channel: String,
        keys: Set<String>,
    ): PublishResult =
        gate(packageName) { approval ->
            state.update { current ->
                current[SourceId(packageName, channel)]?.let { source ->
                    current +
                        (
                            source.id to
                                source.copy(
                                    entries = source.entries.filterNot { it.key in keys },
                                    lines = source.lines.filterNot { it.key in keys },
                                )
                        )
                } ?: current
            }
            if (approval == SourceApproval.APPROVED) PublishResult.Ok else PublishResult.PendingApproval
        }

    /** Drops one channel, or every channel of the app when [channel] is null. */
    fun clear(
        packageName: String,
        channel: String?,
    ): PublishResult =
        gate(packageName) { approval ->
            forget(packageName, channel)
            if (approval == SourceApproval.APPROVED) PublishResult.Ok else PublishResult.PendingApproval
        }

    /** Drops an app's data without a call from it: the driver denied it, or it was uninstalled. */
    fun forget(
        packageName: String,
        channel: String? = null,
    ) = state.update { current ->
        current.filterKeys { it.packageName != packageName || (channel != null && it.channel != channel) }
    }

    // Denial is checked before the rate budget so a denied app cannot drain anything; the budget is checked before
    // parsing so a flood costs no JSON work.
    private inline fun gate(
        packageName: String,
        block: (SourceApproval) -> PublishResult,
    ): PublishResult {
        val approval = approvalOf(packageName)
        if (approval == SourceApproval.DENIED) return PublishResult.Denied
        val retryAfter =
            synchronized(buckets) {
                buckets
                    .getOrPut(
                        packageName,
                    ) { TokenBucket(clocks.elapsedRealtimeMs()) }
                    .take(clocks.elapsedRealtimeMs())
            }
        return if (retryAfter > 0) PublishResult.RateLimited(retryAfter) else block(approval)
    }

    private fun admits(
        current: Map<SourceId, InfoSource>,
        packageName: String,
    ): Boolean =
        current.size < InfoLimits.MAX_SOURCES &&
            current.keys.count { it.packageName == packageName } < InfoLimits.MAX_CHANNELS_PER_APP

    private fun merged(
        id: SourceId,
        base: InfoSource?,
        update: InfoUpdate,
    ): InfoSource =
        InfoSource(
            id = id,
            title = update.title ?: base?.title,
            entries = mergeByKey(base?.entries.orEmpty(), update.entries, InfoEntry::key).take(InfoLimits.MAX_ENTRIES),
            lines = mergeByKey(base?.lines.orEmpty(), update.lines, InfoLine::key).take(InfoLimits.MAX_LINES),
            openings = update.openings ?: base?.openings,
        )

    private fun <T> mergeByKey(
        base: List<T>,
        incoming: List<T>,
        key: (T) -> String,
    ): List<T> = (incoming.map(key).toSet()).let { replaced -> base.filterNot { key(it) in replaced } + incoming }
}

/**
 * Allows [InfoLimits.PUBLISH_RATE_PER_SECOND] calls per second with a burst of [InfoLimits.PUBLISH_BURST]. The
 * panel redraws at a fixed pace regardless, so the budget only stops a runaway source from costing binder and parse
 * time; a well-behaved source sends on change, at most a few times per second.
 */
private class TokenBucket(
    private var lastRefillMs: Long,
) {
    private var tokens = InfoLimits.PUBLISH_BURST.toDouble()

    /** Takes one token and returns 0, or returns how long until one is available. */
    fun take(nowMs: Long): Long {
        val rate = InfoLimits.PUBLISH_RATE_PER_SECOND / 1_000.0
        tokens =
            (tokens + (nowMs - lastRefillMs).coerceAtLeast(0) * rate).coerceAtMost(InfoLimits.PUBLISH_BURST.toDouble())
        lastRefillMs = nowMs
        return if (tokens >= 1) {
            tokens -= 1
            0
        } else {
            ((1 - tokens) / rate).toLong().coerceAtLeast(1)
        }
    }
}
