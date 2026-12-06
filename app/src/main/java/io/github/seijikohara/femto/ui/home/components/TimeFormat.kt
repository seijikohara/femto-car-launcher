package io.github.seijikohara.femto.ui.home.components

import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

// Shared 12/24-hour clock formatter WITH minutes ("HH:mm" / "h:mm a"), honouring
// the user's clock-format setting. Used by the calendar card/panel event times,
// the weather card's "as of" caption, the weather panel's sun times and the speed
// readout's "Since" and arrival times so the format lives in one place. (The
// forecast hour label uses an hour-ONLY format — see WeatherGlyph.forecastHourLabel.)
private val ClockTimeFormatter24: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val ClockTimeFormatter12 = MeridiemFormatter("h:mm a")

internal fun clockTimeFormatter(
    is24Hour: Boolean,
    locale: Locale,
): DateTimeFormatter = if (is24Hour) ClockTimeFormatter24 else ClockTimeFormatter12.forLocale(locale)

/**
 * One formatter per locale for a [pattern] that prints the locale's AM/PM word.
 * A formatter built once per process keeps the language the process started in,
 * so the word would stay stale after the user changes the language. Only the
 * word follows the locale: `ofPattern` keeps `DecimalStyle.STANDARD`, so the
 * digits stay ASCII for every locale. The map is concurrent because any code of
 * the package may call it, on any thread.
 */
internal class MeridiemFormatter(
    private val pattern: String,
) {
    private val byLocale = ConcurrentHashMap<Locale, DateTimeFormatter>()

    fun forLocale(locale: Locale): DateTimeFormatter =
        byLocale.computeIfAbsent(locale) { DateTimeFormatter.ofPattern(pattern, it) }
}
