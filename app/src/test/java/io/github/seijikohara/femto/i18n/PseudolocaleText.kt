package io.github.seijikohara.femto.i18n

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.testfixtures.englishSourceStrings
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.altitudeLabel
import io.github.seijikohara.femto.ui.locale.distanceLabel
import io.github.seijikohara.femto.ui.locale.label
import io.github.seijikohara.femto.ui.locale.precipitationUnitLabel
import io.github.seijikohara.femto.ui.locale.shortDistanceLabel
import io.github.seijikohara.femto.ui.locale.windUnitLabel
import kotlinx.coroutines.flow.StateFlow
import java.lang.reflect.Modifier
import java.text.DateFormatSymbols
import java.time.DayOfWeek
import java.time.Month
import java.time.format.TextStyle
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Locale

/**
 * The resource qualifier of the accented pseudolocale debug builds carry (`isPseudoLocalesEnabled`): aapt2 writes every
 * translatable string into it accented and wrapped in square brackets, and leaves a `translatable="false"` string as
 * it is.
 */
internal const val PSEUDOLOCALE = "en-rXA"

/** Every text the semantics tree holds: text, field text, content descriptions and state descriptions. */
internal fun ComposeTestRule.drawnTexts(): List<String> =
    onAllNodes(SemanticsMatcher("any node") { true }, useUnmergedTree = true)
        .fetchSemanticsNodes()
        .flatMap { node ->
            node.config
                .getOrNull(SemanticsProperties.Text)
                .orEmpty()
                .map { it.text } +
                listOfNotNull(node.config.getOrNull(SemanticsProperties.EditableText)?.text) +
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                listOfNotNull(node.config.getOrNull(SemanticsProperties.StateDescription))
        }.distinct()

/**
 * The words in a drawn text that came neither from a translatable resource nor from anywhere the app does not write
 * its own copy, so must have been written in Kotlin.
 *
 * @param fixtureData The state the surface was drawn from. Every string in it is user data (an event title, a track, an
 *   app label, a place), not copy, and so is its initial, which the apps panel's A–Z rail indexes a label by.
 */
internal class UnlocalizedWords(
    fixtureData: Any?,
) {
    private val exclusions: List<Regex> =
        (untranslatedPhrases() + unitSymbols() + platformWords() + fixtureData.allStrings().withInitials())
            .filter { phrase -> phrase.any(Char::isLetter) }
            .distinct()
            .sortedByDescending(String::length)
            .map { Regex("(?<!\\p{L})${Regex.escape(it)}(?!\\p{L})", RegexOption.IGNORE_CASE) }

    /** The ASCII words left in [text] once its pseudolocalized runs and every excluded phrase are taken out. */
    fun of(text: String): List<String> =
        exclusions
            .fold(text.withoutPseudolocalizedRuns()) { rest, phrase -> phrase.replace(rest, " ") }
            .let { rest -> AsciiWord.findAll(rest).map { it.value }.toList() }
}

private val AsciiWord = Regex("[A-Za-z]+")

// A pseudolocalized string is one bracketed run, its format arguments inside it, so a resource formatted into another
// nests: take the innermost runs out until none is left.
private val PseudolocalizedRun = Regex("\\[[^\\[\\]]*]")

/** Whether this text holds a pseudolocalized string. */
internal fun String.hasPseudolocalizedRun(): Boolean = PseudolocalizedRun.containsMatchIn(this)

private fun String.withoutPseudolocalizedRuns(): String =
    generateSequence(this) { text -> PseudolocalizedRun.replace(text, " ").takeIf { it != text } }.last()

private val FormatSpecifier = Regex("%(\\d+\\$)?[-#+ 0,(<]*\\d*(\\.\\d+)?[a-zA-Z%]")

// The literal parts of every translatable="false" string, as the resources resolve it: the pseudolocale leaves them as
// they are, and a formatted one draws only its literal parts around the arguments.
private fun untranslatedPhrases(): List<String> {
    val context = ApplicationProvider.getApplicationContext<Context>()
    return englishSourceStrings()
        .filterNot { it.translatable }
        .map { source ->
            context.resources
                .getIdentifier(source.name, "string", context.packageName)
                .takeIf { source.key.startsWith("string/") && it != 0 }
                ?.let(context::getString)
                ?: source.text
        }.flatMap { it.split(FormatSpecifier) }
        .map(String::trim)
}

// The unit symbols the app writes the same in every language, read from the functions that draw them.
private fun unitSymbols(): List<String> =
    SpeedUnit.entries.flatMap { unit ->
        listOf(
            unit.label(),
            unit.distanceLabel(),
            unit.shortDistanceLabel(),
            unit.altitudeLabel(),
            windUnitLabel(unit),
            precipitationUnitLabel(unit),
        )
    } + TemperatureUnit.entries.map { it.label() }

private fun List<String>.withInitials(): List<String> = this + mapNotNull { it.firstOrNull()?.toString() }

// Month and weekday names and the day periods: the platform formats them in the device's language, not the resources.
private fun platformWords(): List<String> =
    listOf(TextStyle.FULL, TextStyle.SHORT).flatMap { style ->
        Month.entries.map { it.getDisplayName(style, Locale.ENGLISH) } +
            DayOfWeek.entries.map { it.getDisplayName(style, Locale.ENGLISH) }
    } + DateFormatSymbols(Locale.ENGLISH).amPmStrings

// Walk the fixture's object graph through the app's own classes, collections, maps and state flows. An enum is left
// out: its strings are the app's, not data.
private fun Any?.allStrings(seen: MutableSet<Any> = Collections.newSetFromMap(IdentityHashMap())): List<String> =
    when (this) {
        null, is Enum<*> -> {
            emptyList()
        }

        is CharSequence -> {
            listOf(toString())
        }

        is Map<*, *> -> {
            entries.flatMap { (key, value) -> key.allStrings(seen) + value.allStrings(seen) }
        }

        is Iterable<*> -> {
            flatMap { it.allStrings(seen) }
        }

        is Array<*> -> {
            flatMap { it.allStrings(seen) }
        }

        is StateFlow<*> -> {
            value.allStrings(seen)
        }

        else if javaClass.name.startsWith(APP_PACKAGE) && seen.add(this) -> {
            generateSequence<Class<*>>(javaClass) { it.superclass }
                .takeWhile { it.name.startsWith(APP_PACKAGE) }
                .flatMap { it.declaredFields.asSequence() }
                .filterNot { Modifier.isStatic(it.modifiers) }
                .flatMap { field -> field.apply { isAccessible = true }.get(this).allStrings(seen) }
                .toList()
        }

        else -> {
            emptyList()
        }
    }

private const val APP_PACKAGE = "io.github.seijikohara.femto."
