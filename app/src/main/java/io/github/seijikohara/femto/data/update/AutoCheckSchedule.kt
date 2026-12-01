@file:OptIn(ExperimentalCoroutinesApi::class) // flatMapLatest in autoCheckEvaluations.

package io.github.seijikohara.femto.data.update

import android.util.Log
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "UpdateRepository"

// The automatic check runs at most once a day: the manifest read is cheap, but
// a launcher that phones home every tick would be one nobody asked for.
private const val AUTO_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

internal fun isAutoCheckDue(
    nowMs: Long,
    lastAttemptAtMs: Long?,
): Boolean =
    lastAttemptAtMs == null ||
        (nowMs - lastAttemptAtMs).let { elapsed -> elapsed < 0 || elapsed >= AUTO_CHECK_INTERVAL_MS }

/**
 * The evaluations behind [UpdateRepository.maybeAutoCheck]: the [online] state
 * on every clock tick and every online edge. They are collected only while
 * automatic checks are on, so turning the checks off also releases the clock
 * receiver and the network callback behind [ticks] and [online].
 *
 * A source that fails (the platform refusing the network callback, for one)
 * ends the evaluations for the life of the process, logged. The driver runs
 * in the updater's own scope, which has no exception handler, so an escape
 * would take down the HOME process; manual checks keep working without it.
 */
internal fun autoCheckEvaluations(
    autoCheck: Flow<Boolean>,
    online: Flow<Boolean>,
    ticks: Flow<*>,
): Flow<Boolean> =
    autoCheck
        .distinctUntilChanged()
        .flatMapLatest { on ->
            if (on) combine(online, ticks) { isOnline, _ -> isOnline } else emptyFlow()
        }.catch { e ->
            if (e is CancellationException) throw e
            Log.w(TAG, "automatic checks stopped", e)
        }
