package io.github.seijikohara.femto.ui.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.seijikohara.femto.data.common.WhileUiSubscribed
import io.github.seijikohara.femto.data.voice.SpeechInput
import io.github.seijikohara.femto.data.voice.VoiceRecognizer
import io.github.seijikohara.femto.ui.common.application
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Drives the in-launcher voice flow: owns a [SpeechInput] (the platform
 * [VoiceRecognizer]) and surfaces its lifecycle as [AssistantUiState]. The recognizer captures speech in-process so
 * the assistant stays on the launcher rather than handing off to a system
 * Activity; the sheet falls back to delegation when recognition is unavailable.
 */
internal class AssistantViewModel(
    private val recognizer: SpeechInput,
) : ViewModel() {
    val uiState: StateFlow<AssistantUiState> =
        recognizer.state
            .map { AssistantUiState(voice = it) }
            .stateIn(
                viewModelScope,
                WhileUiSubscribed,
                AssistantUiState(voice = recognizer.state.value),
            )

    fun onAction(action: AssistantAction) {
        when (action) {
            AssistantAction.StartListening -> recognizer.start()
            AssistantAction.StopListening -> recognizer.stop()
            AssistantAction.Reset -> recognizer.reset()
        }
    }

    override fun onCleared() {
        recognizer.destroy()
    }
}

internal val AssistantViewModelFactory: ViewModelProvider.Factory =
    viewModelFactory {
        initializer {
            AssistantViewModel(recognizer = VoiceRecognizer(application()))
        }
    }
