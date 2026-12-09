package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.ShippedLanguage
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.testfixtures.shippedLanguages
import io.github.seijikohara.femto.testfixtures.textLayoutOrNull
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.time.DayOfWeek
import java.time.format.TextStyle
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The weather panel's daily list shows each weekday whole, in every language the app ships. Arabic has no short
 * weekday form, so its full names ("الأربعاء") ran past the column sized for three letters; the column now takes the
 * widest weekday the language writes, and every row the same width so the columns stay aligned.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class WeatherWeekdayFitTest(
    private val language: ShippedLanguage,
) {
    // Outside the Compose rule: the qualifiers must be in place before it starts the host activity.
    @get:Rule(order = 0)
    val qualifiers =
        object : ExternalResource() {
            override fun before() =
                RuntimeEnvironment.setQualifiers("${language.qualifier}-${DashboardGeometries.HEAD_UNIT_853X512}")
        }

    @get:Rule(order = 1)
    val rule = createComposeRule()

    @Test
    fun every_weekday_in_the_daily_list_shows_whole_in_one_column_width() {
        rule.setContent {
            FemtoTheme {
                WeatherPanel(
                    snapshot = fakeWeatherSnapshot(),
                    temperatureUnit = TemperatureUnit.CELSIUS,
                    speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                    is24Hour = true,
                    onOpenExternal = {},
                    onClose = {},
                )
            }
        }
        rule.waitForIdle()

        // The fixture's week holds all seven days.
        val nodes =
            DayOfWeek.entries.map { day ->
                val label = day.getDisplayName(TextStyle.SHORT, language.locale)
                rule.onAllNodes(hasText(label), useUnmergedTree = true).fetchSemanticsNodes().first()
            }
        nodes.forEach { node ->
            val layout = assertNotNull(node.textLayoutOrNull(), "a weekday exposed no text layout")
            val label = layout.layoutInput.text
            assertTrue(!layout.hasVisualOverflow, "\"$label\" overflows its ${node.size.width}px column")
        }
        assertEquals(1, nodes.map { it.size.width }.distinct().size, "the weekday column widths differ")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages(): List<Array<Any>> = shippedLanguages().map { arrayOf<Any>(it) }
    }
}
