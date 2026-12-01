package io.github.seijikohara.femto.data.location

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter

// TrackRecorder and TrackRetention log under the same tag.
internal const val TRACK_LOG_TAG = "TrackLogRepository"

/**
 * Reads, deletes and exports the GPS track that [TrackRecorder] writes into
 * `track_points` and [TrackRetention] prunes.
 *
 * Every database touch is wrapped: the launcher is the HOME app, and a
 * corrupt or full disk must degrade to a logged gap in the track, never a
 * crash loop.
 */
internal class TrackLogRepository(
    private val dao: TrackPointDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /**
     * Trip summaries (start time, point count, bounds), newest first, for the
     * visualization's trip selector. Degrades to an empty list on a read failure
     * — the launcher is the HOME app and a corrupt DB must never crash it.
     */
    suspend fun tripSummaries(): List<TripSummaryRow> =
        withContext(ioDispatcher) {
            runCatching { dao.tripSummaries() }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    Log.e(TRACK_LOG_TAG, "trip summaries read failed", e)
                }.getOrDefault(emptyList())
        }

    /**
     * Every recorded point of one trip in chronological order, for rendering.
     * Degrades to an empty list on a read failure.
     */
    suspend fun pointsForTrip(tripId: Long): List<TrackPointEntity> =
        withContext(ioDispatcher) {
            runCatching { dao.pointsForTrip(tripId) }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    Log.e(TRACK_LOG_TAG, "trip points read failed", e)
                }.getOrDefault(emptyList())
        }

    /** Delete every recorded point. Returns whether the delete succeeded. */
    suspend fun clearHistory(): Boolean =
        withContext(ioDispatcher) {
            runCatching { dao.deleteAll() }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    Log.e(TRACK_LOG_TAG, "track-history delete failed", e)
                }.isSuccess
        }

    /**
     * Stream every recorded point into [output] as GPX 1.0 (see [GpxWriter]).
     * Returns the number of exported points, or null when the export failed —
     * the caller owns closing [output] regardless.
     */
    suspend fun exportGpx(output: OutputStream): Long? =
        withContext(ioDispatcher) {
            runCatching {
                var exported = 0L
                // Flush without closing: the SAF stream is the caller's.
                val writer = BufferedWriter(OutputStreamWriter(output, Charsets.UTF_8))
                val gpx = GpxWriter(writer)
                gpx.begin()
                var afterId = 0L
                while (true) {
                    val page = dao.pageAfter(afterId, EXPORT_PAGE_SIZE)
                    if (page.isEmpty()) break
                    page.forEach(gpx::point)
                    exported += page.size
                    afterId = page.last().id
                }
                gpx.end()
                writer.flush()
                exported
            }.onFailure { e ->
                if (e is CancellationException) throw e
                Log.e(TRACK_LOG_TAG, "gpx export failed", e)
            }.getOrNull()
        }

    private companion object {
        const val EXPORT_PAGE_SIZE = 500
    }
}
