package io.github.seijikohara.femto.ui.common

import android.content.Context
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.voice.VoiceState
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.ui.assistant.AssistantScreen
import io.github.seijikohara.femto.ui.assistant.AssistantUiState
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The automotive touch floor (AGENTS.md#automotive-overrides) on text actions that carry no container of their own:
 * a dialog button with a label shorter than the floor still takes the full target both ways, and the assistant's
 * "Again" under a voice result is a full-height target.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class TextActionTouchTargetTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `a short-label dialog button is a full-size touch target`() {
        rule.setContent {
            FemtoTheme {
                MessageDialog(title = null, text = MESSAGE, confirmLabel = SHORT_LABEL, onConfirm = {}, onDismiss = {})
            }
        }

        rule
            .onNodeWithText(SHORT_LABEL)
            .assertWidthIsAtLeast(FemtoDimens.MinTouchTarget)
            .assertHeightIsAtLeast(FemtoDimens.MinTouchTarget)
    }

    @Test
    fun `Again under a voice result is a full-height touch target`() {
        rule.setContent {
            FemtoTheme {
                AssistantScreen(
                    uiState = AssistantUiState(voice = VoiceState.Result(RECOGNIZED)),
                    onMicTap = {},
                    onReset = {},
                    onSubmitQuery = {},
                    onLaunchOption = {},
                )
            }
        }

        rule
            .onNodeWithText(context.getString(R.string.assistant_voice_again))
            .assertHeightIsAtLeast(FemtoDimens.MinTouchTarget)
    }

    private companion object {
        const val MESSAGE = "Saved."
        const val SHORT_LABEL = "OK"
        const val RECOGNIZED = "nearest coffee shop"
    }
}
