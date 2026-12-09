package io.github.seijikohara.femto.data.calendar

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.util.Locale
import kotlin.test.assertEquals

/** The calendar head's month label and the shorter forms it falls back to, in the locale's own patterns. */
@RunWith(RobolectricTestRunner::class)
class MonthLabelsTest {
    private val december = LocalDate.of(2026, 12, 9)

    @Test
    fun english_gives_the_full_month_and_year() = assertEquals("December 2026", monthYearLabel(december, Locale.US))

    @Test
    fun english_falls_back_to_the_abbreviated_month_and_year_then_the_month() =
        assertEquals(listOf("Dec 2026", "Dec"), monthLabelFallbacks(december, Locale.US))

    @Test
    fun german_abbreviates_through_its_own_patterns() =
        assertEquals(listOf("Dez. 2026", "Dez"), monthLabelFallbacks(december, Locale.GERMANY))

    @Test
    fun japanese_puts_the_year_first() =
        assertEquals(listOf("2026年12月", "12月"), monthLabelFallbacks(december, Locale.JAPAN))
}
