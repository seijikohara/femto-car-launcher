package io.github.seijikohara.femto.data.weather

import io.github.seijikohara.femto.testfixtures.fakeLocation
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * The MET-to-snapshot mapping on hand-built forecasts, without a server: the
 * per-caller symbol order, the null paths, the hourly slice, the 6-hour tail
 * rule and the zone's local calendar. Robolectric only supplies
 * android.location.Location for the sun times.
 */
@RunWith(RobolectricTestRunner::class)
internal class MetForecastMappingTest {
    @Test
    fun `the current symbol prefers the 1-hour block over the 6-hour block`() {
        val forecast =
            forecastOf(entry("2026-05-01T05:00:00Z", oneHour = period("clearsky_night"), sixHour = period("rain")))

        val snapshot = assertNotNull(forecast.toSnapshot(fakeLocation(), ZoneOffset.UTC, NOW))

        assertEquals(WeatherCode.CLEAR, snapshot.code)
        assertFalse(snapshot.isDay)
    }

    @Test
    fun `the current symbol falls back to the 6-hour block`() {
        val forecast = forecastOf(entry("2026-05-01T05:00:00Z", sixHour = period("rain")))

        val snapshot = assertNotNull(forecast.toSnapshot(fakeLocation(), ZoneOffset.UTC, NOW))

        assertEquals(WeatherCode.RAIN, snapshot.code)
    }

    @Test
    fun `the snapshot is stamped with the given now`() {
        val forecast = forecastOf(entry("2026-05-01T05:00:00Z", oneHour = period("cloudy")))

        val snapshot = assertNotNull(forecast.toSnapshot(fakeLocation(), ZoneOffset.UTC, NOW))

        assertEquals(NOW, snapshot.fetchedAt)
    }

    @Test
    fun `no snapshot without a first entry or its air temperature`() {
        assertNull(MetForecast().toSnapshot(fakeLocation(), ZoneOffset.UTC, NOW))
        assertNull(
            forecastOf(entry("2026-05-01T05:00:00Z", temp = null, oneHour = period("cloudy")))
                .toSnapshot(fakeLocation(), ZoneOffset.UTC, NOW),
        )
    }

    @Test
    fun `the daily symbol prefers the 6-hour block, then the 1-hour, then the 12-hour`() {
        val days =
            dailyForecasts(
                listOf(
                    entry(
                        "2026-05-01T12:00:00Z",
                        oneHour = period("cloudy"),
                        sixHour = period("rain"),
                        twelveHour = period("fog"),
                    ),
                    entry("2026-05-02T12:00:00Z", oneHour = period("cloudy"), twelveHour = period("fog")),
                    entry("2026-05-03T12:00:00Z", twelveHour = period("fog")),
                ),
                ZoneOffset.UTC,
            )

        assertEquals(listOf(WeatherCode.RAIN, WeatherCode.CLOUDY, WeatherCode.FOG), days.map { it.code })
    }

    @Test
    fun `a 6-hour block counts toward the day only where no 1-hour block exists`() {
        val day =
            dailyForecasts(
                listOf(
                    // Near entry: its 6-hour block reaches past the day and must not count.
                    entry(
                        "2026-05-01T06:00:00Z",
                        temp = 10.0,
                        oneHour = period("cloudy", probability = 5.0),
                        sixHour = period("rain", probability = 90.0, max = 40.0, min = -5.0),
                    ),
                    // Tail entry: no 1-hour block, so its 6-hour block counts.
                    entry(
                        "2026-05-01T18:00:00Z",
                        temp = 12.0,
                        sixHour = period("rain", probability = 55.0, max = 25.0, min = 2.0),
                    ),
                ),
                ZoneOffset.UTC,
            ).single()

        assertEquals(55, day.precipitationProbabilityPercent)
        assertEquals(25.0, day.tempMaxC, 0.0)
        assertEquals(2.0, day.tempMinC, 0.0)
    }

    @Test
    fun `days follow the local calendar of the given zone`() {
        val timeseries =
            listOf(
                entry("2026-05-01T20:00:00Z", oneHour = period("cloudy")),
                entry("2026-05-02T02:00:00Z", oneHour = period("cloudy")),
            )

        assertEquals(
            listOf(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 2)),
            dailyForecasts(timeseries, ZoneOffset.UTC).map { it.date },
        )
        assertEquals(
            listOf(LocalDate.of(2026, 5, 2)),
            dailyForecasts(timeseries, ZoneOffset.ofHours(9)).map { it.date },
        )
    }

    @Test
    fun `the hourly slice keeps 1-hour entries and caps after dropping unreadable ones`() {
        val timeseries =
            listOf(
                // Dropped: no air temperature.
                entry("2026-05-01T00:00:00Z", temp = null, oneHour = period("cloudy")),
                // Skipped: no 1-hour block.
                entry("2026-05-01T00:30:00Z", sixHour = period("rain")),
            ) +
                (1..30).map { hour ->
                    entry(
                        Instant.parse("2026-05-01T00:00:00Z").plusSeconds(hour * 3600L).toString(),
                        oneHour = period("cloudy"),
                    )
                }

        val hours = hourlySlice(timeseries, ZoneOffset.UTC)

        assertEquals(24, hours.size)
        assertEquals(LocalTime.of(1, 0), hours.first().time)
        assertEquals(LocalTime.of(0, 0), hours.last().time)
    }

    private companion object {
        val NOW: Instant = Instant.parse("2026-05-01T05:32:00Z")

        fun forecastOf(vararg entries: MetForecast.Timeseries) = MetForecast(MetForecast.Properties(entries.toList()))

        fun entry(
            time: String,
            temp: Double? = 15.0,
            oneHour: MetForecast.Period? = null,
            sixHour: MetForecast.Period? = null,
            twelveHour: MetForecast.Period? = null,
        ) = MetForecast.Timeseries(
            time = time,
            data =
                MetForecast.EntryData(
                    instant = MetForecast.Instant(MetForecast.InstantDetails(airTemperature = temp)),
                    next1Hours = oneHour,
                    next6Hours = sixHour,
                    next12Hours = twelveHour,
                ),
        )

        fun period(
            symbol: String,
            probability: Double? = null,
            max: Double? = null,
            min: Double? = null,
        ) = MetForecast.Period(
            summary = MetForecast.Summary(symbol),
            details =
                MetForecast.PeriodDetails(
                    probabilityOfPrecipitation = probability,
                    airTemperatureMax = max,
                    airTemperatureMin = min,
                ),
        )
    }
}
