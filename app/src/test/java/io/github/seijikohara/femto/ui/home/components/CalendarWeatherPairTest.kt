package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.calendar.CalendarSnapshot
import io.github.seijikohara.femto.data.calendar.DayCell
import io.github.seijikohara.femto.data.calendar.EventItem
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.testfixtures.fakeCalendarSnapshot
import io.github.seijikohara.femto.testfixtures.fakeHomeUiState
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The calendar and weather cards side by side in [FloatingCardColumn]: the two take one height, the taller of the
 * weather card at its glance rows ([FORECAST_GLANCE_ROWS], measured from [WeatherHeightSample]) and the calendar's own
 * agenda, and the weather card's height holds through its states. The column is 412 dp wide with a 12 dp gap, so each
 * card of the pair is 200 dp wide; mdpi makes a dp one pixel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w600dp-h1600dp-mdpi")
class CalendarWeatherPairTest {
    @get:Rule
    val rule = createComposeRule()

    private var weather by mutableStateOf<WeatherSnapshot?>(freshWeather())

    // Composes the column, and beside it the height sample at the weather card's width, placed here so the test can
    // read the height the pair measures from it.
    private fun setPair(
        calendar: CalendarSnapshot,
        panels: PanelVisibility = PanelVisibility(music = false),
    ) {
        rule.setContent {
            FemtoTheme {
                Column {
                    FloatingCardColumn(
                        uiState = fakeHomeUiState(weather = weather).copy(calendar = calendar),
                        temperatureUnit = TemperatureUnit.CELSIUS,
                        speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                        panels = panels,
                        cardGap = CardGap,
                        calendarTrailing = false,
                        is24Hour = true,
                        hazeState = rememberHazeState(),
                        glassConfig = GlassConfig(),
                        onAction = {},
                        onExpandNowPlaying = {},
                        onExpandCalendar = {},
                        onExpandWeather = {},
                        onExpandInfo = {},
                        modifier = Modifier.width(ColumnWidth),
                    )
                    Box(Modifier.width(CardWidth).testTag(SAMPLE_TAG)) {
                        WeatherHeightSample(TemperatureUnit.CELSIUS, SpeedUnit.KILOMETERS_PER_HOUR, is24Hour = true)
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun heightOf(tag: String): Dp =
        rule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot().height

    @Test
    fun `beside a light calendar both cards take the weather card's glance height`() {
        setPair(LightCalendar)
        val glance = heightOf(SAMPLE_TAG)
        assertEquals(listOf(glance, glance), listOf(heightOf(CALENDAR_CARD_TAG), heightOf(WEATHER_CARD_TAG)))
    }

    @Test
    fun `a busy calendar makes the pair taller than the glance height and the weather card follows`() {
        setPair(BusyCalendar)
        val calendar = heightOf(CALENDAR_CARD_TAG)
        assertTrue(calendar > heightOf(SAMPLE_TAG), "calendar $calendar, glance ${heightOf(SAMPLE_TAG)}")
        assertEquals(calendar, heightOf(WEATHER_CARD_TAG))
    }

    @Test
    fun `a lone weather card keeps its height when its data goes`() {
        setPair(LightCalendar, PanelVisibility(calendar = false, music = false))
        val withData = heightOf(WEATHER_CARD_TAG)
        weather = null
        rule.waitForIdle()
        assertEquals(listOf(heightOf(SAMPLE_TAG), withData), listOf(withData, heightOf(WEATHER_CARD_TAG)))
    }

    @Test
    fun `the height sample matches a stale weather card at the glance rows and a fresh one fits inside it`() {
        rule.setContent {
            FemtoTheme {
                Column {
                    // Each left to size itself, as nothing raises its height to the sample's.
                    LooseWeatherCard(fakeWeatherSnapshot(), STALE_TAG)
                    LooseWeatherCard(freshWeather(), FRESH_TAG)
                    Box(Modifier.width(CardWidth).testTag(SAMPLE_TAG)) {
                        WeatherHeightSample(TemperatureUnit.CELSIUS, SpeedUnit.KILOMETERS_PER_HOUR, is24Hour = true)
                    }
                }
            }
        }
        rule.waitForIdle()
        val sample = heightOf(SAMPLE_TAG)
        val fresh = heightOf(FRESH_TAG)
        assertEquals(sample, heightOf(STALE_TAG))
        assertTrue(fresh < sample, "fresh $fresh, sample $sample")
    }

    @Test
    fun `the pair's height sample does not reach a screen reader`() {
        setPair(LightCalendar)
        // The weather card's own expand label alone: neither the pair's sample nor the one this test lays out
        // reaches the tree a screen reader reads.
        rule.onAllNodesWithContentDescription(stringRes(R.string.weather_expand)).assertCountEquals(1)
    }

    // A weather card at the pair's card width, left to size its height.
    @Composable
    private fun LooseWeatherCard(
        snapshot: WeatherSnapshot,
        tag: String,
    ) = Box(Modifier.width(CardWidth).testTag(tag)) {
        WeatherCard(
            snapshot = snapshot,
            temperatureUnit = TemperatureUnit.CELSIUS,
            speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
            is24Hour = true,
            onExpand = {},
        )
    }

    private companion object {
        const val SAMPLE_TAG = "weather-height-sample"
        const val STALE_TAG = "stale-weather-card"
        const val FRESH_TAG = "fresh-weather-card"

        val ColumnWidth = 412.dp
        val CardGap = 12.dp
        val CardWidth = (ColumnWidth - CardGap) / 2

        // The fixture's fetch time lies in the past, so its card shows the stale caption; this one is fetched now, so
        // the card shows none, and a day of hours, more than the glance rows hold.
        fun freshWeather(): WeatherSnapshot = fakeWeatherSnapshot(fetchedAt = Instant.now())

        val Today: LocalDate = LocalDate.of(2026, 5, 1)

        val LightCalendar: CalendarSnapshot =
            fakeCalendarSnapshot(days = listOf(DayCell(Today, "Fri", listOf(EventItem(LocalTime.of(9, 0), "Standup")))))

        val BusyCalendar: CalendarSnapshot =
            fakeCalendarSnapshot(
                days =
                    listOf(
                        DayCell(Today, "Fri", List(BUSY_EVENTS) { EventItem(LocalTime.of(8 + it, 0), "Meeting $it") }),
                    ),
            )

        const val BUSY_EVENTS = 12
    }
}
