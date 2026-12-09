package io.github.seijikohara.femto.data.calendar

import android.text.format.DateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Return the "month year" head label in the locale's preferred field order.
 * `getBestDateTimePattern` resolves the skeleton "yMMMM" to e.g. "MMMM y" for en
 * (March 2026) but a year-first pattern for ja / ko (2026年3月). A hand-joined
 * "Month Year" string would force English ordering on every locale.
 */
internal fun monthYearLabel(
    date: LocalDate,
    locale: Locale,
): String = date.format(formatterFor(locale, "yMMMM"))

/**
 * Return the shorter forms of the head label, longest first, for a slot too narrow
 * for [monthYearLabel]: the abbreviated month with the year, then the abbreviated
 * month alone. The calendar head shows the first one that fits.
 */
internal fun monthLabelFallbacks(
    date: LocalDate,
    locale: Locale,
): List<String> =
    listOf(
        date.format(formatterFor(locale, "MMMy")),
        monthAbbreviatedLabel(date, locale),
    )

// The standalone form ("LLL"), which is the one a month reads in when it stands
// alone; a few locales write it as digits only, which says nothing about which month
// it is, so those fall back to the format form ("MMM"), which carries the word.
private fun monthAbbreviatedLabel(
    date: LocalDate,
    locale: Locale,
): String =
    date.format(formatterFor(locale, "LLL")).takeIf { label -> label.any(Char::isLetter) }
        ?: date.format(formatterFor(locale, "MMM"))

private fun formatterFor(
    locale: Locale,
    skeleton: String,
): DateTimeFormatter = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
