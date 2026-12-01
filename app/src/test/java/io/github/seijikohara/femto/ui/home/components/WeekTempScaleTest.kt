package io.github.seijikohara.femto.ui.home.components

import io.github.seijikohara.femto.data.weather.DailyForecast
import io.github.seijikohara.femto.data.weather.WeatherCode
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The weather panel's week-wide scale for the daily range bars: it runs from the
 * week's lowest minimum to its highest maximum, never across less than one
 * degree, and places a temperature on it as a clamped 0..1 fraction.
 */
class WeekTempScaleTest {
    @Test
    fun `the scale runs from the lowest minimum to the highest maximum`() {
        val daily = listOf(day(min = 5.0, max = 20.0), day(min = 2.0, max = 12.0))

        assertEquals(WeekTempScale(min = 2.0, span = 18.0), weekTempScaleOrNull(daily))
    }

    @Test
    fun `a flat week still spans one degree`() {
        val daily = listOf(day(min = 10.0, max = 10.0), day(min = 10.0, max = 10.0))

        assertEquals(WeekTempScale(min = 10.0, span = 1.0), weekTempScaleOrNull(daily))
    }

    @Test
    fun `a forecast without days has no scale`() {
        assertNull(weekTempScaleOrNull(emptyList()))
    }

    @Test
    fun `a temperature inside the week maps to its share of the span`() {
        assertEquals(0.5f, WeekTempScale(min = 2.0, span = 18.0).fractionOf(11.0))
    }

    @Test
    fun `a temperature outside the week clamps to the bar's ends`() {
        val scale = WeekTempScale(min = 2.0, span = 18.0)

        assertEquals(0f, scale.fractionOf(-5.0))
        assertEquals(1f, scale.fractionOf(30.0))
    }

    private fun day(
        min: Double,
        max: Double,
    ) = DailyForecast(date = LocalDate.of(2026, 5, 1), tempMaxC = max, tempMinC = min, code = WeatherCode.CLEAR)
}
