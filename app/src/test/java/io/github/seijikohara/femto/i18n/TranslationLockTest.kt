package io.github.seijikohara.femto.i18n

import io.github.seijikohara.femto.testfixtures.shippedLanguages
import org.junit.Test
import kotlin.test.assertTrue

/**
 * The translations follow the English source text: a translatable string whose English text changed since the lock was
 * written still carries translations of the old text in every language folder, and Lint cannot see that
 * (`MissingTranslation` checks only that a translation exists). See the Translations rule in
 * `.claude/rules/design-system.md`.
 */
class TranslationLockTest {
    private val current = currentTranslationLock()
    private val locked = readTranslationLock()

    @Test
    fun every_english_text_matches_the_text_its_translations_were_made_from() {
        val changed = current.filter { (key, hash) -> locked[key]?.let { it != hash } == true }.keys
        assertTrue(
            changed.isEmpty(),
            "The English text of these strings changed after their translations were last updated:\n" +
                changed.joinToString("\n") { "  $it" } +
                "\nUpdate each of them in all $translationCount language folders ($translationFolders), " +
                "then refresh the lock with $UPDATE_TRANSLATION_LOCK_TASK.",
        )
    }

    @Test
    fun lock_lists_no_string_the_english_text_no_longer_has() {
        val gone = locked.keys - current.keys
        assertTrue(
            gone.isEmpty(),
            "The translation lock lists strings that are gone or no longer translatable:\n" +
                gone.joinToString("\n") { "  $it" } +
                "\nRefresh the lock with $UPDATE_TRANSLATION_LOCK_TASK.",
        )
    }

    @Test
    fun lock_lists_every_translatable_string() {
        val missing = current.keys - locked.keys
        assertTrue(
            missing.isEmpty(),
            "The translation lock misses these translatable strings:\n" +
                missing.joinToString("\n") { "  $it" } +
                "\nTranslate each of them into all $translationCount language folders ($translationFolders), " +
                "then refresh the lock with $UPDATE_TRANSLATION_LOCK_TASK.",
        )
    }

    private companion object {
        val translations = shippedLanguages().drop(1)
        val translationCount = translations.size
        val translationFolders = translations.joinToString { "values-${it.qualifier}" }
    }
}
