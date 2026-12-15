package io.github.seijikohara.femto.ui.host

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.seijikohara.femto.data.fonts.FontSlot
import io.github.seijikohara.femto.testfixtures.FakeDisplaySettingsStore
import io.github.seijikohara.femto.testfixtures.FakeOfflineRegionsPort
import io.github.seijikohara.femto.testfixtures.FakeRoutingDataPort
import io.github.seijikohara.femto.testfixtures.MainLooperDrainRule
import io.github.seijikohara.femto.testfixtures.RequestedWindowSizeRule
import io.github.seijikohara.femto.testfixtures.fakeSettingsViewModel
import io.github.seijikohara.femto.testfixtures.fontRepository
import io.github.seijikohara.femto.ui.fontpicker.FontPickerSheet
import io.github.seijikohara.femto.ui.fontpicker.FontPickerViewModel
import io.github.seijikohara.femto.ui.offlinemap.OfflineRegionsSheet
import io.github.seijikohara.femto.ui.offlinemap.OfflineRegionsViewModel
import io.github.seijikohara.femto.ui.routingdata.RoutingDataSheet
import io.github.seijikohara.femto.ui.routingdata.RoutingDataViewModel
import io.github.seijikohara.femto.ui.settings.SettingsDestinations
import io.github.seijikohara.femto.ui.settings.SettingsSheet
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import kotlinx.coroutines.test.TestScope
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins that a back gesture reaches the Material sheet itself, which shrinks under the finger and then closes. A
 * `BackHandler` in the sheet's content takes the gesture first, and the sheet then stands still until it disappears.
 * The settings sheet keeps one on purpose: it has a partly expanded rest, where the first back would otherwise stop.
 */
@RunWith(RobolectricTestRunner::class)
class SheetBackGestureTest {
    // The font picker's loading indicator still turns when its test ends.
    @get:Rule(order = 0)
    val mainLooperDrain = MainLooperDrainRule()

    // The sheet opens its own window.
    @get:Rule(order = 1)
    val requestedWindowSizeRule = RequestedWindowSizeRule()

    @get:Rule(order = 2)
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule(order = 3)
    val tempFolder = TemporaryFolder()

    private var dismissals = 0

    private val sheetBack: OnBackPressedDispatcher
        get() = (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher

    @Test
    fun `the font picker follows the gesture and closes`() {
        val repository = TestScope().fontRepository(File(tempFolder.root, "catalog.json"))
        hold(key = "font-picker-LATIN") { FontPickerViewModel(repository, FontSlot.LATIN) }
        assertFollowsTheGestureAndCloses { onDismiss ->
            FontPickerSheet(slot = FontSlot.LATIN, onDismiss = onDismiss, fullscreen = false)
        }
    }

    @Test
    fun `the saved map regions follow the gesture and close`() {
        hold { OfflineRegionsViewModel(FakeOfflineRegionsPort(), FakeDisplaySettingsStore(), position = { null }) }
        assertFollowsTheGestureAndCloses { onDismiss ->
            OfflineRegionsSheet(onDismiss = onDismiss, fullscreen = false)
        }
    }

    @Test
    fun `the routing data follows the gesture and closes`() {
        hold { RoutingDataViewModel(FakeRoutingDataPort(initial = emptyList())) }
        assertFollowsTheGestureAndCloses { onDismiss ->
            RoutingDataSheet(onDismiss = onDismiss, fullscreen = false)
        }
    }

    @Test
    fun `one back closes the settings from their expanded rest`() {
        hold { fakeSettingsViewModel() }
        rule.setContent {
            FemtoTheme {
                SettingsSheet(
                    destinations = SettingsDestinations.None,
                    onDismiss = { dismissals++ },
                    fullscreen = false,
                )
            }
        }
        rule
            .onNode(
                SemanticsMatcher.keyIsDefined(SemanticsActions.Expand),
            ).performSemanticsAction(SemanticsActions.Expand)
        rule.waitForIdle()
        // Only the expanded sheet offers to collapse.
        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse)).assertExists()

        rule.runOnIdle { sheetBack.onBackPressed() }
        rule.waitForIdle()
        assertEquals(1, dismissals)
    }

    // Give the activity the view model the sheet's route then finds, so the route builds none over the real stores.
    private inline fun <reified T : ViewModel> hold(
        key: String? = null,
        crossinline create: () -> T,
    ) {
        rule.runOnUiThread {
            val provider = ViewModelProvider(rule.activity, viewModelFactory { initializer { create() } })
            if (key == null) provider[T::class] else provider[key, T::class]
        }
    }

    private fun assertFollowsTheGestureAndCloses(sheet: @Composable (onDismiss: () -> Unit) -> Unit) {
        rule.setContent {
            FemtoTheme { sheet { dismissals++ } }
        }
        rule.waitForIdle()
        val atRest = handleWidth()

        rule.runOnIdle {
            sheetBack.dispatchOnBackStarted(backEvent(progress = 0f))
            sheetBack.dispatchOnBackProgressed(backEvent(progress = 1f))
        }
        assertTrue(handleWidth() < atRest, "the sheet keeps its size under the gesture")

        rule.runOnIdle { sheetBack.onBackPressed() }
        rule.waitForIdle()
        assertEquals(1, dismissals)
    }

    // The sheet scales its content with itself, and its drag handle, the one node with a dismiss action, is in there.
    private fun handleWidth(): Float =
        rule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .fetchSemanticsNode()
            .boundsInRoot
            .width

    private fun backEvent(progress: Float) =
        BackEventCompat(touchX = 0f, touchY = 0f, progress = progress, swipeEdge = BackEventCompat.EDGE_LEFT)
}
