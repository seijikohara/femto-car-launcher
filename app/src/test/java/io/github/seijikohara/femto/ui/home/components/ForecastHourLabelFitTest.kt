package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.testfixtures.fakeHomeUiState
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.testfixtures.textLayoutOrNull
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The weather card's 12-hour forecast labels read in full, at one size, in the
 * languages whose hour carries a meridiem word.
 *
 * The label follows the locale's hour pattern, so Japanese prints "午後10時" and
 * Korean "오후 10시": a figure wider than the single-digit hours. On a chip a
 * third of the narrow card wide, those two ellipsized even at the auto-size floor
 * while the hours beside them fit. The fixture's hourly list runs through every
 * hour of the day, 22:00 and 23:00 included.
 *
 * Same harness as [WeatherMetricFitTest]: the full dashboard, so the chip width
 * comes from the real grid at each geometry.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class ForecastHourLabelFitTest(
    private val case: Case,
) {
    // Outside the Compose rule: the qualifiers must be in place before it starts
    // the host activity, which keeps the configuration it starts with.
    @get:Rule(order = 0)
    val qualifiers =
        object : ExternalResource() {
            override fun before() = RuntimeEnvironment.setQualifiers("${case.locale}-${case.geometry}")
        }

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private lateinit var measurer: TextMeasurer

    @Test
    fun every_hour_label_reads_in_full() {
        render()

        hourLabels().forEach { (label, node) ->
            val layout = assertNotNull(node.textLayoutOrNull(), "\"$label\" exposed no text layout")
            assertFalse(layout.hasVisualOverflow, "\"$label\" is cut off inside ${node.size.width}px")
        }
    }

    @Test
    fun every_hour_label_takes_one_size() {
        render()

        // The layout input carries the style the label starts from, not the size
        // auto-size settles on. A label that fits its width at that style keeps
        // it, so one starting size that every label fits is one rendered size.
        val layouts =
            hourLabels().map { (label, node) ->
                label to assertNotNull(node.textLayoutOrNull(), "\"$label\" exposed no text layout")
            }
        assertEquals(1, layouts.map { (_, layout) -> layout.layoutInput.style.fontSize }.distinct().size)
        layouts.forEach { (label, layout) ->
            val width = measurer.measure(label, layout.layoutInput.style, maxLines = 1).size.width
            val slot = layout.layoutInput.constraints.maxWidth
            assertTrue(width <= slot, "\"$label\" needs ${width}px at its start size, in a ${slot}px slot")
        }
    }

    private fun render() {
        rule.setContent {
            FemtoTheme {
                // Inside the theme, which sets the density the card measures at.
                measurer = rememberTextMeasurer()
                TestDashboard(
                    uiState = fakeHomeUiState(weather = fakeWeatherSnapshot()),
                    is24Hour = false,
                    // Nothing behind the glass, as in WeatherMetricFitTest.
                    mapSurface = { _, _ -> },
                )
            }
        }
        rule.waitForIdle()
    }

    // Every hour of the fixture, as the card labels it in the case's locale.
    private fun hourLabels(): List<Pair<String, SemanticsNode>> {
        val locale = Locale.forLanguageTag(case.locale.replace("-r", "-"))
        return fakeWeatherSnapshot().hourly.map { hour ->
            val label = forecastHourLabel(hour.time, is24Hour = false, locale = locale)
            label to
                rule
                    .onNode(hasText(label) and hasAnyAncestor(hasTestTag(WEATHER_CARD_TAG)), useUnmergedTree = true)
                    .fetchSemanticsNode("no \"$label\" in the weather card")
        }
    }

    internal data class Case(
        val locale: String,
        val geometry: String,
    ) {
        override fun toString() = "$locale $geometry"
    }

    companion object {
        // Languages whose 12-hour hour carries a meridiem word, before or after
        // the figure. The geometries: the reference head unit, the narrowest one,
        // the 1280x720 head unit the cut labels were seen on, and both phone
        // orientations.
        private val locales = listOf("en-rUS", "ja-rJP", "ko-rKR", "zh-rCN", "zh-rTW", "ar-rEG")
        private val geometries =
            listOf(
                DashboardGeometries.HEAD_UNIT_853X512,
                DashboardGeometries.FLOOR_800X480,
                DashboardGeometries.MAINSTREAM_1280X720,
                DashboardGeometries.PHONE_LANDSCAPE_915X412,
                DashboardGeometries.PHONE_PORTRAIT_412X915,
            )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> = locales.flatMap { locale -> geometries.map { arrayOf<Any>(Case(locale, it)) } }
    }
}
