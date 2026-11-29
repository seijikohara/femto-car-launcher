package io.github.seijikohara.femto.ui.theme

import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.display.MotionTier
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * Pins [Motion.Presence] and [Motion.rememberLastNonNull], the pair everything on the dashboard comes and goes through:
 * an element present at first composition is there without an enter, a leaving one stays composed through its exit
 * unless the tier is OFF, the tier defaults to the theme's, and the helper hands a leaving element its last value.
 * The transitions themselves are [Motion.panelEnter] / [Motion.panelExit], which [MotionTest] pins.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PresenceTest {
    @get:Rule
    val rule = createComposeRule()

    private var visible by mutableStateOf(true)

    // Commit a test-thread write and run the frames that recompose on it and start the transition. Far shorter than
    // any exit of a tier that animates.
    private fun commitFrames() {
        Snapshot.sendApplyNotifications()
        repeat(COMMIT_FRAMES) { rule.mainClock.advanceTimeByFrame() }
    }

    private fun shown() = rule.onAllNodesWithTag(CONTENT)

    @Test
    fun `an element visible at first composition is there without an enter`() {
        val states = mutableListOf<Pair<EnterExitState, EnterExitState>>()
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FemtoTheme {
                Motion.Presence(visible = true) {
                    states += transition.currentState to transition.targetState
                    Box(Modifier.size(8.dp).testTag(CONTENT))
                }
            }
        }
        rule.mainClock.advanceTimeByFrame()

        assertEquals(EnterExitState.Visible to EnterExitState.Visible, states.first())
    }

    @Test
    fun `a leaving element stays composed through its exit and then goes`() {
        setPresence(themeTier = MotionTier.STANDARD)

        visible = false
        commitFrames()
        val midExit = shown().fetchSemanticsNodes().size
        rule.mainClock.advanceTimeBy(EXIT_BOUND_MS)

        assertEquals(1 to 0, midExit to shown().fetchSemanticsNodes().size)
    }

    @Test
    fun `with motion off a leaving element goes at once`() {
        setPresence(themeTier = MotionTier.STANDARD, tier = MotionTier.OFF)

        visible = false
        commitFrames()

        shown().assertCountEquals(0)
    }

    @Test
    fun `the tier defaults to the one the theme carries`() {
        setPresence(themeTier = MotionTier.OFF)

        visible = false
        commitFrames()

        shown().assertCountEquals(0)
    }

    @Test
    fun `the helper returns the value, then its last non-null one, and null before it had one`() {
        var value: String? by mutableStateOf(null)
        val returned = mutableListOf<String?>()
        rule.setContent { returned += Motion.rememberLastNonNull(value) }

        listOf("first", null, "second", null).forEach {
            value = it
            rule.waitForIdle()
        }

        assertEquals(listOf(null, "first", "first", "second", "second"), returned)
    }

    // A null tier leaves Presence on its default, the theme's.
    private fun setPresence(
        themeTier: MotionTier,
        tier: MotionTier? = null,
    ) {
        rule.setContent {
            FemtoTheme(motionTier = themeTier) {
                if (tier == null) {
                    Motion.Presence(visible = visible) { Box(Modifier.size(8.dp).testTag(CONTENT)) }
                } else {
                    Motion.Presence(visible = visible, tier = tier) { Box(Modifier.size(8.dp).testTag(CONTENT)) }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    private companion object {
        const val CONTENT = "presenceContent"
        const val COMMIT_FRAMES = 2

        // Longer than any exit Motion.panelExit gives.
        const val EXIT_BOUND_MS = 2_000L
    }
}
