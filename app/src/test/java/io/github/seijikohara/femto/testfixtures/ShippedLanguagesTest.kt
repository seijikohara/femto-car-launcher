package io.github.seijikohara.femto.testfixtures

import org.junit.Test
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShippedLanguagesTest {
    private val languages = shippedLanguages()

    @Test
    fun finds_english_and_the_fifteen_translations() = assertEquals(16, languages.size)

    @Test
    fun leads_with_the_english_source_text() = assertEquals(ShippedLanguage("en", Locale.ENGLISH), languages.first())

    @Test
    fun does_not_count_a_folder_without_strings_as_a_language() = assertFalse(languages.any { it.qualifier == "night" })

    @Test
    fun names_a_scripted_folder_by_its_language_tag() {
        val chinese = languages.single { it.qualifier == "b+zh+Hans" }
        assertEquals("zh-Hans", chinese.locale.toLanguageTag())
        assertTrue(languages.any { it.qualifier == "b+zh+Hant" })
    }
}
