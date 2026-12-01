package io.github.seijikohara.femto.ui.settings.components

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The parts of a provider key and a custom style URL that the settings rows show on a shared in-car screen. Robolectric
 * because the style URL's host comes from `android.net.Uri`. Every key and URL here is made up.
 */
@RunWith(RobolectricTestRunner::class)
class SecretSummariesTest {
    @Test
    fun `a key shows only its last four characters after the mask`() {
        assertEquals("••••WXYZ", maskedKeyOrNull("made-up-test-key-0123456789WXYZ"))
    }

    @Test
    fun `a key of four characters or fewer shows whole after the mask`() {
        assertEquals("••••abc", maskedKeyOrNull("abc"))
    }

    @Test
    fun `an empty or blank key has nothing to show`() {
        listOf("", "   ").forEach { assertNull(maskedKeyOrNull(it)) }
    }

    @Test
    fun `a style URL shows its host, never its path or query`() {
        assertEquals(
            "tiles.example.test",
            styleUrlShownPartOrNull("https://tiles.example.test/styles/basic/style.json?key=made-up-key"),
        )
    }

    @Test
    fun `a style URL is trimmed before its host is taken`() {
        assertEquals("tiles.example.test", styleUrlShownPartOrNull("  https://tiles.example.test/style.json  "))
    }

    @Test
    fun `a value without a host shows what comes before its query`() {
        assertEquals("styles/basic.json", styleUrlShownPartOrNull("styles/basic.json?key=made-up-key"))
    }

    @Test
    fun `an empty or blank style URL has nothing to show`() {
        listOf("", "   ").forEach { assertNull(styleUrlShownPartOrNull(it)) }
    }
}
