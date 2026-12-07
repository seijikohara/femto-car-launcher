package io.github.seijikohara.femto.ui.common

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.seijikohara.femto.testfixtures.RequestedWindowSizeRule
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog
import kotlin.test.assertEquals

/**
 * A dialog's window follows the host activity's fullscreen choice, as the
 * sheets do: with fullscreen on, dialogs showed the navigation bar.
 */
@RunWith(RobolectricTestRunner::class)
class DialogFullscreenEffectTest {
    // The dialog opens its own window.
    @get:Rule(order = 0)
    val requestedWindowSizeRule = RequestedWindowSizeRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private val host = Robolectric.buildActivity(HostActivity::class.java).setup().get()

    @Test
    fun a_dialog_hides_its_bars_while_the_host_is_fullscreen() {
        host.fullscreen = true
        openDialog()

        assertEquals(false, systemBarsVisible())
    }

    @Test
    fun a_dialog_shows_its_bars_while_the_host_is_not_fullscreen() {
        host.fullscreen = false
        openDialog()

        assertEquals(true, systemBarsVisible())
    }

    @Test
    fun an_open_dialog_follows_a_change_of_the_host() {
        host.fullscreen = false
        openDialog()

        rule.runOnIdle { host.fullscreen = true }
        rule.waitForIdle()

        assertEquals(false, systemBarsVisible())
    }

    private fun openDialog() {
        rule.setContent {
            CompositionLocalProvider(LocalActivity provides host) {
                FemtoTheme {
                    MessageDialog(title = null, text = "Message", confirmLabel = "OK", onConfirm = {}, onDismiss = {})
                }
            }
        }
        rule.waitForIdle()
    }

    private fun systemBarsVisible(): Boolean? =
        ViewCompat
            .getRootWindowInsets(ShadowDialog.getLatestDialog().window!!.decorView)
            ?.isVisible(WindowInsetsCompat.Type.systemBars())

    /** A launcher-like host: an activity that records the fullscreen choice it applied. */
    internal class HostActivity :
        ComponentActivity(),
        FullscreenHost {
        override var fullscreen by mutableStateOf(false)
    }
}
