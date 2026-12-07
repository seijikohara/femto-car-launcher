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

// The 12-hour form asks the locale for its pattern, because the meridiem word's
// place differs by language: "1:08 PM" in English, "午後1:08" in Japanese. The
// "hm" skeleton yields a pattern with the plain AM/PM field ("a") in every
// locale. The fixed pattern stands in only if the platform returns something
// java.time cannot parse.
private val ClockTimeFormatter12 =
    MeridiemFormatter { locale ->
        runCatching { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "hm"), locale) }
            .getOrElse {
                Log.w(TIME_FORMAT_TAG, "no 12-hour pattern for the locale: ${it.javaClass.simpleName}")
                DateTimeFormatter.ofPattern("h:mm a", locale)
            }
    }

internal fun clockTimeFormatter(
    is24Hour: Boolean,
    locale: Locale,
): DateTimeFormatter = if (is24Hour) ClockTimeFormatter24 else ClockTimeFormatter12.forLocale(locale)

/**
 * One formatter per locale for a 12-hour form that prints the locale's AM/PM
 * word. A formatter built once per process keeps the language the process
 * started in, so the word would stay stale after the user changes the language.
 * Only the word follows the locale: `ofPattern` keeps `DecimalStyle.STANDARD`,
 * so the digits stay ASCII for every locale. The map is concurrent because any
 * code of the package may call it, on any thread.
 */
internal class MeridiemFormatter(
    private val build: (Locale) -> DateTimeFormatter,
) {
    private val byLocale = ConcurrentHashMap<Locale, DateTimeFormatter>()

    fun forLocale(locale: Locale): DateTimeFormatter = byLocale.computeIfAbsent(locale, build)
}
