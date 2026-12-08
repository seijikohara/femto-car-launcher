package io.github.seijikohara.femto.data.music

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.testfixtures.FAKE_MUSIC_PACKAGE
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * A counting decode stands in for the PackageManager icon read, so a test sees how many decodes a number of card
 * emissions cost. Robolectric only provides the context and the log.
 */
@RunWith(RobolectricTestRunner::class)
class SourceIconsTest {
    private var decodes = 0

    private val failing =
        SourceIcons(ApplicationProvider.getApplicationContext()) { packageName ->
            decodes++
            throw IllegalStateException("no icon for $packageName")
        }

    @Test
    fun `a package whose icon cannot be decoded is decoded once however often it is read`() {
        repeat(2) { failing.sourceIconOf(FAKE_MUSIC_PACKAGE) }

        assertEquals(1, decodes)
    }

    @Test
    fun `a forgotten failure is decoded again on the next read`() {
        failing.sourceIconOf(FAKE_MUSIC_PACKAGE)

        failing.forget()
        failing.sourceIconOf(FAKE_MUSIC_PACKAGE)

        assertEquals(2, decodes)
    }

    @Test
    fun `a failed decode reads as no icon every time`() {
        assertNull(failing.sourceIconOf(FAKE_MUSIC_PACKAGE))
        assertNull(failing.sourceIconOf(FAKE_MUSIC_PACKAGE))
    }

    @Test
    fun `a failed decode is logged once per package`() {
        repeat(3) { failing.sourceIconOf(FAKE_MUSIC_PACKAGE) }

        assertEquals(1, ShadowLog.getLogsForTag("SourceIcons").size)
    }

    @Test
    fun `a decoded icon is decoded once and answers every read`() {
        val icon = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).asImageBitmap()
        val icons =
            SourceIcons(ApplicationProvider.getApplicationContext()) {
                decodes++
                icon
            }

        val reads = List(2) { icons.sourceIconOf(FAKE_MUSIC_PACKAGE) }

        assertEquals(listOf(icon, icon) to 1, reads to decodes)
    }
}
