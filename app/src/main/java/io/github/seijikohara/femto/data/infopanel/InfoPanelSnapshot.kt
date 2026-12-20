package io.github.seijikohara.femto.data.infopanel

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.transformLatest

/**
 * What the dashboard draws: the approved sources with values that have not expired at [nowMs], and how many apps
 * hold data that waits for the driver's approval ([pendingApps]), which the empty card points to.
 */
internal data class InfoPanelSnapshot(
    val nowMs: Long,
    val sources: List<ShownSource>,
    val pendingApps: Int = 0,
) {
    val isEmpty: Boolean get() = sources.isEmpty()

    companion object {
        val Empty = InfoPanelSnapshot(nowMs = 0, sources = emptyList())
    }
}

/** One source as the panel shows it, its items in the source's own `order`. */
internal data class ShownSource(
    val id: SourceId,
    val title: String,
    val entries: List<InfoEntry>,
    val lines: List<InfoLine>,
    val openings: InfoOpenings?,
) {
    /** The most urgent fresh severity in this source; a stale value no longer raises the alarm by itself. */
    fun topSeverity(nowMs: Long): InfoSeverity =
        (
            entries.map { it.severity to it.validity } +
                lines.map { it.severity to it.validity } +
                listOfNotNull(openings?.let { it.severity to it.validity })
        ).filter { (_, validity) -> validity.freshness(nowMs) == Freshness.FRESH }
            .minOfOrNull { (severity, _) -> severity } ?: InfoSeverity.INFO
}

/** The panel redraws at most this often however fast sources publish: a glance target, not a gauge. */
internal const val INFO_PANEL_FRAME_MS = 500L

/** While a value shows stale with its age, the panel re-ages it this often. */
internal const val INFO_PANEL_STALE_TICK_MS = 30_000L

/**
 * Turns the store's raw state into paced [InfoPanelSnapshot]s: re-evaluated when a source publishes, when a value
 * crosses from fresh to stale or stale to expired, and every [INFO_PANEL_STALE_TICK_MS] while something is stale; and
 * never more often than every [INFO_PANEL_FRAME_MS].
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun infoPanelSnapshots(
    sources: Flow<Map<SourceId, InfoSource>>,
    decisions: Flow<InfoSourceDecisions?>,
    approvalOf: (String) -> SourceApproval,
    labelOf: (String) -> String,
    elapsedRealtimeMs: () -> Long,
): Flow<InfoPanelSnapshot> =
    combine(sources, decisions) { held, _ -> held }
        .transformLatest { held ->
            while (true) {
                val nowMs = elapsedRealtimeMs()
                val shown =
                    held.values
                        .filter { approvalOf(it.id.packageName) == SourceApproval.APPROVED }
                        .map { it.withoutExpired(nowMs) }
                        .filterNot { it.isEmpty }
                val pending = held.keys.map { it.packageName }.distinct().count {
                    approvalOf(it) ==
                        SourceApproval.PENDING
                }
                emit(
                    InfoPanelSnapshot(nowMs, shown.map { it.toShown(labelOf) }.sortedWith(sourceOrder(nowMs)), pending),
                )
                val anyStale = shown.any { s -> s.validities.any { it.freshness(nowMs) == Freshness.STALE } }
                val nextChange =
                    (
                        shown.flatMap { s -> s.validities.mapNotNull { it.nextChangeAtMs(nowMs) } } +
                            listOfNotNull((nowMs + INFO_PANEL_STALE_TICK_MS).takeIf { anyStale })
                    ).minOrNull() ?: break
                delay((nextChange - nowMs).coerceAtLeast(1))
            }
        }.conflate()
        .transform { snapshot ->
            emit(snapshot)
            delay(INFO_PANEL_FRAME_MS)
        }

private fun InfoSource.toShown(labelOf: (String) -> String) =
    ShownSource(
        id = id,
        title = title ?: labelOf(id.packageName),
        entries = entries.sortedWith(compareBy({ it.order }, { it.label })),
        lines = lines.sortedWith(compareBy({ it.order }, { it.text })),
        openings = openings,
    )

// Sources needing attention first, then by title, so the card's first rows are the urgent ones.
private fun sourceOrder(nowMs: Long): Comparator<ShownSource> =
    compareBy({ it.topSeverity(nowMs) }, { it.title }, { it.id.channel })
