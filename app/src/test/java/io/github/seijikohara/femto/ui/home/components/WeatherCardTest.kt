package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.height
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.weather.WeatherCode
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.asReading
import io.github.seijikohara.femto.ui.locale.degreesLabel
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The weather card's hero temperature, its spoken labels, its forecast hours, its "as of" caption and the maximize tap
 * on the forecast. Each metric of the card is an icon over a reading; the icon's content description is the metric's
 * only spoken label, so a metric that loses it is silent to TalkBack.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class WeatherCardTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun every_metric_icon_carries_its_label_as_content_description() {
        rule.setContent {
            FemtoTheme {
                WeatherCard(
                    snapshot = fakeWeatherSnapshot(),
                    temperatureUnit = TemperatureUnit.CELSIUS,
                    speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                    is24Hour = true,
                    onExpand = {},
                )
            }
        }

        listOf(
            R.string.weather_metric_precip,
            R.string.weather_metric_wind,
            R.string.weather_metric_humidity,
        ).forEach { label ->
            rule.onNodeWithContentDescription(stringRes(label)).assertIsDisplayed()
        }
        rule.waitForIdle()
    }

    @Test
    fun renders_condition_glyph_with_description_for_partly_cloudy() {
        setCard(fakeWeatherSnapshot(code = WeatherCode.PARTLY_CLOUDY))
        // The condition is now conveyed by the hero glyph; its label survives as the
        // icon's content description for TalkBack.
        rule
            .onNodeWithContentDescription(stringRes(R.string.weather_cond_partly_cloudy), ignoreCase = true)
            .assertIsDisplayed()
    }

    @Test
    fun renders_rounded_temperature_for_celsius() {
        setCard(fakeWeatherSnapshot(tempC = 18.0))
        // The big temperature label is the rounded integer with no unit suffix.
        rule.onNodeWithText(18.asReading()).assertIsDisplayed()
    }

    @Test
    fun renders_forecast_hours_in_12_hour_notation_when_configured() {
        setCard(fakeWeatherSnapshot(), is24Hour = false)
        // The fixture's 12:00 entry switches to the meridiem notation when the
        // clock setting is 12-hour. The expected text is built with the same
        // pattern because the meridiem word is locale-dependent ("PM" / "午後").
        val expected = LocalTime.of(12, 0).format(DateTimeFormatter.ofPattern("h a"))
        rule.onNodeWithText(expected).assertIsDisplayed()
    }

    @Test
    fun shows_as_of_caption_when_data_is_stale() {
        // The fixture's default fetchedAt is weeks old, so the snapshot reads as
        // stale against the wall clock and the card surfaces the "as of" eyebrow.
        val fetchedAt = Instant.parse("2026-05-01T05:32:00Z")
        val expectedTime =
            fetchedAt
                .atZone(ZoneId.systemDefault())
                .toLocalTime()
                .format(DateTimeFormatter.ofPattern("HH:mm"))
        setCard(fakeWeatherSnapshot(fetchedAt = fetchedAt))
        rule.onNodeWithText(stringRes(R.string.weather_as_of, expectedTime)).assertIsDisplayed()
    }

    @Test
    fun hides_as_of_caption_when_data_is_fresh() {
        setCard(fakeWeatherSnapshot(fetchedAt = Instant.now()))
        rule.onNodeWithText(stringRes(R.string.weather_as_of, ""), substring = true).assertDoesNotExist()
    }

    @Test
    fun tapping_the_forecast_also_invokes_onExpand() {
        // The maximize tap sits on the whole populated card, not just the head,
        // so a tap on a forecast chip (which carries no click of its own) still
        // opens the full-screen panel.
        var expanded = false
        setCard(fakeWeatherSnapshot(), onExpand = { expanded = true })
        rule.onNodeWithText("12:00").performClickAndSettle(rule)
        assertTrue(expanded)
    }

    @Test
    fun the_forecast_keeps_its_last_glance_row_on_a_card_cut_down_to_that_rows_temperatures() {
        // A row's lowest marks are its temperatures, ASCII digits that sit on their
        // baseline; the leading below it is blank. Left to size itself, the card shows
        // its glance rows down to their line boxes; cut down to the last row's
        // temperatures, it keeps that row, which counting the leading as part of the
        // row once dropped on cards that had room for its marks.
        rule.setContent {
            FemtoTheme {
                Box(Modifier.heightIn(max = cap).testTag(CAPPED_TAG)) {
                    WeatherCard(
                        snapshot = fakeWeatherSnapshot(),
                        temperatureUnit = TemperatureUnit.CELSIUS,
                        speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                        is24Hour = true,
                        onExpand = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        val looseBottom = regionBottom()
        val looseBaselines = temperatureBaselinesAbove(looseBottom)
        assertTrue(looseBottom > looseBaselines.max())

        val blank = with(rule.density) { (looseBottom - looseBaselines.max()).toDp() }
        cap = rule.onNodeWithTag(CAPPED_TAG).getUnclippedBoundsInRoot().height - blank
        rule.waitForIdle()
        val cutBottom = regionBottom()
        assertEquals(
            listOf(looseBaselines.max(), looseBaselines.size),
            listOf(cutBottom, temperatureBaselinesAbove(cutBottom).size),
        )
    }

    // The card under a height cap, none until a test sets one.
    private var cap by mutableStateOf(Dp.Unspecified)

    private fun regionBottom(): Float =
        rule.onNode(ScrollRegion, useUnmergedTree = true).fetchSemanticsNode().let { region ->
            region.positionInRoot.y + region.size.height
        }

    // The baselines of the forecast temperatures in rows that start above [bottom]: the rows the viewport shows.
    private fun temperatureBaselinesAbove(bottom: Float): List<Float> =
        rule
            .onAllNodes(Temperature, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .filter { it.positionInRoot.y < bottom }
            .map { it.positionInRoot.y + it.getAlignmentLinePosition(LastBaseline) }

    @Test
    fun the_forecast_exposes_one_scroll_range_and_one_working_scroll_action_and_a_tap_still_expands_the_card() {
        // The forecast scrolls itself (WholeRowScrollColumn): its own semantics must be
        // the only scroll range and scroll-by action, as verticalScroll's are, and the
        // scrolling must not take the tap the card expands on.
        var expanded = false
        setCard(fakeWeatherSnapshot(), onExpand = { expanded = true })
        rule.waitForIdle()
        rule.onAllNodes(ScrollRegion, useUnmergedTree = true).assertCountEquals(1)
        rule
            .onAllNodes(
                SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy),
                useUnmergedTree = true,
            ).assertCountEquals(1)
        val region = rule.onNode(ScrollRegion, useUnmergedTree = true)
        region.performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy -> assertTrue(scrollBy(0f, 20f)) }
        rule.waitForIdle()
        assertEquals(20f, region.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value())
        rule.onNodeWithText("18:00").performClickAndSettle(rule)
        assertTrue(expanded)
    }

    private fun setCard(
        snapshot: WeatherSnapshot,
        is24Hour: Boolean = true,
        onExpand: () -> Unit = {},
    ) = rule.setContent {
        FemtoTheme {
            WeatherCard(
                snapshot = snapshot,
                temperatureUnit = TemperatureUnit.CELSIUS,
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                is24Hour = is24Hour,
                onExpand = onExpand,
            )
        }
    }

    private companion object {
        val ScrollRegion = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        const val CAPPED_TAG = "capped-card"

        // The forecast chips' temperatures: the fixture's hours in the card's unit.
        val Temperature =
            fakeWeatherSnapshot().hourly.map { TemperatureUnit.CELSIUS.degreesLabel(it.tempC) }.toSet().let { labels ->
                SemanticsMatcher("is a forecast temperature") { node ->
                    node.config
                        .getOrNull(SemanticsProperties.Text)
                        .orEmpty()
                        .any { it.text in labels }
                }
            }
    }
}
