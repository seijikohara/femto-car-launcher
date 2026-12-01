package io.github.seijikohara.femto.data.location

import android.location.Location
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select

// Shared with TrackLogRepository and TrackRetention so the track log's log
// lines keep one tag.
private const val TAG = "TrackLogRepository"

/**
 * Records the trip chain's GPS fixes into `track_points` for later
 * visualization.
 *
 * [offer] is the [TripFixTap] target: it runs on TripRepository's single
 * accrual sequence, applies the recording gates (toggle, 1 Hz sample gate,
 * parked thinning, accuracy floor) against plain fields that only that
 * sequence touches, and hands accepted points to a bounded queue — the
 * accrual sequence never waits on the database. A writer coroutine drains the
 * queue in small batches so the on-disk state trails the road by a few
 * seconds at most (car power dies without warning). Because the recorder only
 * ever sees fixes the trip chain forwards, recording automatically runs
 * exactly while trip math runs — dashboard visible or the opt-in
 * background-ranging service alive — and can never keep GPS registered on its
 * own.
 *
 * The insert is wrapped for the reason [TrackLogRepository] gives.
 */
internal class TrackRecorder(
    private val dao: TrackPointDao,
    settings: Flow<LocationSettings>,
    scope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val batchMaxPoints: Int = BATCH_MAX_POINTS,
    private val batchFlushWindowMs: Long = BATCH_FLUSH_WINDOW_MS,
) {
    // Gate state; written only from the single accrual sequence behind [offer].
    private var lastRecordedElapsedNanos: Long? = null
    private var lastRecordedStationary = false

    // Read on the accrual sequence, written by the settings collector below.
    @Volatile
    private var recordingEnabled = DEFAULT_TRACK_RECORDING_ENABLED

    // Bounded + drop-oldest: if the writer stalls (disk hiccup) the queue
    // sheds the oldest points instead of suspending the accrual sequence.
    private val queue =
        Channel<TrackPointEntity>(capacity = QUEUE_CAPACITY, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    init {
        scope.launch {
            settings
                .map { it.trackRecordingEnabled }
                .distinctUntilChanged()
                .collect { recordingEnabled = it }
        }
        scope.launch(ioDispatcher) { writeLoop() }
    }

    /**
     * Offer one accepted GPS fix from the trip chain, tagged with its
     * reset-to-reset trip id. Never blocks; see the class KDoc for the gates.
     */
    fun offer(
        location: Location,
        tripId: Long,
    ) {
        if (!recordingEnabled) return
        // A fix without accuracy is kept: rejecting it would blank recording
        // on HALs that never report accuracy at all.
        if (location.hasAccuracy() && location.accuracy > MAX_ACCURACY_M) return
        val elapsed = location.elapsedRealtimeNanos
        val last = lastRecordedElapsedNanos
        if (last != null && elapsed - last < SAMPLE_INTERVAL_NANOS) return
        // Parked thinning: keep the first stationary point (the stop is part of
        // the track), skip the identical ones after it. Speed-less fixes never
        // count as stationary — better a fat parked cluster than a hole in the
        // drive on chips that report no speed.
        val stationary = location.hasSpeed() && location.speed < MIN_MOVING_SPEED_MS
        if (stationary && lastRecordedStationary) return
        lastRecordedElapsedNanos = elapsed
        lastRecordedStationary = stationary
        queue.trySend(location.toTrackPoint(tripId))
    }

    private suspend fun writeLoop() {
        val batch = mutableListOf<TrackPointEntity>()
        while (true) {
            batch += queue.receive()
            // Fill the batch from points already queued (or arriving within the
            // flush window) so steady 1 Hz driving inserts every ~5 s, while the
            // last points before a stop still land within one window. select's
            // onReceive/onTimeout is atomic — unlike withTimeoutOrNull(receive()),
            // it cannot dequeue a point and then discard it on the timeout race.
            while (batch.size < batchMaxPoints) {
                val next =
                    select<TrackPointEntity?> {
                        queue.onReceive { it }
                        onTimeout(batchFlushWindowMs) { null }
                    } ?: break
                batch += next
            }
            runCatching { dao.insertAll(batch.toList()) }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    Log.e(TAG, "track-point batch insert failed", e)
                }
            batch.clear()
        }
    }

    private companion object {
        // 1 Hz: the practical GNSS ceiling on phone/head-unit chips and the
        // drive-logger norm; the location request may run faster for the live
        // speed readout, so the recorder gates back down here.
        const val SAMPLE_INTERVAL_NANOS = 1_000_000_000L

        // Fixes worse than this are position guesses, not track points.
        const val MAX_ACCURACY_M = 50f

        const val BATCH_MAX_POINTS = 5
        const val BATCH_FLUSH_WINDOW_MS = 2_000L
        const val QUEUE_CAPACITY = 64
    }
}

private fun Location.toTrackPoint(tripId: Long): TrackPointEntity =
    TrackPointEntity(
        tripId = tripId,
        timeMs = time,
        latitude = latitude,
        longitude = longitude,
        speedMps = if (hasSpeed()) speed else null,
        bearingDeg = if (hasBearing()) bearing else null,
        altitudeM = if (hasAltitude()) altitude else null,
        accuracyM = if (hasAccuracy()) accuracy else null,
    )
