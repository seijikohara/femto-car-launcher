package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.voice.SpeechInput
import io.github.seijikohara.femto.data.voice.VoiceState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Scriptable [SpeechInput]: a test sets [state] to play the recognizer's
 * lifecycle and reads [calls] to see what the ViewModel drove.
 */
internal class FakeSpeechInput(
    initial: VoiceState = VoiceState.Idle,
) : SpeechInput {
    val mutableState = MutableStateFlow(initial)
    override val state: StateFlow<VoiceState> = mutableState

    /** Every control call in order ("start", "stop", "reset", "destroy"). */
    val calls = mutableListOf<String>()

    override fun start() {
        calls += "start"
        mutableState.value = VoiceState.Listening(partial = "")
    }

    override fun stop() {
        calls += "stop"
    }

    override fun reset() {
        calls += "reset"
        mutableState.value = VoiceState.Idle
    }

    override fun destroy() {
        calls += "destroy"
    }
}
