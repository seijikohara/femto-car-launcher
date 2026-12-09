package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.seijikohara.femto.data.calendar.monthYearLabel
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.testfixtures.fakeCalendarSnapshot
import io.github.seijikohara.femto.testfixtures.fakeHomeUiState
import io.github.seijikohara.femto.testfixtures.textLayoutOrNull
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.time.YearMonth
import java.util.Locale
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

/**
 * The calendar card's head reads the month and year in full, in every language the app ships and at the head-unit
 * geometries.
 *
 * The month label sits beside the hero day number, and a two-digit day leaves it about 60 dp on the narrow head
 * units: a long label ("DECEMBER 2026") was ellipsized to "DECEMBER 2…" while the weekday above it already shrank to
 * fit, and shrinking alone cannot fit it. The label now gives way to the abbreviated month and year, then to the
 * abbreviated month. The month under test is the widest of 2026 in the case's language, on the 28th. Same harness as
 * [ForecastHourLabelFitTest]: the full dashboard, so the column width comes from the real grid.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class CalendarHeadMonthFitTest(
    private val case: Case,
) {
    // Outside the Compose rule: the qualifiers must be in place before it starts the host activity.
    @get:Rule(order = 0)
    val qualifiers =
        object : ExternalResource() {
            override fun before() = RuntimeEnvironment.setQualifiers("${case.locale}-${case.geometry}")
        }

    @get:Rule(order = 1)
    val rule = createComposeRule()

    @Test
    fun the_month_and_year_read_in_full() {
        val locale = Locale.forLanguageTag(case.locale.replace("-r", "-"))
        // A two-digit day, which leaves the narrowest column beside the day number.
        val today = widestMonth(locale).atDay(28)
        rule.setContent {
            FemtoTheme {
                TestDashboard(
                    uiState =
                        fakeHomeUiState().copy(
                            calendar = fakeCalendarSnapshot(today = today, monthLabel = monthYearLabel(today, locale)),
                        ),
                    mapSurface = { _, _ -> },
                )
            }
        }
        rule.waitForIdle()

        val node =
            rule
                .onNode(hasTestTag(CALENDAR_MONTH_TAG) and hasAnyAncestor(hasTestTag(CALENDAR_CARD_TAG)), true)
                .fetchSemanticsNode("no month label in the calendar card")
        val shown = node.config[SemanticsProperties.Text].joinToString("") { it.text }
        val layout = assertNotNull(node.textLayoutOrNull(), "\"$shown\" exposed no text layout")
        assertFalse(layout.hasVisualOverflow, "\"$shown\" is cut off inside ${node.size.width}px")
    }

    // The month of 2026 whose full label is the widest in the locale.
    private fun widestMonth(locale: Locale): YearMonth =
        (1..MONTHS_PER_YEAR)
            .map { YearMonth.of(2026, it) }
            .maxBy { monthYearLabel(it.atDay(1), locale).uppercase().length }

    internal data class Case(
        val locale: String,
        val geometry: String,
    ) {
        override fun toString() = "$locale $geometry"
    }

    companion object {
        private const val MONTHS_PER_YEAR = 12

        // Every language the app ships, which `values-*` folders list; the CJK, Arabic and Thai labels are short but
        // follow their own field order and digits.
        private val locales =
            listOf(
                "en-rUS",
                "ar-rEG",
                "de-rDE",
                "es-rES",
                "fr-rFR",
                "in-rID",
                "it-rIT",
                "ja-rJP",
                "ko-rKR",
                "pt-rBR",
                "ru-rRU",
                "th-rTH",
                "tr-rTR",
                "vi-rVN",
                "zh-rCN",
                "zh-rTW",
            )

        // The 1280x720 head unit the cut label was seen on, the reference unit and the narrowest one.
        private val geometries =
            listOf(
                DashboardGeometries.MAINSTREAM_1280X720,
                DashboardGeometries.HEAD_UNIT_853X512,
                DashboardGeometries.FLOOR_800X480,
            )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> = locales.flatMap { locale -> geometries.map { arrayOf<Any>(Case(locale, it)) } }
    }
}
