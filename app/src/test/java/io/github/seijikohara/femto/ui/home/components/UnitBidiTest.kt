package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import io.github.seijikohara.femto.testfixtures.drawnInRightToLeftLayout
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.testfixtures.shownText
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A unit symbol keeps its own order in a right-to-left layout: "°C" reads "°C", never "C°" with the degree sign moved
 * to the far side of the letter, and a reading drawn on its own keeps its degree sign after the number.
 */
@RunWith(RobolectricTestRunner::class)
class UnitBidiTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `a unit drawn alone keeps its order in a right-to-left layout`() {
        rightToLeft { UNITS.forEach { unit -> UnitSuffix(unit, modifier = Modifier.testTag(unit)) } }

        assertEquals(UNITS, UNITS.map { unit -> rule.onNodeWithTag(unit).drawnInRightToLeftLayout() })
    }

    // The value leads in the reading order, so it sits on the right; the unit beside it still reads "°C".
    @Test
    fun `a unit after its value keeps its order in a right-to-left layout`() {
        rightToLeft { Text(valueWithUnit("23", "°C"), modifier = Modifier.testTag(READING)) }

        assertEquals("°C 23", rule.onNodeWithTag(READING).drawnInRightToLeftLayout())
    }

    @Test
    fun `the weather panel's temperatures keep their order in a right-to-left layout`() {
        rightToLeft {
            WeatherPanel(
                snapshot = fakeWeatherSnapshot(),
                temperatureUnit = TemperatureUnit.CELSIUS,
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                is24Hour = true,
                onOpenExternal = {},
                onClose = {},
            )
        }

        // The scale beside the hero number and the daily lows and highs, each a Text of its own.
        val nodes = rule.onAllNodes(hasText("°", substring = true), useUnmergedTree = true)
        val drawn =
            nodes
                .fetchSemanticsNodes()
                .indices
                .map { index -> nodes[index] }
                // The readings sit in isolates, which draw as nothing.
                .filter { node -> STANDALONE_TEMPERATURE.matches(node.shownText().filterNot { it in ISOLATES }) }
                .map { node -> node.drawnInRightToLeftLayout() }
        assertTrue(drawn.isNotEmpty(), "no temperature drawn on its own")
        assertTrue(drawn.all { it == "°C" || READING_ORDER.matches(it) }, "drawn $drawn")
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
        val UNITS = listOf("°C", "°F", "km/h", "m/s", "mm", "%")

        // A temperature that is a Text of its own: the scale ("°C") or a reading ("18°").
        val STANDALONE_TEMPERATURE = Regex("°C|-?\\d+°")

        // The isolate controls (LRI, RLI, FSI, PDI).
        val ISOLATES = '\u2066'..'\u2069'

        // A reading drawn with its degree sign after the number.
        val READING_ORDER = Regex("-?\\d+°")
        const val READING = "reading"
    }
}
