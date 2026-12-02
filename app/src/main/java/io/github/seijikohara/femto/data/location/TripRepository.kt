package io.github.seijikohara.femto.data.location

import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext

/**
 * Trip aggregator with restart-surviving totals.
 *
 * Subscribes to the shared location flow, walks the sequence of fixes,
 * and emits a running [TripState] each time a new fix lands. Several
 * filters guard against the worst of GPS noise:
 *
 *  - Only `GPS_PROVIDER` (and test) fixes feed the trip math.
 *    `NETWORK_PROVIDER` fixes (cell-tower / Wi-Fi) are accurate enough
 *    for map centring but jump tens-to-hundreds of metres between
 *    updates; mixing them in injected phantom distance and the
 *    impossible average speeds reported on-device, so they are filtered
 *    out before the accrual sequence (the GPS anchor is never advanced
 *    by a network fix).
 *  - A fix that is already older than `MAX_GAP_SECONDS` when it arrives
 *    (the cached `getLastKnownLocation` seed replayed on subscribe — it
 *    can be hours old after a restart) never enters the chain. Letting
 *    it anchor would let the parked-gap rule charge the whole dead
 *    period to the restored average, and would hand the track log a
 *    phantom point at a long-gone position.
 *  - A fix whose *effective* speed (see below) exceeds
 *    `MAX_PLAUSIBLE_SPEED_MS` (≈ 396 km/h) is treated as noise and
 *    dropped entirely — neither published as the current speed nor
 *    accrued — so one glitch can never poison the running totals.
 *  - Fixes whose *effective* speed is below [MIN_MOVING_SPEED_MS]
 *    (≈ 1.8 km/h) are treated as "not moving": distance stops accruing,
 *    but their time still counts toward the average's time base, so AVG
 *    is the overall trip average (distance / elapsed incl. stops), not
 *    a moving-only average.
 *  - Fixes whose elapsed-time delta is non-positive or larger than
 *    `MAX_GAP_SECONDS` are not interpolated across. A long gap that
 *    began at a standstill (distance-filtered updates stop while
 *    parked) still counts as stopped time — the car verifiably sat
 *    still — while a gap that began while moving (tunnel, backgrounded
 *    mid-drive) is skipped entirely: its distance is unknowable, and
 *    counting only its time would corrupt the average.
 *  - The delta is taken from `elapsedRealtimeNanos`, the monotonic boot
 *    clock, not `Location.time`. AI boxes routinely apply an NTP /
 *    system-clock correction mid-trip; the wall clock can jump
 *    backward or forward, but the boot clock keeps ticking, so it is
 *    the only safe basis for a delta.
 *
 * "Effective speed" decouples accrual from the GPS chip's speed report.
 * Cheap chips and raw `GPS_PROVIDER` HALs leave `Location.speed` at
 * `0.0` and `Location.hasSpeed() == false`. Gating on the reported
 * speed would then freeze distance/average at zero for the whole trip.
 * Instead, when the fix carries no speed we derive one from the
 * position delta (`previous.distanceTo(current) / deltaSeconds`) — but
 * only when `deltaSeconds` is at least `MIN_TRUSTWORTHY_DELTA_SECONDS`.
 * A sub-second gap (two near-simultaneous fixes) would divide a real
 * position delta into an absurd speed, so below that floor the
 * position-derived path yields no reading and the fix *defers*: the
 * anchor stays put, the delta keeps growing across subsequent fixes,
 * and accrual happens in one step once the accumulated delta clears
 * the floor. (Advancing the anchor instead would reset the delta on
 * every fix and freeze distance forever at sub-second cadence.)
 *
 * The accumulators (a [TripAccumulator]) live
 * on the instance, not inside the cold `flow {}`. Under
 * `stateIn(WhileSubscribed)` the upstream collection stops ~5 s after
 * the last subscriber leaves (e.g. the head unit foregrounds another
 * app) and restarts when a subscriber returns; if the accumulators
 * lived in the flow body they would reset to zero on every restart.
 * Hoisting them makes the subscription window gate only *UI delivery*,
 * never the accumulated total.
 *
 * The totals also survive process death: they are seeded once per
 * process from [TripStateStore] before the first emission, and written
 * back synchronously from inside the single accrual sequence — throttled
 * to one write per `PERSIST_MIN_INTERVAL_NANOS` while fixes flow,
 * write-through on a reset (so the zeros are durable before the next
 * signal, and a crash after that write can never resurrect the old
 * totals or regress the trip id behind already-committed track points),
 * and once more when the subscription window closes. Writing on the
 * accrual sequence keeps every write totally ordered with the mutations
 * it snapshots — the reset's zeros can never be overtaken by an earlier
 * periodic snapshot — and DataStore does its own IO off this dispatcher,
 * so a write suspends the sequence only briefly (at most once per 5 s).
 * The GPS anchor is deliberately NOT restored: `elapsedRealtimeNanos` is
 * boot-relative, so the first fix of the new process re-anchors and the
 * dead period contributes neither time nor distance (the same semantics
 * as an unknown-onset gap). A restart alone merely pauses a trip; only
 * the user's reset tap or the parked-gap rule below ends one.
 *
 * A trip ends at the user's reset tap or, when [TripAutoResetSetting] is
 * timed, at a parked gap: the first fix accepted after no fix was
 * accepted for the configured span opens the next trip (zeros, bumped
 * id, its own start) exactly as a tap would. The span is measured on the
 * boot clock while this process has seen a fix — immune to wall-clock
 * corrections, and it keeps counting through a head unit's deep sleep —
 * and on the wall clock only for the first gap after a process restart,
 * against the persisted `Location.time` of the last fix, the one stamp
 * that survives a reboot. A negative span is never a gap. The check also
 * runs as each subscription window opens, so a trip parked past the gap
 * ends before the first fix arrives and the dashboard shows the next
 * drive's zeros through the GNSS warm-up rather than the previous
 * drive's totals. The setting arrives as a third merged signal on the
 * same sequence, and is re-read as the window opens (a Settings change
 * while the dashboard was away had no live collector to reach it).
 * Accrual pauses while the launcher is fully backgrounded without
 * background ranging, so a navigation app held in front longer than the
 * gap ends the trip on return — background ranging keeps the fixes, and
 * so the trip, flowing.
 *
 * [TripState.startedAtEpochMs] marks the wall-clock time of the first GPS
 * fix accepted after a trip boundary (not the tap itself — the car may
 * sit parked long after it), which is also the first point the track
 * logger sees for the trip: [trackTap] is invoked for every RECORDABLE
 * fix from inside the merged collect (never the upstream producer — that
 * would read the trip id on a different coroutine and race a concurrent
 * reset), tagged with the current trip id, a monotonic counter that
 * increments at each boundary and delimits trips in the track log. A fix
 * whose effective speed is an implausible teleport is not recordable: it
 * is excluded from the track log for the same reason the trip math
 * refuses it.
 *
 * Location fixes, explicit [reset] requests, and setting changes are
 * merged into a single stream consumed by one sequential `collect`, so
 * the plain (non-atomic) accumulator fields are only ever read and
 * written from that one sequence — a reset can never interleave with an
 * accrual.
 *
 * Accrual still *pauses* while fully backgrounded — there is no eager
 * always-on GPS scope here — but the running total survives the gap and
 * resumes on the next fix.
 */
internal class TripRepository(
    private val locationFlow: Flow<Location?>,
    private val store: TripStateStore,
    // Invoked for every recordable GPS fix from inside the single accrual
    // sequence (see class KDoc). Production wires the track logger; the default
    // keeps tests that only exercise trip math quiet.
    private val trackTap: TripFixTap = TripFixTap { _, _ -> },
    // The accrual sequence runs here. Production uses the default compute pool;
    // tests inject a TestDispatcher so an explicit [reset] (a non-suspending
    // tryEmit) and the resulting emission are observed deterministically under
    // runTest's virtual clock.
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    // Boot-clock source for the arrival-staleness filter; tests inject a fixed
    // value so fixture nanos stay deterministic.
    private val nowElapsedRealtimeNanos: () -> Long = SystemClock::elapsedRealtimeNanos,
    // The trip meter's auto-reset setting, observed live on the accrual
    // sequence (see class KDoc). Production wires the Location settings store;
    // the default keeps tests that only exercise trip math on the shipped rule.
    private val autoReset: Flow<TripAutoResetSetting> = flowOf(TripAutoResetSetting.Default),
    // Wall-clock source for the parked-gap check before this process has seen a
    // fix (class KDoc); tests inject a fixed instant.
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) {
    // Hoisted out of the cold flow {} so the running total survives a
    // WhileSubscribed stop/restart; see the class KDoc.
    private val accumulator = TripAccumulator()

    // The configured parked gap; null while auto-reset is off. Read as each
    // window opens and updated by the merged setting signal.
    private var parkedGapMs: Long? = null

    // One-shot per process: the persisted totals seed the accumulators before
    // the first emission. Guarded inside the single collect sequence, so a
    // WhileSubscribed restart can never re-apply them.
    private var restored = false

    // Boot-clock time of the last periodic write; null forces a write on the
    // first accepted fix (capturing the freshly set trip start).
    private var lastPersistElapsedNanos: Long? = null

    // Push channel for an explicit trip reset. extraBufferCapacity = 1 lets a
    // single tryEmit from the UI thread land without a suspended collector. The
    // reset is applied inside the merged collect (below), on the same single
    // sequence as accrual, so the accumulators are never mutated concurrently.
    private val resetSignals = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun stateFlow(): Flow<TripState> =
        flow {
            // Read as the window opens, not only via the merged signal below: a
            // Settings change while the dashboard was away had no live collector
            // to reach the field, and the first fix must not race the re-delivery.
            parkedGapMs = autoReset.first().parkedGapMs
            restoreOnce()
            // A trip parked past the gap ends as the window opens (class KDoc),
            // so the replay below already shows the next drive's zeros.
            if (accumulator.parkedGapElapsed(
                    parkedGapMs = parkedGapMs,
                    atNanos = nowElapsedRealtimeNanos(),
                    atEpochMs = nowEpochMs(),
                )
            ) {
                startNextTrip()
            }
            // Replay the running total to a (re)subscriber instead of a
            // hardcoded Initial, so distance does not appear to reset to
            // zero when the window reopens.
            emit(accumulator.snapshot())
            // Trip math is GPS-only: drop null fixes, NETWORK_PROVIDER fixes
            // (cell-tower / Wi-Fi), and stale cached seeds before they reach the
            // accrual sequence, so the GPS anchor is never advanced by a network
            // jump and a dropped fix never produces a redundant emission.
            val fixes: Flow<TripSignal> =
                locationFlow
                    .filterNotNull()
                    .filter { it.isGpsFix() }
                    .filterNot { it.arrivedStale(nowElapsedRealtimeNanos()) }
                    .map { TripSignal.Fix(it) }
            val resets: Flow<TripSignal> = resetSignals.map { TripSignal.Reset }
            val settings: Flow<TripSignal> = autoReset.map { TripSignal.AutoResetChanged(it) }
            try {
                merge(fixes, resets, settings).collect { signal ->
                    when (signal) {
                        is TripSignal.Fix -> {
                            val fix = signal.location
                            // The first fix after a parked gap opens the next trip
                            // before it is accrued or logged, so the bumped id is
                            // durable before the trip's first track point.
                            if (accumulator.parkedGapElapsed(
                                    parkedGapMs = parkedGapMs,
                                    atNanos = fix.elapsedRealtimeNanos,
                                    atEpochMs = fix.time,
                                )
                            ) {
                                startNextTrip()
                            }
                            // Tap here, on the single sequence, so the trip id the
                            // track logger reads is the one this fix accrues into,
                            // totally ordered with resets (see class KDoc). Skip
                            // implausible teleports the trip math rejects.
                            if (accumulator.accrue(fix)) {
                                trackTap.onFix(fix, accumulator.tripId)
                            }
                            emit(accumulator.snapshot())
                            maybePersist(fix.elapsedRealtimeNanos)
                        }

                        TripSignal.Reset -> {
                            accumulator.reset()
                            // Emit first so the tap's zeros never wait on the disk;
                            // then write through (not a fire-and-forget enqueue) so
                            // the zeros and the bumped trip id are durable before
                            // the next signal — which is only processed once this
                            // handler returns — and a crash after this can never
                            // resurrect the old totals or reuse the previous id.
                            emit(accumulator.snapshot())
                            store.write(accumulator.persisted())
                        }

                        is TripSignal.AutoResetChanged -> {
                            parkedGapMs = signal.setting.parkedGapMs
                        }
                    }
                }
            } finally {
                // Flush the last accrued state when the subscription window closes
                // (UI gone / service stopped) — the periodic throttle alone could
                // leave up to PERSIST_MIN_INTERVAL_NANOS unwritten. NonCancellable
                // because the close path is a cancellation.
                withContext(NonCancellable) { store.write(accumulator.persisted()) }
            }
        }.flowOn(dispatcher)

    /**
     * Clear the running trip totals (Distance, Avg, and the current speed) and
     * start the next reset-to-reset trip.
     *
     * Pushes a reset through [resetSignals] so the cleared [TripState] reaches
     * collectors immediately, rather than waiting for the next location fix
     * (the device may be parked for minutes after the user taps reset).
     */
    fun reset() {
        resetSignals.tryEmit(Unit)
    }

    private suspend fun restoreOnce() {
        if (restored) return
        val persisted = store.read()
        accumulator.restore(persisted)
        restored = true
    }

    // Write-through on the accrual sequence, throttled so DataStore is rewritten
    // at most once per PERSIST_MIN_INTERVAL_NANOS. DataStore runs its own IO off
    // this dispatcher, so the suspension here is brief.
    private suspend fun maybePersist(fixElapsedRealtimeNanos: Long) {
        val last = lastPersistElapsedNanos
        if (last != null && fixElapsedRealtimeNanos - last < PERSIST_MIN_INTERVAL_NANOS) return
        lastPersistElapsedNanos = fixElapsedRealtimeNanos
        store.write(accumulator.persisted())
    }

    // The parked-gap boundary: ends the current trip and opens the next one, with
    // the zeros and the bumped trip id written through before the caller accrues
    // or logs the boundary fix — so a crash can never resurrect the old totals or
    // reuse the previous trip's id under an already-committed track point. The
    // user's tap (the Reset branch) takes the same two steps with its emit in
    // between, so the tap's zeros never wait on the disk write.
    private suspend fun startNextTrip() {
        accumulator.reset()
        store.write(accumulator.persisted())
    }

    // Merged input to the single accrual sequence: a GPS location fix, a reset,
    // or a change of the auto-reset setting.
    private sealed interface TripSignal {
        data class Fix(
            val location: Location,
        ) : TripSignal

        data object Reset : TripSignal

        data class AutoResetChanged(
            val setting: TripAutoResetSetting,
        ) : TripSignal
    }

    private companion object {
        // Throttle for periodic persistence: car power dies without warning
        // (ignition off), so write-through must be periodic — 5 s bounds the
        // loss window while keeping DataStore rewrites rare.
        const val PERSIST_MIN_INTERVAL_NANOS = 5_000_000_000L
    }
}

// Callback for every GPS fix accepted into the trip chain, tagged with the
// reset-to-reset trip id. Runs on the single accrual sequence: implementations
// must hand work off (queue / trySend) rather than block.
internal fun interface TripFixTap {
    fun onFix(
        location: Location,
        tripId: Long,
    )
}

// The trip math's provider rule (class KDoc): GPS fixes, test providers
// included, never a NETWORK_PROVIDER position, which jumps tens to hundreds of
// metres between updates. Top-level so the motion verdict (vehicleMotionFlow)
// judges the same fixes (SSOT for the rule).
internal fun Location.isGpsFix(): Boolean = provider != LocationManager.NETWORK_PROVIDER

// The trip math's age rule (class KDoc): a cached getLastKnownLocation seed can
// be hours old at arrival, so a fix older than the accrual gap window at
// [nowElapsedRealtimeNanos] never enters the chain. Top-level so the stamp of
// the route kept across a restart (RoutePersistence, fed by the dashboard)
// takes the same fixes (SSOT for the rule).
internal fun Location.arrivedStale(nowElapsedRealtimeNanos: Long): Boolean =
    (nowElapsedRealtimeNanos - elapsedRealtimeNanos) > MAX_GAP_SECONDS * NANOS_PER_SECOND

internal const val NANOS_PER_SECOND = 1_000_000_000.0

// ~1.8 km/h — below this the device is treated as stationary. Top-level so the
// speed overlay's snap-to-zero shares the same definition of "stationary" as
// the trip math (SSOT for the floor).
internal const val MIN_MOVING_SPEED_MS = 0.5

// Drop fix pairs separated by a longer gap (parked, lost fix, tunnel), and
// treat the same window as "one continuous drive" everywhere. Top-level so the
// GPX exporter's segment split shares the trip math's definition of a gap
// (SSOT for the window).
internal const val MAX_GAP_SECONDS = 60.0

/**
 * Return whether two recorded wall-clock stamps lie more than [MAX_GAP_SECONDS] apart. The GPX
 * exporter's `<trkseg>` split and the trip view's strip split share this one comparison, so the
 * two can never break a track at different places.
 */
internal fun isTrackGap(
    previousTimeMs: Long,
    timeMs: Long,
): Boolean = timeMs - previousTimeMs > (MAX_GAP_SECONDS * 1_000).toLong()
