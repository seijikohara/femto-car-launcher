package io.github.seijikohara.femto.ui.destination

import io.github.seijikohara.femto.data.location.VehicleMotion
import io.github.seijikohara.femto.data.voice.VoiceState
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.test.assertEquals

private const val FAILURE_RES = 42

/**
 * Priority table for [statusMessageOrNull], the one line under the search field. Each row turns on every condition
 * that ranks below the one it expects, so the row proves that condition outranks the rest: the voice step, then a
 * received place that could not be read, then the missing hand-off app, then the motion line; nothing when idle.
 */
@RunWith(Parameterized::class)
internal class StatusMessageTest(
    private val voice: VoiceState,
    private val receivedUnreadable: Boolean,
    private val handOffAvailable: Boolean,
    private val motion: VehicleMotion,
    private val expected: StatusMessage?,
) {
    @Test
    fun `picks the highest ranked line`() {
        val state =
            DestinationUiState.Initial.copy(
                voice = voice,
                receivedUnreadable = receivedUnreadable,
                handOffAvailable = handOffAvailable,
                motion = motion,
            )
        assertEquals(expected, state.statusMessageOrNull())
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0} unreadable={1} handOff={2} {3} -> {4}")
        fun cases(): List<Array<Any?>> =
            listOf(
                // Listening outranks everything below it.
                arrayOf(
                    VoiceState.Listening("Central"),
                    true,
                    false,
                    VehicleMotion.MOVING,
                    StatusMessage.Voice("Central"),
                ),
                // A failed recognition outranks everything below it.
                arrayOf(
                    VoiceState.Failed(FAILURE_RES),
                    true,
                    false,
                    VehicleMotion.MOVING,
                    StatusMessage.VoiceFailed(FAILURE_RES),
                ),
                // An unreadable received place outranks the missing app and the motion line.
                arrayOf(VoiceState.Idle, true, false, VehicleMotion.MOVING, StatusMessage.ReceivedUnreadable),
                // The missing app outranks the motion line.
                arrayOf(VoiceState.Idle, false, false, VehicleMotion.MOVING, StatusMessage.NoHandler),
                // The motion line, alone.
                arrayOf(VoiceState.Idle, false, true, VehicleMotion.MOVING, StatusMessage.MovingHint),
                // Idle and parked: no line.
                arrayOf(VoiceState.Idle, false, true, VehicleMotion.PARKED, null),
                // An unknown motion allows typing, so it says nothing either.
                arrayOf(VoiceState.Idle, false, true, VehicleMotion.UNKNOWN, null),
                // Only listening and failing are voice lines: a device without a recognizer, or a result already
                // taken, leaves the line to the conditions below.
                arrayOf(VoiceState.Unavailable, false, true, VehicleMotion.MOVING, StatusMessage.MovingHint),
                arrayOf(VoiceState.Result("Central"), false, false, VehicleMotion.PARKED, StatusMessage.NoHandler),
            )
    }
}
