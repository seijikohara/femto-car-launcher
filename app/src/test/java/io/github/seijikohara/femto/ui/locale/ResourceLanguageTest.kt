package io.github.seijikohara.femto.ui.locale

import android.content.Context
import android.os.LocaleList
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.util.Locale
import java.util.Properties
import kotlin.test.assertEquals

/**
 * Capitals follow the language the app's strings resolved in, not the screen's locale: a locale the app does not ship
 * falls back to the source language's strings, so it takes the source language's capitals too.
 */
@RunWith(RobolectricTestRunner::class)
class ResourceLanguageTest {
    @get:Rule
    val rule = createComposeRule()

    // Azerbaijani, which the app does not ship, capitalises a dotted "i" as "İ" like Turkish; the English fallback
    // string must not take those rules.
    @Test
    @Config(qualifiers = "az")
    fun `a language the app does not ship capitalises the English fallback by English rules`() {
        // A device reads android:localeConfig from the manifest into the application info; Robolectric leaves it
        // unset, so the test points it at the config AGP generated.
        ReflectionHelpers.setField(
            ApplicationProvider.getApplicationContext<Context>().applicationInfo,
            "localeConfigRes",
            R.xml._generated_res_locale_config,
        )
        rule.setContent { Text(stringResource(R.string.music_playing_next).uppercaseInResourceLanguage()) }

        rule.onNodeWithText("PLAYING NEXT").assertExists()
    }

    @Test
    fun `a shipped language with another region resolves to the shipped language`() =
        assertEquals(Locale.forLanguageTag("pt-PT"), resolve("pt-PT"))

    @Test
    fun `a script the region implies picks the shipped language of that script`() =
        assertEquals(Locale.forLanguageTag("zh-TW"), resolve("zh-TW"))

    @Test
    fun `the first shipped language of the list wins over an unshipped one before it`() =
        assertEquals(Locale.forLanguageTag("tr"), resolve("az", "tr"))

    @Test
    fun `no shipped language falls back to the source language`() = assertEquals(SOURCE_LANGUAGE, resolve("az"))

    // The unit test's working directory is the module's.
    @Test
    fun `the source language is the one resources_properties names`() {
        val properties = File("src/main/res/resources.properties").reader().use { Properties().apply { load(it) } }

        assertEquals(Locale.forLanguageTag(properties.getProperty("unqualifiedResLocale")), SOURCE_LANGUAGE)
    }

    private fun resolve(vararg tags: String): Locale =
        resolvedResourceLocale(LocaleList.forLanguageTags(tags.joinToString(",")), SHIPPED)

    private companion object {
        // A slice of the shipped list, in the form the generated locale config writes it.
        val SHIPPED = listOf("en-US", "pt", "zh-Hans", "zh-Hant", "tr").map(Locale::forLanguageTag)
    }
}
