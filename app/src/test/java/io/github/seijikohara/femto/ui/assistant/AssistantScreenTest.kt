package io.github.seijikohara.femto.ui.assistant

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.voice.VoiceState
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.runners.Enclosed
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner

// The mic and the no-op callbacks are never under test here; each case passes only the callback it asserts.
private fun ComposeContentTestRule.setScreen(
    uiState: AssistantUiState,
    onLaunchOption: (AssistantOption) -> Unit = {},
    onSubmitQuery: (String) -> Unit = {},
    onReset: () -> Unit = {},
) = setContent {
    FemtoTheme {
        AssistantScreen(
            uiState = uiState,
            onMicTap = {},
            onReset = onReset,
            onSubmitQuery = onSubmitQuery,
            onLaunchOption = onLaunchOption,
        )
    }
}

/**
 * The assistant sheet in two groups. [DelegationRows] drives the system-intent rows in isolation: with
 * `VoiceState.Unavailable` the in-launcher voice surface is hidden, so their dispatch is asserted without a
 * recognizer. [VoiceSurface] drives the in-launcher surface through the states a recognizer reports.
 */
@RunWith(Enclosed::class)
class AssistantScreenTest {
    @RunWith(ParameterizedRobolectricTestRunner::class)
    internal class DelegationRows(
        private val option: AssistantOption,
    ) {
        @get:Rule
        val rule = createComposeRule()

        @Test
        fun tapping_the_row_dispatches_its_option() {
            val launched = mutableListOf<AssistantOption>()
            rule.setScreen(AssistantUiState(voice = VoiceState.Unavailable), onLaunchOption = { launched += it })

            rule.onNodeWithText(stringRes(labelRes(option))).assertIsDisplayed().performClick()
            rule.waitForIdle()

            assertEquals(listOf(option), launched)
        }

        companion object {
            // An exhaustive `when`, so a new option cannot ship without a row label here.
            @StringRes
            private fun labelRes(option: AssistantOption): Int =
                when (option) {
                    AssistantOption.ASSISTANT -> R.string.assistant_option_assistant
                    AssistantOption.VOICE_COMMAND -> R.string.assistant_option_voice_command
                    AssistantOption.VOICE_SEARCH -> R.string.assistant_option_voice_search
                }

            @JvmStatic
            @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
            fun options(): List<AssistantOption> = AssistantOption.entries
        }
    }

    @RunWith(RobolectricTestRunner::class)
    class VoiceSurface {
        @get:Rule
        val rule = createComposeRule()

        @Test
        fun renders_all_three_delegation_options_when_no_recognizer_exists() {
            rule.setScreen(AssistantUiState(voice = VoiceState.Unavailable))

            rule.onNodeWithText(stringRes(R.string.assistant_option_assistant)).assertIsDisplayed()
            rule.onNodeWithText(stringRes(R.string.assistant_option_voice_command)).assertIsDisplayed()
            rule.onNodeWithText(stringRes(R.string.assistant_option_voice_search)).assertIsDisplayed()
            rule.waitForIdle()
        }

        @Test
        fun a_result_shows_the_recognized_text_and_search_submits_it() {
            val submitted = mutableListOf<String>()
            rule.setScreen(AssistantUiState(voice = VoiceState.Result(QUERY)), onSubmitQuery = { submitted += it })

            rule.onNodeWithText(QUERY).assertIsDisplayed()
            rule.onNodeWithText(stringRes(R.string.assistant_voice_search)).performClick()
            rule.waitForIdle()

            assertEquals(listOf(QUERY), submitted)
        }

        @Test
        fun a_result_offers_speak_again_which_resets() {
            var resets = 0
            rule.setScreen(AssistantUiState(voice = VoiceState.Result(QUERY)), onReset = { resets++ })

            rule.onNodeWithText(stringRes(R.string.assistant_voice_again)).performClick()
            rule.waitForIdle()

            assertEquals(1, resets)
        }

        @Test
        fun a_failure_shows_its_message_without_a_result_action() {
            rule.setScreen(AssistantUiState(voice = VoiceState.Failed(R.string.assistant_voice_error_no_match)))

            rule.onNodeWithText(stringRes(R.string.assistant_voice_error_no_match)).assertIsDisplayed()
            rule.onNodeWithText(stringRes(R.string.assistant_voice_search)).assertDoesNotExist()
            rule.onNodeWithText(stringRes(R.string.assistant_voice_again)).assertDoesNotExist()
            rule.waitForIdle()
        }
    }
}

private const val QUERY = "nearest coffee shop"
