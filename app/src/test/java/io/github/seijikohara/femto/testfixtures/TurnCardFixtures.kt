package io.github.seijikohara.femto.testfixtures

import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.routing.TurnKind
import io.github.seijikohara.femto.ui.home.TurnCardState
import io.github.seijikohara.femto.ui.home.TurnManeuver

/** The turn card's three shapes: a turn, a turn with the turn after next, and the destination. */
internal object TurnCardFixtures {
    /** A left turn 300 m ahead: "300 m", "Turn left". */
    val turn = TurnCardState(maneuver = TurnManeuver.Turn(TurnKind.LEFT), distanceMeters = 300.0)

    /** [turn] with a right turn following closely: the small arrow under "Then". */
    val turnThen = turn.copy(then = TurnManeuver.Turn(TurnKind.RIGHT))

    /** [state] with the control for the spoken prompts, which are [on] or off. */
    fun withVoice(
        state: TurnCardState,
        on: Boolean,
    ) = state.copy(spoken = on)

    /** No turn left: the flag, "1.2 km", "Destination". */
    val arrive = TurnCardState(maneuver = TurnManeuver.Arrive, distanceMeters = 1_240.0)
}

/**
 * The turn card's spacing as the design states it. The tests hold the card to these values, never to the production
 * constants, so a changed production constant fails them instead of moving the expectation with it.
 */
internal object TurnCardSpec {
    /** The padding every form keeps beside its content at the card's end edge. */
    val EndPadding = 16.dp

    /** The gap between the card's contents. */
    val ContentGap = 12.dp

    /** The speaker glyph's box. */
    val VoiceGlyph = 14.dp

    /** The speaker's slot at the end of the card: a gap and the glyph's box. */
    val VoiceSlot = ContentGap + VoiceGlyph
}
