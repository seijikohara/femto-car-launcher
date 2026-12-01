package io.github.seijikohara.femto.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.testfixtures.ScreenshotCompareOptions
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * Pins [Motion.ContentCrossfade]'s no-dip dissolve property, which no settled
 * frame can show: the stock `Crossfade` defect it guards against exists only
 * mid-transition, where both layers sit at partial alpha and the backdrop
 * bleeds through content that is opaque in both frames.
 *
 * Both states render the SAME opaque gray square over a red backdrop, so the
 * mid-transition golden must be pure gray — under the old `Crossfade` ~25% of
 * the red backdrop would tint it. Solid rectangles keep the render free of
 * font antialiasing, and the frozen test clock lands the capture on the same
 * frame every run, so the goldens are deterministic. The suite also guards the
 * settled frame (a child left compositing additively after the transition
 * would blow out against the backdrop) and the prune contract (the outgoing
 * state must leave the composition once the dissolve settles). The keyed
 * tests pin the content key: a new state under the showing key reaches that
 * layer with no dissolve, and a new key dissolves with the leaving layer
 * drawing its key's last state. One test pins the tier's default, the theme's.
 *
 * Golden provenance: unlike the text-bearing screens (whose goldens must be
 * recorded on the CI OS — see DashboardScreenshotTest), these two goldens are
 * exempt from that rule and were recorded locally: solid rectangles carry no
 * font antialiasing, so every OS renders identical pixels. A CI record sweep
 * regenerating them is expected to be a no-op.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class ContentCrossfadeDissolveTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private var state by mutableStateOf("first")

    private fun setDissolveContent() {
        composeTestRule.setContent {
            Box(modifier = Modifier.size(64.dp).background(Backdrop)) {
                Motion.ContentCrossfade(targetState = state, tier = MotionTier.STANDARD, label = "dissolve") { shown ->
                    Box(
                        modifier =
                            Modifier
                                .size(64.dp)
                                .background(SharedContent)
                                .testTag(shown),
                    )
                }
            }
        }
    }

    @Test
    fun `mid-transition keeps shared opaque content free of backdrop bleed`() {
        composeTestRule.mainClock.autoAdvance = false
        setDissolveContent()
        composeTestRule.mainClock.advanceTimeByFrame()

        // With the clock manual, nothing else flushes a test-thread snapshot
        // write to the recomposer; without the explicit notification the
        // transition never starts and the capture silently degrades into a
        // settled frame (gray for the wrong reason).
        state = "second"
        Snapshot.sendApplyNotifications()
        // One frame commits the recomposition and starts the transition; then
        // land mid-fade, where the old Crossfade let ~25% of the backdrop
        // through the shared pixels.
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(100)

        // Both layers must still be composed, or the capture silently degrades
        // into a second settled frame (pure gray is ALSO the settled result) —
        // e.g. if the STANDARD duration ever drops below the advance above.
        composeTestRule.onAllNodesWithTag("first").assertCountEquals(1)
        composeTestRule.onAllNodesWithTag("second").assertCountEquals(1)

        composeTestRule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/dissolve-mid-transition.png",
            roborazziOptions = ScreenshotCompareOptions,
        )
    }

    @Test
    fun `settled content composites plainly with no additive residue`() {
        setDissolveContent()
        composeTestRule.waitForIdle()

        state = "second"
        composeTestRule.waitForIdle()

        composeTestRule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/dissolve-settled.png",
            roborazziOptions = ScreenshotCompareOptions,
        )
    }

    @Test
    fun `settled dissolve prunes the outgoing content`() {
        setDissolveContent()
        composeTestRule.waitForIdle()

        state = "second"
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodesWithTag("first").assertCountEquals(0)
        composeTestRule.onNodeWithTag("second").assertExists()
    }

    // The states whose layer took a tap, in order.
    private val taps = mutableListOf<String>()

    // Keyed on each state's first letter: "a1" and "a2" are one kind, "b1" another.
    private fun setKeyedContent() {
        composeTestRule.setContent {
            Motion.ContentCrossfade(
                targetState = state,
                tier = MotionTier.STANDARD,
                label = "keyed",
                contentKey = { it.first() },
            ) { shown -> Box(modifier = Modifier.size(64.dp).testTag(shown).clickable { taps += shown }) }
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false
    }

    // Commit a test-thread write and land early in the fade, as the backdrop test does: two commits in a row still
    // land inside one STANDARD dissolve.
    private fun commitMidFade(next: String) {
        state = next
        Snapshot.sendApplyNotifications()
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(EARLY_IN_FADE_MS)
    }

    private fun shown(vararg tags: String) =
        tags.map { tag -> composeTestRule.onAllNodesWithTag(tag).fetchSemanticsNodes().size }

    @Test
    fun `a new state under the showing key reaches its layer without a dissolve`() {
        state = "a1"
        setKeyedContent()

        commitMidFade("a2")

        assertEquals(listOf(0, 1), shown("a1", "a2"))
    }

    @Test
    fun `a new key dissolves while the leaving layer keeps its key's last state`() {
        state = "a1"
        setKeyedContent()
        commitMidFade("a2")
        composeTestRule.mainClock.advanceTimeBy(SETTLE_MS)

        commitMidFade("b1")
        val midDissolve = shown("a2", "b1")
        composeTestRule.mainClock.advanceTimeBy(SETTLE_MS)

        assertEquals(listOf(listOf(1, 1), listOf(0, 1)), listOf(midDissolve, shown("a2", "b1")))
    }

    @Test
    fun `the arriving layer takes its key's newest state mid-dissolve`() {
        state = "a1"
        setKeyedContent()
        commitMidFade("b1")

        commitMidFade("b2")

        assertEquals(listOf(1, 0, 1), shown("a1", "b1", "b2"))
    }

    // No tier given: the theme's OFF makes the new key replace the old at once, where STANDARD would still show both.
    @Test
    fun `the tier defaults to the one the theme carries`() {
        state = "a1"
        composeTestRule.setContent {
            FemtoTheme(motionTier = MotionTier.OFF) {
                Motion.ContentCrossfade(targetState = state, label = "themed") { shown ->
                    Box(modifier = Modifier.size(64.dp).testTag(shown))
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false

        commitMidFade("b1")

        assertEquals(listOf(0, 1), shown("a1", "b1"))
    }

    // A key that comes back before its dissolve ends: the other key's layer fades back out rather than vanishing, and
    // the dissolve settles on one layer of the returning key, which takes taps, with nothing left behind.
    @Test
    fun `a key going A, B, A in quick succession ends on one layer of A that takes taps`() {
        state = "a1"
        setKeyedContent()

        commitMidFade("b1")
        commitMidFade("a1")
        val returned = shown("a1", "b1")
        composeTestRule.mainClock.advanceTimeBy(SETTLE_MS)
        val settled = shown("a1", "b1")
        composeTestRule.onNodeWithTag("a1").performClick()
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(Triple(listOf(1, 1), listOf(1, 0), listOf("a1")), Triple(returned, settled, taps))
    }

    // The first state's layer holds a control whose target overhangs the layer on every side, as a row's trailing
    // control overhangs its row. The second state's layer holds none, so a tap on the overhang meets the leaving layer
    // alone, and the layer is larger than the minimum touch target, so no touch slack around it reaches the tap either.
    private fun setOverhangContent() {
        composeTestRule.setContent {
            Box(
                modifier = Modifier.size(128.dp).clickable { taps += "behind" },
                contentAlignment = Alignment.Center,
            ) {
                Motion.ContentCrossfade(targetState = state, tier = MotionTier.STANDARD, label = "overhang") { shown ->
                    Box(modifier = Modifier.size(64.dp)) {
                        if (shown == "first") {
                            Box(modifier = Modifier.requiredSize(96.dp).testTag(shown).clickable { taps += shown })
                        }
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.autoAdvance = false
    }

    // The tap lands on the control's target below the leaving layer's bounds: it must neither act on the control nor
    // fall through to what lies behind the dissolve.
    @Test
    fun `a tap on a leaving layer's control beyond the layer's bounds does nothing`() {
        setOverhangContent()

        commitMidFade("second")
        composeTestRule.onNodeWithTag("first").performTouchInput { click(bottomCenter) }
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(emptyList(), taps)
    }

    private companion object {
        val Backdrop = Color.Red
        val SharedContent = Color(0xFF808080)

        // Longer than any dissolve Motion gives.
        const val SETTLE_MS = 2_000L
        const val EARLY_IN_FADE_MS = 50L
    }
}
