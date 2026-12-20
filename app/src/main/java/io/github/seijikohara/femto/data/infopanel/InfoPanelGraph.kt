package io.github.seijikohara.femto.data.infopanel

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import io.github.seijikohara.femto.BuildConfig
import io.github.seijikohara.femto.data.common.ProcessSingleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "InfoPanel"

/** The public names of the info panel API; the API page documents each. */
internal object InfoPanelContract {
    /** The provider authority: one per installed launcher flavor, so the stable and nightly builds never collide. */
    val AUTHORITY: String = "${BuildConfig.APPLICATION_ID}.infopanel"

    const val METHOD_PUBLISH = "publish"
    const val METHOD_REMOVE = "remove"
    const val METHOD_CLEAR = "clear"
    const val METHOD_INFO = "info"

    const val EXTRA_PAYLOAD = "payload"
    const val EXTRA_CHANNEL = "channel"
    const val EXTRA_KEYS = "keys"

    const val RESULT_STATUS = "status"
    const val RESULT_ERROR = "error"
    const val RESULT_RETRY_AFTER_MS = "retry_after_ms"
    const val RESULT_API_VERSION = "api_version"
    const val RESULT_APPROVAL = "approval"

    /**
     * Sent (explicitly, to each app with a receiver for it) when the launcher starts and when the driver approves an
     * app, because the panel keeps nothing across a restart. The action is the same for every flavor; [EXTRA_AUTHORITY]
     * names the launcher asking.
     */
    const val ACTION_REFRESH = "io.github.seijikohara.femto.action.INFO_PANEL_REFRESH"
    const val EXTRA_AUTHORITY = "authority"
}

/**
 * Process-lifetime owner of the info panel: the in-memory [store] the provider writes, the driver's persisted
 * [InfoSourceDecisions], and the refresh broadcast. The provider and the dashboard both reach it through [get], so
 * they share one store no matter which starts the process.
 */
internal class InfoPanelGraph private constructor(
    private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val approvalStore: InfoSourceApprovalStore = InfoSourceApprovals(context)
    private val preinstalled = ConcurrentHashMap<String, Boolean>()

    /** Null until the first read of the stored decisions; [store] treats that interval as "nothing decided yet". */
    val decisions: StateFlow<InfoSourceDecisions?> = approvalStore.decisions.stateIn(
        scope,
        SharingStarted.Eagerly,
        null,
    )

    val store =
        InfoPanelStore(
            clocks = InfoClocks(
                elapsedRealtimeMs = SystemClock::elapsedRealtime,
                wallClockMs = System::currentTimeMillis,
            ),
            approvalOf = ::approvalOf,
        )

    init {
        scope.launch {
            // Before the stored decisions were read, a denied app counted as pending and its data was kept hidden.
            decisions
                .filterNotNull()
                .first()
                .denied
                .forEach(store::forget)
            requestRefresh(packages = null)
        }
    }

    fun approvalOf(packageName: String): SourceApproval =
        (decisions.value ?: InfoSourceDecisions()).approvalOf(packageName, isPreinstalled(packageName))

    /** The driver's choice in Settings: applied to held data at once, then persisted. */
    fun setApproval(
        packageName: String,
        approval: SourceApproval,
    ) {
        if (approval == SourceApproval.DENIED) store.forget(packageName)
        scope.launch {
            approvalStore.set(packageName, approval)
            if (approval == SourceApproval.APPROVED) requestRefresh(setOf(packageName))
        }
    }

    /** The dashboard's view of the panel, paced for drawing. */
    fun snapshotFlow(): Flow<InfoPanelSnapshot> =
        infoPanelSnapshots(
            sources = store.sources,
            decisions = decisions,
            approvalOf = ::approvalOf,
            labelOf = ::labelOf,
            elapsedRealtimeMs = SystemClock::elapsedRealtime,
        )

    /**
     * Every app the driver can decide about, for Settings: each app holding data (approved or waiting) and each app
     * the driver decided about before, waiting ones first. The labels come from the package manager, off the main
     * thread.
     */
    fun knownSources(): Flow<List<KnownInfoSource>> =
        combine(
            store.sources
                .map { held ->
                    held.keys.map { it.packageName }.toSet()
                }.distinctUntilChanged(),
            decisions.filterNotNull(),
        ) {
            held,
            decided,
            ->
            (held + decided.approved + decided.denied)
                .map { KnownInfoSource(it, labelOf(it), decided.approvalOf(it, isPreinstalled(it))) }
                .sortedWith(
                    compareBy({ it.approval != SourceApproval.PENDING }, { it.label.lowercase() }, { it.packageName }),
                )
        }.distinctUntilChanged()
            .flowOn(Dispatchers.Default)

    fun labelOf(packageName: String): String =
        runCatching {
            context.packageManager.run { getApplicationLabel(getApplicationInfo(packageName, 0)).toString() }
        }.getOrDefault(packageName)

    private fun isPreinstalled(packageName: String): Boolean =
        preinstalled.getOrPut(packageName) {
            runCatching {
                context.packageManager.getApplicationInfo(packageName, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0
            }.getOrDefault(false)
        }

    // Explicit per receiver: an implicit broadcast would not reach manifest receivers on API 26+.
    private fun requestRefresh(packages: Set<String>?) =
        context.packageManager
            .queryBroadcastReceivers(Intent(InfoPanelContract.ACTION_REFRESH), PackageManager.ResolveInfoFlags.of(0))
            .map { it.activityInfo }
            .filter { info ->
                packages?.contains(info.packageName)
                    ?: (approvalOf(info.packageName) != SourceApproval.DENIED)
            }.forEach { info ->
                runCatching {
                    context.sendBroadcast(
                        Intent(InfoPanelContract.ACTION_REFRESH)
                            .setComponent(ComponentName(info.packageName, info.name))
                            .putExtra(InfoPanelContract.EXTRA_AUTHORITY, InfoPanelContract.AUTHORITY),
                    )
                }.onFailure { Log.w(TAG, "refresh to ${info.packageName} failed", it) }
            }

    companion object {
        private val holder = ProcessSingleton(::InfoPanelGraph)

        fun get(context: Context): InfoPanelGraph = holder.get(context)
    }
}
