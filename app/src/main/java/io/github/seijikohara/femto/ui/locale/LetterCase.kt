package io.github.seijikohara.femto.ui.locale

import android.app.LocaleConfig
import android.content.Context
import android.icu.util.ULocale
import android.os.LocaleList
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import java.util.Locale

/**
 * Return this text in capitals by the rules of the language the app's resources resolve in ([resourceLocale]), for a
 * string resource or an installed app's name drawn in capitals (an eyebrow, a panel or section header). The platform
 * loads an app's name for the same configuration as the app's own resources. A plain `uppercase()` follows the root
 * locale's rules, which turn a Turkish "i" into a dotless "I" instead of "İ"; the screen's own locale is no better when
 * the app does not ship it, because the strings then fall back to the source language, and Azerbaijani rules would
 * draw "PLAYİNG NEXT". Text built in a locale of its own, such as the calendar's labels, is uppercased with that locale
 * instead (`CalendarSnapshot.locale`), so one label never mixes two languages' rules after a language switch.
 */
@Composable
@ReadOnlyComposable
internal fun String.uppercaseInResourceLanguage(): String = uppercase(resourceLocale())

/**
 * Return the locale the app's string resources resolve in: the first locale of the configuration's list the app ships
 * a language for, or [SOURCE_LANGUAGE] when it ships none of them, because the strings then come from `res/values/`.
 */
@Composable
@ReadOnlyComposable
internal fun resourceLocale(): Locale =
    resolvedResourceLocale(LocalResources.current.configuration.locales, ShippedLanguages.of(LocalContext.current))

/**
 * Return the first of [requested] that one of [shipped] serves, or [SOURCE_LANGUAGE] when none does. A shipped
 * language serves a requested locale when the two share a language and a script, the way the platform picks a
 * resource folder: `values-pt` serves Portugal's `pt-PT`, and `values-b+zh+Hant` serves Taiwan's `zh-TW`, whose
 * script only its likely subtags name. With no list to match against ([shipped] null, a locale config the platform
 * could not read), the configuration's first locale stands, as before the check existed.
 */
internal fun resolvedResourceLocale(
    requested: LocaleList,
    shipped: List<Locale>?,
): Locale {
    if (shipped == null) return requested[0] ?: SOURCE_LANGUAGE
    val shippedKeys = shipped.map(::languageAndScript).toSet()
    return (0 until requested.size())
        .map { requested[it] }
        .firstOrNull { languageAndScript(it) in shippedKeys } ?: SOURCE_LANGUAGE
}

/**
 * The language of `res/values/`, the strings a locale the app does not ship falls back to. `res/resources.properties`
 * (`unqualifiedResLocale`) is the source of this fact; `ResourceLanguageTest` checks the two agree. `LocaleConfig`
 * reads it only from API 35 (`getDefaultLocale`).
 */
internal val SOURCE_LANGUAGE: Locale = Locale.forLanguageTag("en-US")

private fun languageAndScript(locale: Locale): Pair<String, String> =
    ULocale.addLikelySubtags(ULocale.forLocale(locale)).let { it.language to it.script }

/**
 * The languages the app ships, read from the locale config AGP generates from the `values-*` folders
 * (`generateLocaleConfig`), the one list of the app's languages. Parsing it reads an XML resource, so the list is kept
 * for the application it was read from: once per process on a device, and afresh for each test's application.
 */
private object ShippedLanguages {
    private var application: Context? = null
    private var languages: List<Locale>? = null

    @Synchronized
    fun of(context: Context): List<Locale>? {
        val current = context.applicationContext
        if (current !== application) {
            languages = readLanguages(current)
            application = current
        }
        return languages
    }

    private fun readLanguages(context: Context): List<Locale>? {
        val config = LocaleConfig(context)
        val locales = config.supportedLocales
        return if (config.status == LocaleConfig.STATUS_SUCCESS && locales != null) {
            (0 until locales.size()).map { locales[it] }
        } else {
            Log.w(
                TAG,
                "no readable locale config (status ${config.status}); capitals follow the configuration's locale",
            )
            null
        }
    }
}

private const val TAG = "LetterCase"
