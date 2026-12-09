package io.github.seijikohara.femto.testfixtures

import java.io.File
import java.util.Locale

/**
 * A language the app ships.
 *
 * @property qualifier The resource qualifier of the language's `values-*` folder without the `values-` prefix (`de`,
 *   `b+zh+Hans`), or `en` for the English source text in `values/`. It is valid for `RuntimeEnvironment.setQualifiers`.
 * @property locale The locale the qualifier names, for code that formats or changes case in that language.
 */
internal data class ShippedLanguage(
    val qualifier: String,
    val locale: Locale,
) {
    override fun toString() = qualifier
}

/**
 * List the languages the app ships, read from `src/main/res` at test time: the `values-*` folders that hold a
 * `strings.xml`, plus English, which is `values/`. The folders are the one list of languages (see the Translations rule
 * in `.claude/rules/design-system.md`), so a test over every language follows them, and a language added or removed
 * needs no edit here. A folder without a `strings.xml` (`values-night`) is not a language.
 *
 * The working directory of a unit test is the module's, as [goldenPath]'s relative path assumes.
 */
internal fun shippedLanguages(resDirectory: File = File("src/main/res")): List<ShippedLanguage> {
    val folders =
        checkNotNull(resDirectory.listFiles()) { "no resource directory at ${resDirectory.absolutePath}" }
    val translated =
        folders
            .filter { it.name.startsWith("values-") && File(it, "strings.xml").isFile }
            .map { it.name.removePrefix("values-") }
            .sorted()
            .map { ShippedLanguage(it, localeOfQualifier(it)) }
    return listOf(ShippedLanguage("en", Locale.ENGLISH)) + translated
}

// "de" is the language itself; "b+zh+Hans" is the BCP 47 form, with plus signs for the hyphens.
private fun localeOfQualifier(qualifier: String): Locale =
    Locale.forLanguageTag(qualifier.removePrefix("b+").replace('+', '-'))
