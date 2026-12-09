package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.seijikohara.femto.data.calendar.monthLabelFallbacks
import io.github.seijikohara.femto.data.calendar.monthYearLabel
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.ShippedLanguage
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.testfixtures.fakeCalendarSnapshot
import io.github.seijikohara.femto.testfixtures.fakeHomeUiState
import io.github.seijikohara.femto.testfixtures.shippedLanguages
import io.github.seijikohara.femto.testfixtures.textLayoutOrNull
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The calendar card's head reads the month and year in full, or in a shorter form that is not cut, in every language the
 * app ships and at the head-unit geometries.
 *
 * The month label sits beside the hero day number, and a two-digit day leaves it about 60 dp on the narrow head units:
 * a long label ("DECEMBER 2026") was ellipsized to "DECEMBER 2…" while the weekday above it already shrank to fit, and
 * shrinking alone cannot fit it. The label now gives way to the abbreviated month and year, then to the abbreviated
 * month, and a screen reader is given the full label as written, in normal case, whichever form is drawn. The month
 * under test is the widest of 2026 in the case's language, on the 28th; the full-form case takes the narrowest on the
 * 1st. Same harness as [ForecastHourLabelFitTest]: the full dashboard, so the column width comes from
 * the real grid.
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
            override fun before() = RuntimeEnvironment.setQualifiers("${case.language.qualifier}-${case.geometry}")
        }

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private val locale get() = case.language.locale

    // A two-digit day, which leaves the narrowest column beside the day number.
    private val today: LocalDate = widestMonth().atDay(28)

    @Test
    fun the_month_and_year_read_in_full_or_in_a_form_that_is_not_cut() {
        render()

        val node = monthNode()
        val layout = assertNotNull(node.textLayoutOrNull(), "the month label exposed no text layout")
        assertFalse(layout.hasVisualOverflow, "\"${layout.layoutInput.text}\" is cut off inside ${node.size.width}px")
    }

    @Test
    fun a_screen_reader_is_given_the_full_label_whichever_form_shows() {
        render()

        val node = monthNode()
        val shown = assertNotNull(node.textLayoutOrNull()).layoutInput.text.text
        assertEquals(listOf(monthYearLabel(today, locale)), readTexts(node), "\"$shown\" is drawn")
    }

    // The full form is drawn in uppercase, which a screen reader may spell out letter by letter, so it speaks the
    // label as written too. Where even the narrowest full label does not fit (Thai and Vietnamese, and Spanish on the
    // narrowest unit) a shorter form is drawn, which the test above covers, so the case is skipped there.
    @Test
    fun a_screen_reader_is_given_the_label_in_normal_case_when_the_full_form_is_drawn() {
        val day = narrowestMonth().atDay(1)
        render(day)

        val node = monthNode()
        val full = monthYearLabel(day, locale)
        val shown = assertNotNull(node.textLayoutOrNull()).layoutInput.text.text
        assumeTrue("\"$shown\" is drawn, not the full form", shown == full.uppercase())
        assertEquals(listOf(full), readTexts(node))
    }

    @Test
    fun the_card_reads_the_day_the_weekday_and_the_month_label_together() {
        render()

        // The card's tap target merges its descendants: the head and the agenda read as one item.
        val card =
            rule
                .onNode(hasClickAction() and hasAnyAncestor(hasTestTag(CALENDAR_CARD_TAG)))
                .fetchSemanticsNode("no tap target in the calendar card")
        val merged = readTexts(card)
        assertTrue(merged.contains(today.dayOfMonth.toString()), "the merged card lost its day: $merged")
        assertTrue(
            merged.contains(
                monthYearLabel(today, locale),
            ) || merged.contains(monthYearLabel(today, locale).uppercase()),
            "the merged card lost its month and year: $merged",
        )
    }

    private fun render(date: LocalDate = today) {
        rule.setContent {
            FemtoTheme {
                TestDashboard(
                    uiState =
                        fakeHomeUiState().copy(
                            calendar =
                                fakeCalendarSnapshot(
                                    today = date,
                                    locale = locale,
                                    monthLabel = monthYearLabel(date, locale),
                                    monthLabelFallbacks = monthLabelFallbacks(date, locale),
                                ),
                        ),
                    mapSurface = { _, _ -> },
                )
            }
        }
        rule.waitForIdle()
    }

    private fun monthNode(): SemanticsNode =
        rule
            .onNode(hasTestTag(CALENDAR_MONTH_TAG) and hasAnyAncestor(hasTestTag(CALENDAR_CARD_TAG)), true)
            .fetchSemanticsNode("no month label in the calendar card")

    private fun readTexts(node: SemanticsNode): List<String> =
        node.config
            .getOrNull(SemanticsProperties.Text)
            .orEmpty()
            .map { it.text }

    // The month of 2026 whose full label is the widest in the locale.
    private fun widestMonth(): YearMonth =
        monthsOf2026().maxBy { monthYearLabel(it.atDay(1), locale).uppercase().length }

    // The month of 2026 whose full label is the narrowest in the locale.
    private fun narrowestMonth(): YearMonth =
        monthsOf2026().minBy { monthYearLabel(it.atDay(1), locale).uppercase().length }

    private fun monthsOf2026(): List<YearMonth> = (1..MONTHS_PER_YEAR).map { YearMonth.of(2026, it) }

    internal data class Case(
        val language: ShippedLanguage,
        val geometry: String,
    ) {
        override fun toString() = "$language $geometry"
    }

    companion object {
        private const val MONTHS_PER_YEAR = 12

        // The 1280x720 head unit the cut label was seen on, the reference unit and the narrowest one.
        private val geometries =
            listOf(
                DashboardGeometries.MAINSTREAM_1280X720,
                DashboardGeometries.HEAD_UNIT_853X512,
                DashboardGeometries.FLOOR_800X480,
            )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> =
            shippedLanguages().flatMap { language -> geometries.map { arrayOf<Any>(Case(language, it)) } }
    }
}
