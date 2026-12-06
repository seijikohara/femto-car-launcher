@file:OptIn(ExperimentalCoroutinesApi::class) // UnconfinedTestDispatcher below.

package io.github.seijikohara.femto.ui.assistant

import app.cash.turbine.test
import io.github.seijikohara.femto.data.voice.VoiceState
import io.github.seijikohara.femto.testfixtures.FakeSpeechInput
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

class AssistantViewModelTest {
    @get:Rule
    val mainRule = MainDispatcherRule(UnconfinedTestDispatcher())

    @Test
    fun `Reset discards the last result and returns to idle`() =
        runTest {
            val viewModel =
                AssistantViewModel(recognizer = FakeSpeechInput(initial = VoiceState.Result("weather tomorrow")))
            viewModel.uiState.test {
                awaitItem()
                viewModel.onAction(AssistantAction.Reset)
                assertEquals(VoiceState.Idle, awaitItem().voice)
                cancelAndIgnoreRemainingEvents()
            }
        }
}
