package io.github.seijikohara.femto.data.location

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// Shared with TrackLogRepository and TrackRecorder so the track log's log
// lines keep one tag.
private const val TAG = "TrackLogRepository"

/**
 * Prunes `track_points` rows older than the user's retention window.
 *
 * Retention pruning restarts whenever the user changes the window (an
 * immediate prune, then daily); recording only happens while the process
 * lives, so an in-process loop covers everything a scheduled job would.
 *
 * The prune is wrapped for the reason [TrackLogRepository] gives.
 */
internal class TrackRetention(
    private val dao: TrackPointDao,
    settings: Flow<LocationSettings>,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) {
    init {
        scope.launch(ioDispatcher) {
            settings
                .map { it.trackRetention }
                .distinctUntilChanged()
                .collectLatest { retention ->
                    // Tightening the window prunes immediately; then daily.
                    while (true) {
                        prune(retention)
                        delay(PRUNE_INTERVAL_MS)
                    }
                }
        }
    }

    private suspend fun prune(retention: TrackRetentionSetting) {
        val maxAgeMs = retention.maxAgeMs ?: return
        runCatching {
            val now = nowEpochMs()
            // Row timestamps are Location.time (GNSS-derived, correct even when
            // the system clock is wrong). A dead-RTC head unit that boots to a
            // far-future clock before NTP corrects it would otherwise delete every
            // correctly-timestamped point on the first prune. Skip while the clock
            // reads implausibly far ahead of the newest recorded fix; normal
            // pruning resumes once the clock is sane.
            val newest = dao.newestTimeMs()
            if (newest != null && now - newest > CLOCK_IMPLAUSIBLY_AHEAD_MS) {
                Log.w(TAG, "skipping prune: clock reads far ahead of the newest track point")
                return@runCatching
            }
            dao.deleteOlderThan(now - maxAgeMs)
        }.onFailure { e ->
            if (e is CancellationException) throw e
            Log.e(TAG, "track prune failed", e)
        }
    }

    private companion object {
        const val PRUNE_INTERVAL_MS = 24L * 60 * 60 * 1_000

        // A real retention window is at most a year; a clock this far ahead of the
        // newest recorded fix is a mis-set RTC, not elapsed time.
        const val CLOCK_IMPLAUSIBLY_AHEAD_MS = 400L * 24 * 60 * 60 * 1_000
    }
}
