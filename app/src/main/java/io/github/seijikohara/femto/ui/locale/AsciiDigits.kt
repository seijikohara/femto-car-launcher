package io.github.seijikohara.femto.ui.locale

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalResources
import java.text.DecimalFormatSymbols
import java.util.Locale

/*
 * The one home of the rule that every number the app draws is written in ASCII digits, in every language. A screen
 * that mixed the locale's own digits (Arabic-Indic in Arabic) with the ASCII digits of the clock, the speed and the
 * temperature, which are built from patterns or `Int.toString()`, would read as two number systems at once.
 *
 * Only the digits change: the words, the plural rules and the decimal and grouping separators stay the locale's. The
 * separators come from the locale's Latin-digit data, so a German reading keeps "0,49", and Arabic, whose Latin-digit
 * data on Android 13 writes a dot and a comma, never sets an Arabic-script separator (U+066B, U+066C) between ASCII
 * digits.
 */

/** Return this locale with the Latin numbering system (`-u-nu-latn`), which every formatter honours. */
internal fun Locale.withAsciiDigits(): Locale =
    Locale
        .Builder()
        // The language tag, not setLocale: a legacy locale's variant can be ill-formed for the builder, a tag never.
        .setLanguageTag(toLanguageTag())
        .setUnicodeLocaleKeyword("nu", "latn")
        .build()

/**
 * Return this text with every decimal digit in ASCII and the Arabic decimal and grouping separators (U+066B, U+066C) as
 * the dot and comma the Latin-digit data gives Arabic, for the text of a platform formatter whose number no locale
 * the app passes can reach, so [withAsciiDigits] cannot be given to it. On Android 13, `Formatter.formatShortFileSize`
 * takes the unit, the "value unit" pattern and the bidi wrap from the context's locale, but writes the number in
 * `formatBytes` with `String.format(roundFormat, result)`, which formats in the default format locale; and
 * `DateUtils.formatDateTime` reads the context only for the 12/24-hour setting and formats through
 * `DateIntervalFormat` in `ULocale.getDefault()`. Everything else, the words and the order, stays the platform's.
 */
internal fun String.toAsciiDigits(): String =
    map { char ->
        when {
            char == ARABIC_DECIMAL_SEPARATOR -> '.'
            char == ARABIC_GROUPING_SEPARATOR -> ','
            Character.isDigit(char) -> '0' + Character.digit(char, DECIMAL_RADIX)
            else -> char
        }
    }.joinToString(separator = "")

private const val ARABIC_DECIMAL_SEPARATOR = '\u066B'
private const val ARABIC_GROUPING_SEPARATOR = '\u066C'
private const val DECIMAL_RADIX = 10

/** Return [locale]'s number symbols with ASCII digits, for a `DecimalFormat`. */
internal fun asciiDigitSymbols(locale: Locale = Locale.getDefault()): DecimalFormatSymbols =
    DecimalFormatSymbols.getInstance(locale.withAsciiDigits()).apply { zeroDigit = '0' }

/** Return this pattern formatted like `String.format` in [locale], with ASCII digits. */
internal fun String.formatWithAsciiDigits(
    vararg args: Any?,
    locale: Locale = Locale.getDefault(),
): String = String.format(locale.withAsciiDigits(), this, *args)

/**
 * Return the string [id] formatted with [formatArgs] as [Resources.getString] formats it, in the resources' own locale,
 * with ASCII digits.
 */
internal fun Resources.getAsciiString(
    @StringRes id: Int,
    vararg formatArgs: Any,
): String = getString(id).formatWithAsciiDigits(*formatArgs, locale = configuration.locales[0])

/** Return the plural string [id] for [count] formatted with [formatArgs], as [getAsciiString] formats a string. */
internal fun Resources.getAsciiQuantityString(
    @PluralsRes id: Int,
    count: Int,
    vararg formatArgs: Any,
): String = getQuantityString(id, count).formatWithAsciiDigits(*formatArgs, locale = configuration.locales[0])

/** The [androidx.compose.ui.res.stringResource] that formats its arguments with ASCII digits ([getAsciiString]). */
@Composable
@ReadOnlyComposable
internal fun asciiStringResource(
    @StringRes id: Int,
    vararg formatArgs: Any,
): String = LocalResources.current.getAsciiString(id, *formatArgs)

/** The [androidx.compose.ui.res.pluralStringResource] that formats its arguments with ASCII digits. */
@Composable
@ReadOnlyComposable
internal fun asciiPluralStringResource(
    @PluralsRes id: Int,
    count: Int,
    vararg formatArgs: Any,
): String = LocalResources.current.getAsciiQuantityString(id, count, *formatArgs)
