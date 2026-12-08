package io.github.seijikohara.femto.data.weather

import android.location.Location
import android.util.Log
import io.github.seijikohara.femto.data.clock.ClockTick
import io.github.seijikohara.femto.data.common.runCatchingExceptionsUnlessCancelled
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

private const val TAG = "WeatherRepository"

internal class WeatherRepository(
    private val api: MetNorwayApi,
    private val locationFlow: Flow<Location?>,
    private val clockFlow: Flow<ClockTick>,
    private val clock: Clock = Clock.systemUTC(),
    // Read per refresh rather than captured at construction: Locationforecast
    // times are UTC, but the card shows local wall-clock times and groups days by
    // the local calendar, and the repository outlives timezone changes (a phone
    // mounted as car nav crosses borders) — a captured ZoneId would keep grouping
    // by the old zone until the process dies (mirrors ClockRepository).
    private val zoneProvider: () -> ZoneId = ZoneId::systemDefault,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    // Where each refresh's outcome goes: the process-wide record the
    // diagnostics report reads; a test passes its own.
    private val record: (WeatherAttempt) -> Unit = WeatherAttempts::record,
) {
    // Serialises refresh: merge() lets the location and clock upstreams reach
    // refresh concurrently on the IO pool, and an unguarded check-fetch-write
    // sequence could double-fetch or bypass the outage throttle.
    private val mutex = Mutex()
    private var cached: WeatherSnapshot? = null
    private var lastFetchLocation: Location? = null

    // When the request that produced [cached] left. The refresh schedule runs
    // on this, not on the snapshot's fetchedAt: a forecast the disk cache
    // served carries its original, older fetch time, and scheduling on that
    // would re-read the cache on every tick while it stays fresh.
    private var lastFetchAt: Instant? = null

    // Tracks the most recent refresh attempt regardless of outcome so an outage
    // (with or without an older cached snapshot) cannot retry faster than
    // MIN_RETRY_INTERVAL against api.met.no, which risks a throttle/ban.
    private var lastAttemptAt: Instant? = null

    // Last-seen fix, updated by the location path and re-read on every clock tick.
    // The clock heartbeat lets weather re-evaluate refresh while parked indoors or
    // underground, where GPS stops emitting but the network is still reachable.
    private val latest = MutableStateFlow<Location?>(null)

    fun snapshotFlow(): Flow<WeatherSnapshot?> =
        merge(
            locationFlow.onEach { latest.value = it },
            // merge (not combine) keeps the location path working when clockFlow
            // is empty; combine would stall until the clock emitted at least once.
            clockFlow.map { latest.value },
        ).map { location -> refresh(location) }
            .flowOn(ioDispatcher)

    // The cached fallback is read inside [mutex] alongside refreshLocked, so a
    // concurrent writer can never race it — rather than reading cached unlocked
    // at the call site.
    private suspend fun refresh(location: Location?): WeatherSnapshot? =
        mutex.withLock {
            if (location != null) {
                refreshLocked(location)
            } else {
                // Only until the first attempt: after it, a lost fix leaves the
                // last attempt's outcome in the report.
                if (lastAttemptAt == null) recordOutcome(WeatherOutcome.NoFix, clock.instant())
                cached
            }
        }

    // Runs under [mutex]: the throttle read, network call, and cache write must
    // be one atomic step or two near-simultaneous ticks both pass shouldRefetch.
    private suspend fun refreshLocked(location: Location): WeatherSnapshot? {
        if (!shouldRefetch(location)) return cached
        // Record the attempt before the network call so a failing call still
        // throttles subsequent outage retries via MIN_RETRY_INTERVAL.
        val attemptAt = clock.instant()
        lastAttemptAt = attemptAt
        val received =
            when (val result = api.forecast(location.latitude, location.longitude)) {
                is ForecastResult.Received -> result
                is WeatherOutcome.NoForecast -> return cached.also { recordOutcome(result, attemptAt) }
            }
        // One read per refresh so the whole snapshot (sun times plus the hourly
        // and daily grouping) uses a single consistent zone.
        // A decoded answer can still hold a value the mapping cannot place (a
        // timestamp past the last year a local date holds); it ends as a failed
        // fetch does, instead of ending the weather flow for good.
        // A cache-only answer keeps the time it first arrived, so the card's
        // "as of" caption and stale check see how old the forecast is, not
        // when the cache was read.
        val now = clock.instant()
        val fetchedAt = received.cachedAtMs?.let(Instant::ofEpochMilli) ?: now
        cached = runCatchingExceptionsUnlessCancelled {
            received.forecast.toSnapshot(location, zone = zoneProvider(), now = now, fetchedAt = fetchedAt)
        }.getOrElse { error ->
            Log.w(TAG, "forecast mapping failed: ${error.javaClass.simpleName}")
            return cached.also { recordOutcome(WeatherOutcome.Failed(error.javaClass.simpleName), attemptAt) }
        } ?: return cached.also { recordOutcome(WeatherOutcome.Failed(NO_USABLE_ENTRY), attemptAt) }
        lastFetchLocation = location
        lastFetchAt = attemptAt
        recordOutcome(if (received.cachedAtMs != null) WeatherOutcome.Cached else WeatherOutcome.Fetched, attemptAt)
        return cached
    }

    private fun recordOutcome(
        outcome: WeatherOutcome,
        attemptAt: Instant,
    ) = record(WeatherAttempt(outcome, attemptAt.toEpochMilli()))

    private fun shouldRefetch(location: Location): Boolean {
        // Attempt floor first, regardless of cache state. When it only guarded
        // the no-cache path, a STALE cache during an outage passed the age check
        // on every GPS tick (~1 Hz while moving) and hammered the endpoint — the
        // same storm the floor exists to prevent.
        val throttled =
            lastAttemptAt?.let { attempt ->
                Duration.between(attempt, clock.instant()).abs() < MIN_RETRY_INTERVAL
            } == true
        if (throttled) return false
        // Both are set with [cached], so neither is null once a forecast is held.
        val anchor = lastFetchLocation ?: return true
        val fetchedAt = lastFetchAt ?: return true
        val ageOk = Duration.between(fetchedAt, clock.instant()).abs() < REFRESH_INTERVAL
        val nearOk = anchor.distanceTo(location) < REFRESH_DISTANCE_M
        return !(ageOk && nearOk)
    }

    private companion object {
        val REFRESH_INTERVAL: Duration = Duration.ofMinutes(30)

        // Floor between refresh attempts — success or failure, with or without
        // a cached snapshot. Combined with If-Modified-Since this keeps api.met.no
        // traffic minimal (a refetch is usually a cheap 304).
        val MIN_RETRY_INTERVAL: Duration = Duration.ofMinutes(1)
        const val REFRESH_DISTANCE_M = 5_000f

        // The cause recorded for an answer that decodes but carries no current
        // temperature: nothing failed with an exception, yet the card stays empty.
        const val NO_USABLE_ENTRY = "no usable forecast entry"
    }
}
