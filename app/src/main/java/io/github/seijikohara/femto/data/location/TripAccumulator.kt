package io.github.seijikohara.femto.data.location

import android.location.Location

/**
 * The running totals of the current trip and the accrual rules that update
 * them from GPS fixes. The rules, and the "class KDoc" the comments below
 * cite, are documented on [TripRepository].
 *
 * Not thread-safe: [TripRepository] owns one instance and reads and writes it
 * only from its single accrual sequence.
 */
internal class TripAccumulator {
    private var lastLocation: Location? = null
    private var totalMeters = 0.0
    private var totalSeconds = 0.0
    private var currentSpeedMs = 0.0
    private var startedAtEpochMs: Long? = null
    var tripId = 0L
        private set

    // Stamps of the last accepted fix for the parked-gap rule: the boot-clock
    // one is this process's only (never restored — it is boot-relative), the
    // wall-clock one is persisted and covers the first gap after a restart.
    private var lastFixEpochMs: Long? = null
    private var lastFixElapsedNanos: Long? = null

    // Whether currentSpeedMs has been published at least once this trip.
    // Distinguishes a real standstill (0.0 from a stationary fix) from the
    // not-yet-established default 0.0 at trip start / after a reset, so the
    // parked-gap rule never misreads an unknown-onset gap as parked.
    private var speedEstablished = false

    fun restore(persisted: PersistedTrip) {
        totalMeters = persisted.totalMeters
        totalSeconds = persisted.totalSeconds
        startedAtEpochMs = persisted.startedAtEpochMs
        lastFixEpochMs = persisted.lastFixEpochMs
        tripId = persisted.tripId
    }

    // Receives only GPS (non-network, non-null, non-stale) fixes; the rest are
    // filtered upstream in stateFlow so they never advance the anchor. Returns
    // whether the fix is recordable — true for any trustworthy position, false
    // only for an implausible teleport (which neither accrues nor is logged).
    fun accrue(current: Location): Boolean {
        // Every accepted fix, moving or not, re-arms the parked-gap rule: a
        // receiver that keeps fixing is a car that is on, not one that is parked.
        lastFixEpochMs = current.time
        lastFixElapsedNanos = current.elapsedRealtimeNanos
        if (startedAtEpochMs == null) {
            // The trip starts at its first accepted fix — the same fix the
            // track logger records first — not at the reset tap; see class KDoc.
            startedAtEpochMs = current.time
        }
        val previous = lastLocation
        if (previous == null) {
            lastLocation = current
            return true
        }
        val deltaSeconds =
            (current.elapsedRealtimeNanos - previous.elapsedRealtimeNanos) / NANOS_PER_SECOND
        if (deltaSeconds !in MIN_DELTA_SECONDS..MAX_GAP_SECONDS) {
            // Non-advancing clock or a long gap: re-anchor without
            // interpolating distance across it. A gap that began at a
            // standstill is the parked case (distance-filtered updates stop
            // while stationary), so the gap itself counts as stopped time in
            // the average's time base; a gap that began while moving
            // (tunnel, backgrounded mid-drive) is skipped entirely — its
            // distance is unknowable, and counting only its time would
            // corrupt the average. The anchor fix's own reported speed is
            // the most direct evidence of how the gap began; speed-less
            // chips fall back to the last published effective speed, and an
            // onset with no established speed at all (trip start / just
            // after a reset) is treated as unknown and skipped — the old
            // conservative behaviour.
            val anchorStationary =
                when {
                    previous.hasSpeed() -> previous.speed < MIN_MOVING_SPEED_MS
                    speedEstablished -> currentSpeedMs < MIN_MOVING_SPEED_MS
                    else -> false
                }
            if (deltaSeconds > MAX_GAP_SECONDS && anchorStationary) {
                totalSeconds += deltaSeconds
            }
            lastLocation = current
            return true
        }
        // A speed-less fix below the trust floor keeps the anchor: the delta then
        // keeps growing toward MIN_TRUSTWORTHY_DELTA_SECONDS instead of resetting
        // on every fix. Without this, a sub-second fix cadence (interval < 500 ms
        // on a chip that never reports speed) would freeze distance forever. The
        // position is still a real fix, so it stays recordable.
        val speed = effectiveSpeed(previous, current, deltaSeconds) ?: return true
        lastLocation = current
        // Drop implausible speeds (teleport jumps, bad chip reports): re-anchor
        // but do not publish, accrue, or record them. The test is two-sided
        // because a chip can report a NEGATIVE speed, which used to be
        // published verbatim — flipping TripState.stationary with it, and so
        // the parked-only music marquee. `!in` also rejects NaN, which a
        // one-sided `>` comparison silently admits (issue #351).
        if (speed !in 0.0..MAX_PLAUSIBLE_SPEED_MS) return false
        currentSpeedMs = speed
        speedEstablished = true
        // Count every tracked interval toward the average's time base,
        // including time spent stopped, so AVG is the overall trip average
        // (distance / elapsed incl. stops) rather than a moving-only average.
        // Long gaps are already excluded by the deltaSeconds window above.
        totalSeconds += deltaSeconds
        if (speed >= MIN_MOVING_SPEED_MS) {
            totalMeters += previous.distanceTo(current).toDouble()
        }
        return true
    }

    // The chip's reported speed when it has one; otherwise the position-derived
    // speed, but only when the elapsed-time base is long enough to trust.
    // Returns null when a speed-less fix arrives too soon after the previous one
    // for the derived speed to be meaningful.
    private fun effectiveSpeed(
        previous: Location,
        current: Location,
        deltaSeconds: Double,
    ): Double? =
        when {
            current.hasSpeed() -> {
                current.speed.toDouble()
            }

            deltaSeconds >= MIN_TRUSTWORTHY_DELTA_SECONDS -> {
                previous.distanceTo(current).toDouble() / deltaSeconds
            }

            else -> {
                null
            }
        }

    // Whether the parked gap has elapsed by [atNanos] on the boot clock or, when
    // this process has not yet seen a fix, by [atEpochMs] on the wall clock
    // against the persisted stamp (class KDoc). A negative span — a clock that
    // ran backward, a dead RTC booting into the past — is never a parked gap.
    // [parkedGapMs] is the configured gap, null while auto-reset is off.
    fun parkedGapElapsed(
        parkedGapMs: Long?,
        atNanos: Long,
        atEpochMs: Long,
    ): Boolean {
        val gapMs = parkedGapMs ?: return false
        val spanMs =
            lastFixElapsedNanos?.let { (atNanos - it) / NANOS_PER_MILLI }
                ?: lastFixEpochMs?.let { atEpochMs - it }
                ?: return false
        return spanMs >= gapMs
    }

    fun reset() {
        // Drop the anchor too so the trip restarts cleanly from the next fix
        // rather than charging the gap between the reset and that fix.
        lastLocation = null
        lastFixEpochMs = null
        lastFixElapsedNanos = null
        totalMeters = 0.0
        totalSeconds = 0.0
        currentSpeedMs = 0.0
        speedEstablished = false
        startedAtEpochMs = null
        // The next trip begins; the track log keys points on this.
        tripId += 1
    }

    fun snapshot(): TripState =
        TripState(
            distanceMeters = totalMeters,
            avgSpeedMs = if (totalSeconds > 0.0) totalMeters / totalSeconds else 0.0,
            currentSpeedMs = currentSpeedMs,
            startedAtEpochMs = startedAtEpochMs,
        )

    fun persisted(): PersistedTrip =
        PersistedTrip(
            totalMeters = totalMeters,
            totalSeconds = totalSeconds,
            startedAtEpochMs = startedAtEpochMs,
            lastFixEpochMs = lastFixEpochMs,
            tripId = tripId,
        )

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L

        // Must be strictly positive; covers same-instant emissions where
        // the boot clock didn't advance.
        const val MIN_DELTA_SECONDS = 0.001

        // Minimum elapsed time before a position-derived speed is trusted.
        // Below this a sub-second inter-fix gap manufactures an impossible
        // speed from a real position delta.
        const val MIN_TRUSTWORTHY_DELTA_SECONDS = 0.5

        // Plausible vehicle-speed ceiling (~396 km/h). Any effective speed
        // above this is GPS noise and is dropped from all three metrics.
        const val MAX_PLAUSIBLE_SPEED_MS = 110.0
    }
}
