package io.github.seijikohara.femto.ui.locale

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalResources
import java.util.Locale

/**
 * Return this text in capitals by the rules of the language the app's resources resolve in, for a string resource or
 * an installed app's name drawn in capitals (an eyebrow, a panel or section header). The platform loads an app's name
 * for the same configuration as the app's own resources, so both are written in that language. A plain `uppercase()`
 * follows the root locale's rules, which draw a Turkish "i" as "I" instead of "İ". Text built in a locale of its own,
 * such as the calendar's labels, is uppercased with that locale instead (`CalendarSnapshot.locale`), so one label never
 * mixes two languages' rules after a language switch.
 */
@Composable
@ReadOnlyComposable
internal fun String.uppercaseInResourceLanguage(): String = uppercase(resourceLocale())

/** Return the locale the app's resources resolve in. */
@Composable
@ReadOnlyComposable
internal fun resourceLocale(): Locale = LocalResources.current.configuration.locales[0]
