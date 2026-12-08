package io.github.seijikohara.femto.ui.home.components

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalTime
import java.util.Locale
import kotlin.test.assertEquals

/**
 * The 12-hour formatters print the AM/PM word of the locale they are asked for,
 * within one process: a formatter built once per process kept the language the
 * process started in after the user changed it. The digits stay ASCII whatever
 * the locale. Robolectric supplies the platform's per-locale 12-hour patterns.
 */
@RunWith(RobolectricTestRunner::class)
class MeridiemFormatterTest {
    @Test
    fun `the meridiem word follows the locale while the digits stay ascii`() {
        val time = LocalTime.of(13, 8)

        assertEquals(
            listOf("1:08 PM", "午後1:08", "1:08 م", "1 PM", "午後1時", "1 م"),
            listOf(
                time.format(clockTimeFormatter(is24Hour = false, locale = Locale.US)),
                time.format(clockTimeFormatter(is24Hour = false, locale = Locale.JAPAN)),
                time.format(clockTimeFormatter(is24Hour = false, locale = ARABIC_EGYPT)),
                forecastHourLabel(time, is24Hour = false, locale = Locale.US),
                forecastHourLabel(time, is24Hour = false, locale = Locale.JAPAN),
                forecastHourLabel(time, is24Hour = false, locale = ARABIC_EGYPT),
            ),
        )
    }

    @Test
    fun `the clock time puts the meridiem word where english places it`() {
        assertEquals(
            "5:30 AM",
            LocalTime.of(5, 30).format(clockTimeFormatter(is24Hour = false, locale = Locale.ENGLISH)),
        )
    }

    @Test
    fun `the clock time puts the meridiem word where japanese places it`() {
        assertEquals(
            "午前5:30",
            LocalTime.of(5, 30).format(clockTimeFormatter(is24Hour = false, locale = Locale.JAPANESE)),
        )
    }

    @Test
    fun `the forecast hour puts the meridiem word where english places it`() {
        assertEquals("5 AM", forecastHourLabel(LocalTime.of(5, 0), is24Hour = false, locale = Locale.ENGLISH))
    }

    @Test
    fun `the forecast hour puts the meridiem word where japanese places it`() {
        assertEquals("午前5時", forecastHourLabel(LocalTime.of(5, 0), is24Hour = false, locale = Locale.JAPANESE))
    }

    private companion object {
        // A locale whose own digits are not ASCII: the formatters keep ASCII.
        val ARABIC_EGYPT: Locale = Locale.forLanguageTag("ar-EG")
    }
}
