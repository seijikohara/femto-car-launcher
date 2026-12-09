package io.github.seijikohara.femto.ui.locale

import android.content.Context
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.calendar.monthLabelFallbacks
import io.github.seijikohara.femto.data.calendar.monthYearLabel
import io.github.seijikohara.femto.ui.common.dateTimeText
import io.github.seijikohara.femto.ui.common.fileSizeText
import io.github.seijikohara.femto.ui.common.mediumDateText
import io.github.seijikohara.femto.ui.home.components.formatMillis
import io.github.seijikohara.femto.ui.home.components.travelTimeText
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Every number the app draws is written in ASCII digits, also in a language whose own digits are not (Egyptian Arabic
 * writes Arabic-Indic digits and the separator U+066B by default). Each case runs a formatter the screen uses.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ar-rEG")
class AsciiDigitsTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    // The cases below format in the default locale, which the qualifier sets; a default left in English would let them
    // pass without testing anything.
    @Before
    fun theLocaleWritesNativeDigits() = assertEquals("ar", Locale.getDefault().language)

    @Test
    fun `a decimal reading takes ASCII digits and a dot`() {
        assertEquals(
            listOf("0.1", "0.1"),
            listOf(formatTripDistance(0.1), precipitationValueLabel(0.1, SpeedUnit.KILOMETERS_PER_HOUR)),
        )
    }

    @Test
    fun `a playback time takes ASCII digits`() {
        assertEquals("1:05", formatMillis(65_000L))
    }

    @Test
    fun `a travel time takes ASCII digits`() {
        assertAscii(travelTimeText(3_900))
    }

    @Test
    fun `a string resource formats its numbers with ASCII digits`() {
        var texts = emptyList<String>()
        rule.setContent {
            texts =
                listOf(
                    asciiStringResource(R.string.battery_percent, 100),
                    asciiStringResource(R.string.settings_glass_opacity_value, 55),
                    asciiStringResource(R.string.weather_nowcast_probability, "", 0),
                    asciiPluralStringResource(R.plurals.trip_viz_point_count, 12, 12),
                )
        }
        rule.waitForIdle()

        // The translation's own words and percent sign stay; only the digits differ from what the platform formats.
        assertEquals(
            listOf("100", "55", "0", "12"),
            texts.map { text -> text.filter(Char::isDigit) },
            "texts $texts",
        )
    }

    @Test
    fun `a file size takes ASCII digits and the dot for its decimal separator`() {
        // The platform writes the Arabic decimal separator (U+066B) between Arabic-Indic digits.
        val number = fileSizeText(context, 4_500_000L).filter { it.isDigit() || it == '.' || it == '\u066B' }

        assertEquals("4.5", number)
    }

    @Test
    fun `an altitude in feet takes ASCII digits`() {
        var text = ""
        rule.setContent {
            text =
                asciiStringResource(
                    R.string.speed_altitude,
                    SpeedUnit.MILES_PER_HOUR.altitudeValue(1_000.0).asReading(),
                )
        }
        rule.waitForIdle()

        assertEquals("3281", text.filter(Char::isDigit))
    }

    @Test
    fun `the calendar's month labels take ASCII digits`() {
        val date = LocalDate.of(2026, 12, 1)
        val locale = Locale.getDefault()
        val labels = listOf(monthYearLabel(date, locale)) + monthLabelFallbacks(date, locale)

        // The abbreviated month alone carries no year, so only the first two hold digits.
        assertEquals(listOf("2026", "2026", ""), labels.map { label -> label.filter(Char::isDigit) }, "labels $labels")
    }

    @Test
    fun `a date takes ASCII digits`() {
        listOf(mediumDateText(context, DATE_EPOCH_MS), dateTimeText(context, DATE_EPOCH_MS)).forEach(::assertAscii)
    }

    private fun assertAscii(text: String) =
        assertTrue(text.any(Char::isDigit) && text.filter(Char::isDigit).all { it in '0'..'9' }, "text $text")

    private companion object {
        // 2025-12-06T05:46:40Z.
        const val DATE_EPOCH_MS = 1_765_000_000_000L
    }
}
