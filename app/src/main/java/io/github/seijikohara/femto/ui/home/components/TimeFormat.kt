package io.github.seijikohara.femto.ui.home.components

import android.text.format.DateFormat
import android.util.Log
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private const val TIME_FORMAT_TAG = "TimeFormat"

// Shared 12/24-hour clock formatter WITH minutes ("HH:mm" / the locale's own
// 12-hour pattern), honouring the user's clock-format setting. Used by the
// calendar card/panel event times, the weather card's "as of" caption, the
// weather panel's sun times and the speed readout's "Since" and arrival times so
// the format lives in one place. (The forecast hour label uses an hour-ONLY
// format — see WeatherGlyph.forecastHourLabel.)
private val ClockTimeFormatter24: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private val ClockTimeFormatter12 = MeridiemFormatter(skeleton = "hm", fallbackPattern = "h:mm a")

internal fun clockTimeFormatter(
    is24Hour: Boolean,
    locale: Locale,
): DateTimeFormatter = if (is24Hour) ClockTimeFormatter24 else ClockTimeFormatter12.forLocale(locale)

private val ClockSecondsFormatter12 = MeridiemFormatter(skeleton = "hms", fallbackPattern = "h:mm:ss a")

/**
 * A 12-hour time in the locale's own pattern, cut into the meridiem word and the digits so the hero clock can draw the
 * word smaller than the digits. The word lands in [leading] or [trailing], as the locale's pattern places it ("午後" /
 * "1:17" / "" in Japanese, "" / "1:17" / "PM" in English); the other side is empty.
 */
internal data class MeridiemTime(
    val leading: String,
    val digits: String,
    val trailing: String,
)

/**
 * Return [time] in the locale's 12-hour pattern ([MeridiemFormatter], skeleton "hms" with [showSeconds], else "hm"),
 * cut at its first and last digit. The cut needs no knowledge of the pattern: the digits stay ASCII in every locale,
 * and the meridiem word holds none, so what lies before the first digit or after the last one is the word and the
 * space the locale puts beside it.
 */
internal fun meridiemTime(
    time: LocalTime,
    showSeconds: Boolean,
    locale: Locale,
): MeridiemTime =
    time.format((if (showSeconds) ClockSecondsFormatter12 else ClockTimeFormatter12).forLocale(locale)).let { text ->
        val first = text.indexOfFirst(Char::isAsciiDigit)
        val last = text.indexOfLast(Char::isAsciiDigit)
        if (first < 0) {
            MeridiemTime(leading = "", digits = text, trailing = "")
        } else {
            MeridiemTime(
                leading = text.substring(0, first).trim(),
                digits = text.substring(first, last + 1),
                trailing = text.substring(last + 1).trim(),
            )
        }
    }

internal fun Char.isAsciiDigit(): Boolean = this in '0'..'9'

/**
 * One formatter per locale for a 12-hour [skeleton] ("hm", "hms", "h"), in the
 * locale's own pattern for it, because the meridiem word's place differs by
 * language: "1:08 PM" in English, "午後1:08" in Japanese. A 12-hour skeleton
 * yields a pattern with the plain AM/PM field ("a") in every locale;
 * [fallbackPattern] stands in only if the platform returns something java.time
 * cannot parse.
 *
 * A formatter built once per process keeps the language the process started
 * in, so the word would stay stale after the user changes the language. Only
 * the words follow the locale: `ofPattern` keeps `DecimalStyle.STANDARD`, so
 * the digits stay ASCII for every locale. The map is concurrent because any
 * code of the package may call it, on any thread.
 */
internal class MeridiemFormatter(
    private val skeleton: String,
    private val fallbackPattern: String,
) {
    private val byLocale = ConcurrentHashMap<Locale, DateTimeFormatter>()

    fun forLocale(locale: Locale): DateTimeFormatter = byLocale.computeIfAbsent(locale, ::build)

    private fun build(locale: Locale): DateTimeFormatter =
        runCatching { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale) }
            .getOrElse {
                Log.w(TIME_FORMAT_TAG, "no 12-hour pattern for the locale: ${it.javaClass.simpleName}")
                DateTimeFormatter.ofPattern(fallbackPattern, locale)
            }
}
