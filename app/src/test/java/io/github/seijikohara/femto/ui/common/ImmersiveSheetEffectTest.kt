package io.github.seijikohara.femto.ui.common

import android.view.View
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.seijikohara.femto.testfixtures.RequestedWindowSizeRule
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * A sheet's window follows the launcher's fullscreen choice live: the Settings
 * sheet holds the switch, and turning fullscreen off left the sheet's bars
 * hidden until the sheet closed.
 */
@RunWith(RobolectricTestRunner::class)
class ImmersiveSheetEffectTest {
    // The sheet opens its own window.
    @get:Rule(order = 0)
    val requestedWindowSizeRule = RequestedWindowSizeRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private var fullscreen by mutableStateOf(true)
    private lateinit var sheetView: View

    @Test
    fun a_sheet_window_hides_its_bars_while_fullscreen_is_on() {
        openSheet()

        assertEquals(false, systemBarsVisible())
    }

    @Test
    fun a_sheet_window_shows_its_bars_when_fullscreen_turns_off() {
        openSheet()

        fullscreen = false
        rule.waitForIdle()

        assertEquals(true, systemBarsVisible())
    }

    private fun openSheet() {
        rule.setContent {
            FemtoTheme {
                FemtoModalSheet(onDismiss = {}, fullscreen = fullscreen, heightFraction = 0.5f) {
                    sheetView = LocalView.current
                    Text("Sheet")
                }
            }
        }
        rule.waitForIdle()
    }

    private fun systemBarsVisible(): Boolean? =
        ViewCompat.getRootWindowInsets(sheetView)?.isVisible(WindowInsetsCompat.Type.systemBars())
}
