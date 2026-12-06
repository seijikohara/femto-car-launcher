package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.weather.HourlyForecast
import io.github.seijikohara.femto.data.weather.WeatherCode
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.FemtoWeights
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull

/**
 * The weather card's normal-tier texts follow the user's font weight setting
 * like the rest of the card: the stale "as of" caption, a metric value, a
 * forecast hour and a forecast temperature, rendered two weight steps up.
 * Every golden runs at step 0, where the normal tier is
 * [FontWeight.Normal], so only a raised step tells a pinned weight from the
 * setting's (the stressed-font harness of `MusicCardHeightTest`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class WeatherCardWeightTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `the normal tier texts follow a raised weight step`() {
        val raised = FemtoWeights.of(STRESS_WEIGHT_STEP).normal
        // Anti-vacuous guard: at the default weight every site reads Normal anyway.
        assertNotEquals(FontWeight.Normal, raised)
        composeTestRule.setContent {
            FemtoTheme(fontWeightStep = STRESS_WEIGHT_STEP) {
                WeatherCard(
                    // The fixture's fetch time lies in the past, so the card shows
                    // its stale "as of" caption. One forecast hour keeps the hour
                    // and its temperature unique on the card.
                    snapshot =
                        fakeWeatherSnapshot(
                            hourly = listOf(HourlyForecast(LocalTime.of(12, 0), 19.0, WeatherCode.CLEAR)),
                        ),
                    temperatureUnit = TemperatureUnit.CELSIUS,
                    speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                    is24Hour = true,
                    onExpand = {},
                    modifier = Modifier.size(CardWidth, CardHeight),
                )
            }
        }
        composeTestRule.waitForIdle()

        assertEquals(
            raised,
            fontWeightOf(composeTestRule.onNodeWithText("as of", substring = true, useUnmergedTree = true)),
            "as-of caption",
        )
        assertEquals(
            raised,
            fontWeightOf(composeTestRule.onNodeWithText("58%", useUnmergedTree = true)),
            "metric value",
        )
        assertEquals(
            raised,
            fontWeightOf(composeTestRule.onNodeWithText("12:00", useUnmergedTree = true)),
            "forecast hour",
        )
        assertEquals(
            raised,
            fontWeightOf(composeTestRule.onNodeWithText("19°", useUnmergedTree = true)),
            "forecast temperature",
        )
    }

    // The weight the text was laid out with, read from its layout input as
    // `WeatherMetricFitTest` reads its overflow.
    private fun fontWeightOf(node: SemanticsNodeInteraction): FontWeight? {
        val layouts = mutableListOf<TextLayoutResult>()
        node
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsActions.GetTextLayoutResult)
            ?.action
            ?.invoke(layouts)
        return assertNotNull(layouts.firstOrNull(), "the text exposed no layout").layoutInput.style.fontWeight
    }

    private companion object {
        // A top-row card on the head unit (see the WeatherCard preview).
        val CardWidth = 165.dp
        val CardHeight = 207.dp
        const val STRESS_WEIGHT_STEP = 2
    }
}
