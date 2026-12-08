@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.data.weather

import app.cash.turbine.test
import io.github.seijikohara.femto.data.clock.ClockTick
import io.github.seijikohara.femto.testfixtures.MET_CURRENT_MINIMAL_BODY
import io.github.seijikohara.femto.testfixtures.MET_CURRENT_PRECIP_BODY
import io.github.seijikohara.femto.testfixtures.MET_OUT_OF_RANGE_TIME_BODY
import io.github.seijikohara.femto.testfixtures.MET_THREE_DAY_BODY
import io.github.seijikohara.femto.testfixtures.TEST_USER_AGENT
import io.github.seijikohara.femto.testfixtures.fakeLocation
import io.github.seijikohara.femto.testfixtures.loopbackUrl
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
class WeatherRepositoryTest {
    @get:Rule
    val server = MockWebServer()

    @get:Rule
    val cacheDir = TemporaryFolder()

    private lateinit var client: OkHttpClient

    // The test body, the repository's flow and the API call share one
    // dispatcher, so every step runs in order on virtual time.
    private val io = StandardTestDispatcher()

    @Before
    fun setUp() {
        client = OkHttpClient()
    }

    private fun newApi(): MetNorwayApi =
        MetNorwayApi(
            client = client,
            baseUrl = server.loopbackUrl("/"),
            userAgent = TEST_USER_AGENT,
            ioDispatcher = io,
        )

    @Test
    fun `maps current conditions from the first timeseries entry`() =
        runTest(io) {
            server.enqueue(MockResponse().setBody(MET_THREE_DAY_BODY))

            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(fakeLocation()),
                    clockFlow = emptyFlow(),
                    clock = Clock.fixed(NOW, ZoneOffset.UTC),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                )

            repo.snapshotFlow().test {
                val snapshot = assertNotNull(awaitItem())
                assertEquals(16.0, snapshot.tempC, 0.0)
                assertEquals(WeatherCode.CLEAR, snapshot.code)
                // MET's 3.5 m/s is stored unconverted.
                assertEquals(3.5, snapshot.windMs, 1e-9)
                assertEquals(4.5, snapshot.uvIndex)
                assertEquals(60, snapshot.humidityPercent)
                assertTrue(snapshot.isDay)
                // Sun times are computed on-device, not delivered by MET.
                assertNotNull(snapshot.sunrise)
                assertNotNull(snapshot.sunset)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `slices up to twenty-four hourly entries starting at the current hour`() =
        runTest(io) {
            server.enqueue(MockResponse().setBody(MET_THREE_DAY_BODY))

            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(fakeLocation()),
                    clockFlow = emptyFlow(),
                    clock = Clock.fixed(NOW, ZoneOffset.UTC),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                )

            repo.snapshotFlow().test {
                val snapshot = assertNotNull(awaitItem())
                // The fake API carries 10 hourly-resolution entries (a
                // next_1_hours block) spread across all three fixture days; the
                // 24-cap returns them all.
                assertEquals(10, snapshot.hourly.size)
                assertEquals(LocalTime.of(5, 0), snapshot.hourly[0].time)
                assertEquals(LocalTime.of(6, 0), snapshot.hourly[9].time)
                assertEquals(17.5, snapshot.hourly[1].tempC, 0.0)
                assertEquals(WeatherCode.PARTLY_CLOUDY, snapshot.hourly[2].code)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `aggregates the timeseries into daily max min and a midday symbol`() =
        runTest(io) {
            server.enqueue(MockResponse().setBody(MET_THREE_DAY_BODY))

            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(fakeLocation()),
                    clockFlow = emptyFlow(),
                    clock = Clock.fixed(NOW, ZoneOffset.UTC),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                )

            repo.snapshotFlow().test {
                val snapshot = assertNotNull(awaitItem())
                assertEquals(3, snapshot.daily.size)
                assertEquals(22.0, snapshot.daily[0].tempMaxC, 0.0)
                assertEquals(16.0, snapshot.daily[0].tempMinC, 0.0)
                assertEquals(WeatherCode.RAIN, snapshot.daily[0].code)
                assertEquals(WeatherCode.PARTLY_CLOUDY, snapshot.daily[1].code)
                assertEquals(WeatherCode.RAIN_SHOWERS, snapshot.daily[2].code)
                // Day 3's only tail entry (6 h block, no 1 h block) widens the
                // envelope beyond its two instant samples (13 / 21) via the
                // block's air_temperature_max/min.
                assertEquals(25.0, snapshot.daily[2].tempMaxC, 0.0)
                assertEquals(10.0, snapshot.daily[2].tempMinC, 0.0)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `maps precipitation and wind direction through to the snapshot`() =
        runTest(io) {
            server.enqueue(MockResponse().setBody(MET_THREE_DAY_BODY))

            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(fakeLocation()),
                    clockFlow = emptyFlow(),
                    clock = Clock.fixed(NOW, ZoneOffset.UTC),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                )

            repo.snapshotFlow().test {
                val snapshot = assertNotNull(awaitItem())
                assertEquals(225.0, assertNotNull(snapshot.windDirectionDeg), 0.0)
                // 10:00 carries a next_1_hours details block; probability rounds.
                val rainyHour = snapshot.hourly[5]
                assertEquals(0.8, assertNotNull(rainyHour.precipitationMm), 0.0)
                assertEquals(64, rainyHour.precipitationProbabilityPercent)
                // An hour without the block stays null, not zero.
                assertEquals(null, snapshot.hourly[1].precipitationMm)
                assertEquals(null, snapshot.hourly[1].precipitationProbabilityPercent)
                // Daily peak probability. Day 1: the 12:00 entry has no 1 h block
                // so its 6 h probability (71) counts; the 22:00 entry has BOTH —
                // its overnight-reaching 6 h block (90) must NOT leak into day 1,
                // only its 1 h probability (5) counts -> peak 71, not 90. Day 2
                // has none -> null. Day 3's tail entry contributes 55.
                assertEquals(71, snapshot.daily[0].precipitationProbabilityPercent)
                assertEquals(null, snapshot.daily[1].precipitationProbabilityPercent)
                assertEquals(55, snapshot.daily[2].precipitationProbabilityPercent)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the current hour's precipitation comes from the 1-hour block only`() =
        runTest(io) {
            server.enqueue(MockResponse().setBody(MET_CURRENT_PRECIP_BODY))

            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(fakeLocation()),
                    clockFlow = emptyFlow(),
                    clock = Clock.fixed(NOW, ZoneOffset.UTC),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                )

            repo.snapshotFlow().test {
                val snapshot = assertNotNull(awaitItem())
                assertEquals(17, snapshot.precipitationProbabilityPercent)
                assertEquals(0.4, assertNotNull(snapshot.precipitationMm), 0.0)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `returns null when http call fails`() =
        runTest(io) {
            server.enqueue(MockResponse().setResponseCode(500))

            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(fakeLocation()),
                    clockFlow = emptyFlow(),
                    clock = Clock.systemUTC(),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                )

            repo.snapshotFlow().test {
                assertNull(awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `returns null when location is null`() =
        runTest(io) {
            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(null),
                    clockFlow = emptyFlow(),
                    clock = Clock.systemUTC(),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                )

            repo.snapshotFlow().test {
                assertNull(awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `records a fetch with the time of its attempt`() =
        runTest(io) {
            server.enqueue(MockResponse().setBody(MET_THREE_DAY_BODY))
            val attempts = mutableListOf<WeatherAttempt>()

            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(fakeLocation()),
                    clockFlow = emptyFlow(),
                    clock = Clock.fixed(NOW, ZoneOffset.UTC),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                    record = { attempts += it },
                )

            repo.snapshotFlow().test {
                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }

            assertEquals(listOf(WeatherAttempt(WeatherOutcome.Fetched, NOW.toEpochMilli())), attempts)
        }

    // In airplane mode after a fresh start, the HTTP disk cache answered the
    // first refresh without the network, and the report still said "fetched".
    @Test
    fun `records a forecast the disk cache served without the network as cached`() =
        runTest(io) {
            client =
                OkHttpClient
                    .Builder()
                    .cache(Cache(cacheDir.newFolder(), CACHE_BYTES))
                    .build()
            server.enqueue(
                MockResponse()
                    .setBody(MET_THREE_DAY_BODY)
                    .setHeader("Expires", httpDate(Instant.now().plusSeconds(3600))),
            )
            val attempts = mutableListOf<WeatherAttempt>()

            // Two repositories over one disk cache: the second is the fresh
            // start, whose refresh the unexpired cache entry answers.
            repeat(2) {
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(fakeLocation()),
                    clockFlow = emptyFlow(),
                    clock = Clock.fixed(NOW, ZoneOffset.UTC),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                    record = { attempts += it },
                ).snapshotFlow().test {
                    awaitItem()
                    cancelAndIgnoreRemainingEvents()
                }
            }

            assertEquals(1, server.requestCount)
            assertEquals(listOf(WeatherOutcome.Fetched, WeatherOutcome.Cached), attempts.map { it.outcome })
        }

    // A cache-only answer was stamped with the time the cache was read, so the
    // card's "as of" caption took an old forecast for a fresh one.
    @Test
    fun `dates a forecast the disk cache served by its original fetch`() =
        runTest(io) {
            client =
                OkHttpClient
                    .Builder()
                    .cache(Cache(cacheDir.newFolder(), CACHE_BYTES))
                    .build()
            server.enqueue(
                MockResponse()
                    .setBody(MET_THREE_DAY_BODY)
                    .setHeader("Expires", httpDate(Instant.now().plusSeconds(3600))),
            )
            // The disk cache keeps the system time of the network answer.
            val beforeFetch = Instant.ofEpochMilli(System.currentTimeMillis())
            val snapshots = mutableListOf<WeatherSnapshot?>()
            listOf(NOW, NOW.plusSeconds(CACHE_READ_DELAY_S)).forEach { now ->
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(fakeLocation()),
                    clockFlow = emptyFlow(),
                    clock = Clock.fixed(now, ZoneOffset.UTC),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                ).snapshotFlow().test {
                    snapshots += awaitItem()
                    cancelAndIgnoreRemainingEvents()
                }
            }
            val afterFetch = Instant.ofEpochMilli(System.currentTimeMillis())

            assertEquals(1, server.requestCount)
            assertEquals(NOW, assertNotNull(snapshots[0]).fetchedAt)
            val cachedAt = assertNotNull(snapshots[1]).fetchedAt
            assertTrue(cachedAt in beforeFetch..afterFetch, "fetchedAt $cachedAt")
        }

    // A cache-served forecast carries its original, older fetch time; the
    // refresh schedule ran on it and asked again on every minute tick while
    // the disk cache stayed fresh. The disk cache dates its entry and judges
    // its freshness by the wall clock, so the repository's clock here starts
    // on the wall clock too, CACHE_READ_DELAY_S after the seeding fetch.
    @Test
    fun `schedules the refresh after a cache-served forecast on the request time`() =
        runTest(io) {
            client =
                OkHttpClient
                    .Builder()
                    .cache(Cache(cacheDir.newFolder(), CACHE_BYTES))
                    .build()
            server.enqueue(
                MockResponse()
                    .setBody(MET_THREE_DAY_BODY)
                    .setHeader("Expires", httpDate(Instant.now().plusSeconds(3600))),
            )
            // Seeds the disk cache, as the process before a fresh start did.
            WeatherRepository(
                api = newApi(),
                locationFlow = flowOf(fakeLocation()),
                clockFlow = emptyFlow(),
                clock = Clock.fixed(NOW, ZoneOffset.UTC),
                zoneProvider = { ZoneOffset.UTC },
                ioDispatcher = io,
            ).snapshotFlow().test {
                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }
            val seededAt = Instant.ofEpochMilli(System.currentTimeMillis())
            val attempts = mutableListOf<WeatherAttempt>()
            val tick = ClockTick(LocalTime.NOON, LocalDate.of(2026, 5, 1))
            val clock = virtualClock(start = seededAt.plusSeconds(CACHE_READ_DELAY_S))

            WeatherRepository(
                api = newApi(),
                locationFlow = flowOf(fakeLocation()),
                clockFlow =
                    flow {
                        delay(61.seconds)
                        emit(tick)
                        delay(30.minutes)
                        emit(tick)
                    },
                clock = clock,
                zoneProvider = { ZoneOffset.UTC },
                ioDispatcher = io,
                record = { attempts += it },
            ).snapshotFlow().test {
                // The premise: the disk cache served the first refresh, and its
                // forecast is CACHE_READ_DELAY_S old, past the 30-minute
                // refresh interval.
                val served = assertNotNull(awaitItem())
                assertEquals(listOf(WeatherOutcome.Cached), attempts.map { it.outcome })
                assertTrue(
                    Duration.between(served.fetchedAt, clock.instant()) >= Duration.ofSeconds(CACHE_READ_DELAY_S),
                )
                awaitItem()
                assertEquals(listOf(WeatherOutcome.Cached), attempts.map { it.outcome }, "a request on the minute tick")
                awaitItem()
                assertEquals(
                    listOf(WeatherOutcome.Cached, WeatherOutcome.Cached),
                    attempts.map { it.outcome },
                    "the request after the refresh interval",
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `records a refusal with the service's HTTP code`() =
        runTest(io) {
            server.enqueue(MockResponse().setResponseCode(500))
            val attempts = mutableListOf<WeatherAttempt>()

            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(fakeLocation()),
                    clockFlow = emptyFlow(),
                    clock = Clock.fixed(NOW, ZoneOffset.UTC),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                    record = { attempts += it },
                )

            repo.snapshotFlow().test {
                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }

            assertEquals(listOf(WeatherAttempt(WeatherOutcome.Refused(500), NOW.toEpochMilli())), attempts)
        }

    @Test
    fun `records an answer without a current temperature as a failure`() =
        runTest(io) {
            server.enqueue(MockResponse().setBody("""{ "properties": { "timeseries": [] } }"""))
            val attempts = mutableListOf<WeatherAttempt>()

            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(fakeLocation()),
                    clockFlow = emptyFlow(),
                    clock = Clock.fixed(NOW, ZoneOffset.UTC),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                    record = { attempts += it },
                )

            repo.snapshotFlow().test {
                assertNull(awaitItem())
                cancelAndIgnoreRemainingEvents()
            }

            assertEquals(
                listOf(WeatherAttempt(WeatherOutcome.Failed("no usable forecast entry"), NOW.toEpochMilli())),
                attempts,
            )
        }

    @Test
    fun `an answer the mapping cannot read is recorded as a failure, not thrown`() =
        runTest(io) {
            // Instant.parse accepts a year past LocalDateTime's range, and
            // placing it in a zone then throws a DateTimeException.
            server.enqueue(MockResponse().setBody(MET_OUT_OF_RANGE_TIME_BODY))
            val attempts = mutableListOf<WeatherAttempt>()

            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(fakeLocation()),
                    clockFlow = emptyFlow(),
                    clock = Clock.fixed(NOW, ZoneOffset.UTC),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                    record = { attempts += it },
                )

            repo.snapshotFlow().test {
                assertNull(awaitItem())
                awaitComplete()
            }

            assertEquals(
                listOf(WeatherAttempt(WeatherOutcome.Failed("DateTimeException"), NOW.toEpochMilli())),
                attempts,
            )
        }

    @Test
    fun `records waiting for a fix while no fix has arrived`() =
        runTest(io) {
            val attempts = mutableListOf<WeatherAttempt>()

            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(null),
                    clockFlow = emptyFlow(),
                    clock = Clock.fixed(NOW, ZoneOffset.UTC),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                    record = { attempts += it },
                )

            repo.snapshotFlow().test {
                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }

            assertEquals(listOf(WeatherAttempt(WeatherOutcome.NoFix, NOW.toEpochMilli())), attempts)
        }

    @Test
    fun `a fix lost after an attempt keeps that attempt's outcome`() =
        runTest(io) {
            server.enqueue(MockResponse().setResponseCode(500))
            val attempts = mutableListOf<WeatherAttempt>()

            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(fakeLocation(), null),
                    clockFlow = emptyFlow(),
                    clock = Clock.fixed(NOW, ZoneOffset.UTC),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                    record = { attempts += it },
                )

            repo.snapshotFlow().test {
                awaitItem()
                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }

            assertEquals(listOf(WeatherAttempt(WeatherOutcome.Refused(500), NOW.toEpochMilli())), attempts)
        }

    @Test
    fun `throttles outage retries within the minimum retry interval to a single request`() =
        runTest(io) {
            // Sustained outage: every forecast call fails.
            server.enqueue(MockResponse().setResponseCode(500))
            server.enqueue(MockResponse().setResponseCode(500))

            // The second fix arrives 10s after the first, inside
            // MIN_RETRY_INTERVAL. The delay runs on virtual time, which the
            // clock reads, and the first attempt completes before time moves.
            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow =
                        flow {
                            emit(fakeLocation())
                            delay(10.seconds)
                            emit(fakeLocation())
                        },
                    clockFlow = emptyFlow(),
                    clock = virtualClock(),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                )

            repo.snapshotFlow().test {
                assertNull(awaitItem())
                // The throttled second emit re-emits the still-null snapshot.
                assertNull(awaitItem())
                cancelAndIgnoreRemainingEvents()
            }

            // Only the first attempt hit the network; the second was throttled.
            assertEquals(1, server.requestCount)
        }

    @Test
    fun `retries after the minimum retry interval elapses during an outage`() =
        runTest(io) {
            server.enqueue(MockResponse().setResponseCode(500))
            server.enqueue(MockResponse().setResponseCode(500))

            // The second fix arrives 61s after the first (just past
            // MIN_RETRY_INTERVAL), so it triggers a real retry.
            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow =
                        flow {
                            emit(fakeLocation())
                            delay(61.seconds)
                            emit(fakeLocation())
                        },
                    clockFlow = emptyFlow(),
                    clock = virtualClock(),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                )

            repo.snapshotFlow().test {
                assertNull(awaitItem())
                assertNull(awaitItem())
                cancelAndIgnoreRemainingEvents()
            }

            assertEquals(2, server.requestCount)
        }

    @Test
    fun `applies the retry floor after a failed refresh of a stale cache`() =
        runTest(io) {
            // First call succeeds and seeds the cache; the outage starts after.
            server.enqueue(MockResponse().setBody(MET_THREE_DAY_BODY))
            server.enqueue(MockResponse().setResponseCode(500))
            server.enqueue(MockResponse().setResponseCode(500))

            // Staleness is driven by DISTANCE (each fix ~10 km from the last, far
            // past REFRESH_DISTANCE_M) so the cache ages play no role. The failed
            // second attempt happens at +2min, and the third emission arrives 10s
            // after that failure — inside MIN_RETRY_INTERVAL, so it must not reach
            // the network even though the fix has moved far enough to warrant a
            // refresh.
            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow =
                        flow {
                            emit(fakeLocation())
                            delay(2.minutes)
                            emit(fakeLocation(latitude = 35.7480))
                            delay(10.seconds)
                            emit(fakeLocation(latitude = 35.8380))
                        },
                    clockFlow = emptyFlow(),
                    clock = virtualClock(),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                )

            repo.snapshotFlow().test {
                assertNotNull(awaitItem()) // fetched and cached
                assertNotNull(awaitItem()) // failed refresh keeps the cache
                assertNotNull(awaitItem()) // floored: cache again, no request
                cancelAndIgnoreRemainingEvents()
            }

            // The success plus ONE failed stale retry; before the global floor the
            // third emission fired a request too (once per GPS tick in production).
            assertEquals(2, server.requestCount)
        }

    @Test
    fun `keeps the floor after a successful fetch even when the fix moves far`() =
        runTest(io) {
            server.enqueue(MockResponse().setBody(MET_THREE_DAY_BODY))
            server.enqueue(MockResponse().setResponseCode(500))

            // The second fix arrives 30s after the successful fetch, 10 km away —
            // beyond REFRESH_DISTANCE_M but inside MIN_RETRY_INTERVAL. The floor
            // wins: a real vehicle cannot cover 5 km inside the one-minute floor,
            // so the distance trigger never needs to bypass it.
            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow =
                        flow {
                            emit(fakeLocation())
                            delay(30.seconds)
                            emit(fakeLocation(latitude = 35.7480))
                        },
                    clockFlow = emptyFlow(),
                    clock = virtualClock(),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                )

            repo.snapshotFlow().test {
                assertNotNull(awaitItem())
                assertNotNull(awaitItem())
                cancelAndIgnoreRemainingEvents()
            }

            assertEquals(1, server.requestCount)
        }

    @Test
    fun `yields a snapshot from temperature and code when secondary instant fields are missing`() =
        runTest(io) {
            // An instant block lacking wind_speed, relative_humidity, and UV must
            // still decode and fall back to sensible defaults instead of discarding
            // the reading.
            server.enqueue(MockResponse().setBody(MET_CURRENT_MINIMAL_BODY))

            val repo =
                WeatherRepository(
                    api = newApi(),
                    locationFlow = flowOf(fakeLocation()),
                    clockFlow = emptyFlow(),
                    clock = Clock.fixed(NOW, ZoneOffset.UTC),
                    zoneProvider = { ZoneOffset.UTC },
                    ioDispatcher = io,
                )

            repo.snapshotFlow().test {
                val snapshot = assertNotNull(awaitItem())
                assertEquals(18.5, snapshot.tempC, 0.0)
                assertEquals(WeatherCode.CLEAR, snapshot.code)
                assertEquals(0.0, snapshot.windMs, 0.0)
                assertNull(snapshot.humidityPercent)
                assertNull(snapshot.uvIndex)
                assertTrue(snapshot.isDay)
                cancelAndIgnoreRemainingEvents()
            }
        }

    // NOW plus the virtual time the test has advanced, so a delay between two
    // fixes moves the repository's clock by exactly that much.
    private fun virtualClock(start: Instant = NOW): Clock = VirtualClock(io.scheduler, start)

    private class VirtualClock(
        private val scheduler: TestCoroutineScheduler,
        private val start: Instant,
        private val zone: ZoneId = ZoneOffset.UTC,
    ) : Clock() {
        override fun getZone(): ZoneId = zone

        override fun withZone(zone: ZoneId): Clock = VirtualClock(scheduler, start, zone)

        override fun instant(): Instant = start.plusMillis(scheduler.currentTime)
    }

    private companion object {
        val NOW: Instant = Instant.parse("2026-05-01T05:32:00Z")
        const val CACHE_BYTES = 1L * 1024 * 1024

        // The fresh start that reads the cache comes 50 minutes after the fetch.
        const val CACHE_READ_DELAY_S = 50L * 60

        fun httpDate(instant: Instant): String =
            DateTimeFormatter.RFC_1123_DATE_TIME.withZone(ZoneOffset.UTC).format(instant)
    }
}
