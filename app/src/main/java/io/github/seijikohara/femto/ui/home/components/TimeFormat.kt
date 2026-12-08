package io.github.seijikohara.femto.ui.home.components

import android.text.format.DateFormat
import android.util.Log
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

/**
 * One formatter per locale for a 12-hour [skeleton] ("hm", "h"), in the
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
