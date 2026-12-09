package io.github.seijikohara.femto.ui.home.components

import android.location.Location
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.weather.DailyForecast
import io.github.seijikohara.femto.data.weather.WeatherCode
import io.github.seijikohara.femto.testfixtures.drawnInRightToLeftLayout
import io.github.seijikohara.femto.testfixtures.fakeTripState
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.testfixtures.shownText
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A reading keeps its sign before its digits and its degree sign after them in Arabic, a right-to-left language. In a
 * right-to-left paragraph a leading hyphen-minus takes the paragraph's direction and moves behind the digits ("5-"),
 * and a degree sign after a number set in Arabic text moves in front of it ("°23"). The negative readings are made up
 * here; the shared weather fixture stays as the goldens draw it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ar-rEG")
class ReadingBidiTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `the weather panel draws a frost's readings with the sign first`() {
        rightToLeft {
            WeatherPanel(
                snapshot = FROSTY,
                temperatureUnit = TemperatureUnit.CELSIUS,
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                is24Hour = true,
                onOpenExternal = {},
                onClose = {},
            )
        }

        // The hero, the day's low and the day's high.
        val readings = listOf("-5", "-12°", "2°")
        assertEquals(readings, readings.map(drawnTexts()::getValue))
    }

    // The Arabic line reads "high 2° · low -12°"; each reading keeps its degree sign after its digits.
    @Test
    fun `the high and low line keeps each reading together`() {
        rightToLeft {
            WeatherPanel(
                snapshot = FROSTY,
                temperatureUnit = TemperatureUnit.CELSIUS,
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                is24Hour = true,
                onOpenExternal = {},
                onClose = {},
            )
        }

        val line = drawnTexts().entries.single { (shown, _) -> "·" in shown && "12" in shown }.value
        assertTrue("2°" in line && "-12°" in line && "°2" !in line && "°12" !in line, "drawn $line")
    }

    @Test
    fun `the weather card draws a frost's hero with the sign first`() {
        rightToLeft {
            WeatherCard(
                snapshot = FROSTY,
                temperatureUnit = TemperatureUnit.CELSIUS,
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                is24Hour = true,
                onExpand = {},
                modifier = Modifier.width(360.dp),
            )
        }

        assertEquals("-5", drawnTexts().getValue("-5"))
    }

    @Test
    fun `an altitude below sea level keeps its sign first`() {
        rightToLeft {
            SpeedOverlay(
                location = Location("test").apply { altitude = -5.0 },
                address = null,
                tripState = fakeTripState(),
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                is24Hour = true,
                onReset = {},
            )
        }

        val altitude = drawnTexts().entries.single { (shown, _) -> shown.endsWith("5") && shown.any(Char::isLetter) }
        assertTrue("-5" in altitude.value && "5-" !in altitude.value, "drawn ${altitude.value}")
    }

    // Every text on screen, as shown (bidi controls dropped) to as drawn, both read left to right.
    private fun drawnTexts(): Map<String, String> {
        val nodes = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
        return nodes
            .fetchSemanticsNodes()
            .indices
            .map { index -> nodes[index] }
            .associate { node -> node.shownText().filterNot { it in BIDI_CONTROLS } to node.drawnInRightToLeftLayout() }
    }

    private fun rightToLeft(content: @Composable () -> Unit) {
        rule.setContent {
            FemtoTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { Column { content() } }
            }
        }
        rule.waitForIdle()
    }

    private companion object {
        val FROSTY =
            fakeWeatherSnapshot(
                tempC = -5.0,
                daily = listOf(DailyForecast(LocalDate.of(2026, 1, 5), 2.0, -12.0, WeatherCode.CLEAR)),
            )

        // The directional marks and isolates a text may carry, which draw as nothing.
        val BIDI_CONTROLS = setOf('‎', '‏', '؜') + ('⁦'..'⁩')
    }
}
