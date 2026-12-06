@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.data.weather

import app.cash.turbine.test
import io.github.seijikohara.femto.testfixtures.fakeLocation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
class WeatherRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpClient

    // The test body, the repository's flow and the API call share one
    // dispatcher, so every step runs in order on virtual time.
    private val io = StandardTestDispatcher()

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        client = OkHttpClient()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun newApi(): MetNorwayApi =
        MetNorwayApi(
            client = client,
            baseUrl = server.url("/").toString(),
            userAgent = "FemtoCarLauncher/test (+https://example.com)",
            ioDispatcher = io,
        )

    @Test
    fun `maps current conditions from the first timeseries entry`() =
        runTest(io) {
            server.enqueue(MockResponse().setBody(FORECAST_BODY))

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
            server.enqueue(MockResponse().setBody(FORECAST_BODY))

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
            server.enqueue(MockResponse().setBody(FORECAST_BODY))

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
            server.enqueue(MockResponse().setBody(FORECAST_BODY))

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
            server.enqueue(MockResponse().setBody(CURRENT_PRECIP_BODY))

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
            server.enqueue(MockResponse().setBody(FORECAST_BODY))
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
            server.enqueue(MockResponse().setBody(OUT_OF_RANGE_TIME_BODY))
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
            server.enqueue(MockResponse().setBody(FORECAST_BODY))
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
            server.enqueue(MockResponse().setBody(FORECAST_BODY))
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
            server.enqueue(MockResponse().setBody(CURRENT_MINIMAL_BODY))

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
    private fun virtualClock(): Clock = VirtualClock(io.scheduler)

    private class VirtualClock(
        private val scheduler: TestCoroutineScheduler,
        private val zone: ZoneId = ZoneOffset.UTC,
    ) : Clock() {
        override fun getZone(): ZoneId = zone

        override fun withZone(zone: ZoneId): Clock = VirtualClock(scheduler, zone)

        override fun instant(): Instant = NOW.plusMillis(scheduler.currentTime)
    }

    private companion object {
        val NOW: Instant = Instant.parse("2026-05-01T05:32:00Z")

        // Three local days (UTC in tests). Day 1 starts at the current hour (05:00)
        // with six hourly entries, a midday entry and a 22:00 hourly entry; days 2
        // and 3 add three more hourly entries alongside their own midday entries.
        // The hourly slice takes all ten hourly entries (within the 24-cap), and
        // daily aggregation reduces each day to max/min temp and the symbol of the
        // entry nearest local noon.
        const val FORECAST_BODY = """
            {
              "properties": {
                "timeseries": [
                  { "time": "2026-05-01T05:00:00Z", "data": { "instant": { "details": { "air_temperature": 16.0, "wind_speed": 3.5, "wind_from_direction": 225.0, "relative_humidity": 60.0, "ultraviolet_index_clear_sky": 4.5 } }, "next_1_hours": { "summary": { "symbol_code": "clearsky_day" }, "details": { "precipitation_amount": 0.0 } } } },
                  { "time": "2026-05-01T06:00:00Z", "data": { "instant": { "details": { "air_temperature": 17.5 } }, "next_1_hours": { "summary": { "symbol_code": "clearsky_day" } } } },
                  { "time": "2026-05-01T07:00:00Z", "data": { "instant": { "details": { "air_temperature": 19.0 } }, "next_1_hours": { "summary": { "symbol_code": "partlycloudy_day" } } } },
                  { "time": "2026-05-01T08:00:00Z", "data": { "instant": { "details": { "air_temperature": 20.0 } }, "next_1_hours": { "summary": { "symbol_code": "partlycloudy_day" } } } },
                  { "time": "2026-05-01T09:00:00Z", "data": { "instant": { "details": { "air_temperature": 21.0 } }, "next_1_hours": { "summary": { "symbol_code": "cloudy" } } } },
                  { "time": "2026-05-01T10:00:00Z", "data": { "instant": { "details": { "air_temperature": 21.5 } }, "next_1_hours": { "summary": { "symbol_code": "lightrain" }, "details": { "precipitation_amount": 0.8, "probability_of_precipitation": 64.4 } } } },
                  { "time": "2026-05-01T12:00:00Z", "data": { "instant": { "details": { "air_temperature": 22.0 } }, "next_6_hours": { "summary": { "symbol_code": "rain" }, "details": { "precipitation_amount": 3.0, "probability_of_precipitation": 71.0 } } } },
                  { "time": "2026-05-01T22:00:00Z", "data": { "instant": { "details": { "air_temperature": 18.0 } }, "next_1_hours": { "summary": { "symbol_code": "cloudy" }, "details": { "probability_of_precipitation": 5.0 } }, "next_6_hours": { "summary": { "symbol_code": "heavyrain" }, "details": { "probability_of_precipitation": 90.0 } } } },
                  { "time": "2026-05-02T06:00:00Z", "data": { "instant": { "details": { "air_temperature": 14.0 } }, "next_1_hours": { "summary": { "symbol_code": "partlycloudy_day" } } } },
                  { "time": "2026-05-02T12:00:00Z", "data": { "instant": { "details": { "air_temperature": 23.0 } }, "next_6_hours": { "summary": { "symbol_code": "partlycloudy_day" } } } },
                  { "time": "2026-05-02T18:00:00Z", "data": { "instant": { "details": { "air_temperature": 15.0 } }, "next_1_hours": { "summary": { "symbol_code": "cloudy" } } } },
                  { "time": "2026-05-03T06:00:00Z", "data": { "instant": { "details": { "air_temperature": 13.0 } }, "next_1_hours": { "summary": { "symbol_code": "cloudy" } } } },
                  { "time": "2026-05-03T12:00:00Z", "data": { "instant": { "details": { "air_temperature": 21.0 } }, "next_6_hours": { "summary": { "symbol_code": "lightrainshowers_day" }, "details": { "probability_of_precipitation": 55.0, "air_temperature_max": 25.0, "air_temperature_min": 10.0 } } } }
                ]
              }
            }
        """

        // The current entry carries a 1-hour block (probability 17.4, to check
        // rounding, and amount 0.4) AND a 6-hour block (90 and 3.0). Only the
        // 1-hour values answer "the hour ahead", so the snapshot must take 17 and
        // 0.4 and ignore 90 and 3.0.
        const val CURRENT_PRECIP_BODY = """
            {
              "properties": {
                "timeseries": [
                  { "time": "2026-05-01T05:00:00Z", "data": { "instant": { "details": { "air_temperature": 12.0 } }, "next_1_hours": { "summary": { "symbol_code": "rain" }, "details": { "precipitation_amount": 0.4, "probability_of_precipitation": 17.4 } }, "next_6_hours": { "summary": { "symbol_code": "rain" }, "details": { "precipitation_amount": 3.0, "probability_of_precipitation": 90.0 } } } }
                ]
              }
            }
        """

        // A readable current entry beside an hourly entry whose time lies past
        // the last year a local date can hold.
        const val OUT_OF_RANGE_TIME_BODY = """
            {
              "properties": {
                "timeseries": [
                  { "time": "2026-05-01T05:00:00Z", "data": { "instant": { "details": { "air_temperature": 12.0 } }, "next_1_hours": { "summary": { "symbol_code": "rain" } } } },
                  { "time": "+1000000000-01-01T00:00:00Z", "data": { "instant": { "details": { "air_temperature": 13.0 } }, "next_1_hours": { "summary": { "symbol_code": "rain" } } } }
                ]
              }
            }
        """

        // A single entry carrying only air_temperature and a symbol, every other
        // instant field absent.
        const val CURRENT_MINIMAL_BODY = """
            {
              "properties": {
                "timeseries": [
                  { "time": "2026-05-01T05:00:00Z", "data": { "instant": { "details": { "air_temperature": 18.5 } }, "next_1_hours": { "summary": { "symbol_code": "clearsky_day" } } } }
                ]
              }
            }
        """
    }
}
