package io.github.seijikohara.femto.ui.home

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.data.routing.RouteProgress
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.fakeAddress
import io.github.seijikohara.femto.testfixtures.fakeTripState
import io.github.seijikohara.femto.ui.home.components.SpeedOverlay
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The speed readout's parts come and go by fading only, and its texts dissolve as they change, while nothing the
 * dashboard measures moves during a transition: the readout's reported size places the vehicle marker and fits the turn
 * card, so it changes once, when a part takes its room at the start of its fade in or gives it back at the end of its
 * fade out. No settled frame shows a transition, so the clock is held and each assertion picks its frame. Laid out on
 * the head unit (853×512 dp), the geometry the readout was measured on.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class SpeedReadoutMotionTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private var route: RouteProgress? by mutableStateOf(null)

    // Every size the readout reports, in order, as the dashboard's onSizeChanged receives them.
    private val reported = mutableListOf<IntSize>()
    private var clears = 0
    private var expands = 0

    // Settle with the clock running, then hold it so each assertion picks its frame.
    private fun setReadout(motionTier: MotionTier = MotionTier.STANDARD) {
        rule.setContent {
            FemtoTheme(motionTier = motionTier) {
                SpeedOverlay(
                    location = null,
                    address = fakeAddress(),
                    tripState = fakeTripState(),
                    speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                    is24Hour = true,
                    onReset = {},
                    motionTier = motionTier,
                    onExpand = { expands++ },
                    route = route,
                    onClearRoute = { clears++ },
                    clock = DashboardFixtures.fixedClock,
                    modifier = Modifier.onSizeChanged { reported += it },
                )
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    // Commit a test-thread write and run the frames that recompose on it and start the transition.
    private fun commit(change: () -> Unit) {
        change()
        Snapshot.sendApplyNotifications()
        repeat(COMMIT_FRAMES) { rule.mainClock.advanceTimeByFrame() }
    }

    private fun finishTransitions() = rule.mainClock.advanceTimeBy(TRANSITION_BOUND_MS)

    private fun endIdle() {
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    private fun count(matcher: SemanticsMatcher) =
        rule
            .onAllNodes(matcher, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .size

    private val clearButton get() = hasContentDescription(context.getString(R.string.speed_route_clear))

    // One frame of a transition: whether the part is composed, and the size the readout last reported.
    private data class Frame(
        val composed: Boolean,
        val size: IntSize,
    )

    // Write [change] and record every frame until the transition is surely over.
    private fun framesOf(
        composed: () -> Boolean,
        change: () -> Unit,
    ): List<Frame> {
        change()
        Snapshot.sendApplyNotifications()
        return List((TRANSITION_BOUND_MS / FRAME_MS).toInt()) {
            rule.mainClock.advanceTimeByFrame()
            Frame(composed(), reported.last())
        }
    }

    // The readout's size follows the part's room alone: [withPart] on every frame it is composed, [withoutPart] on
    // every other, so the size changes once, on the frame the part comes or goes, and never during its fade.
    private fun assertSizeFollowsRoom(
        frames: List<Frame>,
        withPart: IntSize,
        withoutPart: IntSize,
    ) {
        assertNotEquals(withPart, withoutPart, "the part takes no room, so the size proves nothing")
        assertEquals(frames.map { if (it.composed) withPart else withoutPart }, frames.map { it.size })
    }

    @Test
    fun `an arriving route group takes its room at once and keeps the readout's size through its fade`() {
        setReadout()
        val withoutRoute = reported.last()
        val reportsBefore = reported.size

        val frames = framesOf({ count(clearButton) == 1 }) { route = ROUTE }

        assertTrue(
            frames.drop(COMMIT_FRAMES).all { it.composed },
            "the route group is missing on a frame of its fade in",
        )
        assertSizeFollowsRoom(frames, withPart = frames.last().size, withoutPart = withoutRoute)
        assertEquals(1, reported.size - reportsBefore)
    }

    @Test
    fun `a leaving route group keeps its room and its last route through its fade, then gives the room back`() {
        route = ROUTE
        setReadout()
        val withRoute = reported.last()
        val reportsBefore = reported.size

        val frames = framesOf({ count(clearButton) == 1 && count(hasText(ROUTE_DISTANCE)) == 1 }) { route = null }

        assertTrue(frames.takeWhile { it.composed }.size >= MIN_FADE_FRAMES, "the route group left without a fade")
        assertTrue(frames.dropWhile { it.composed }.none { it.composed }, "the route group came back")
        assertSizeFollowsRoom(frames, withPart = withRoute, withoutPart = frames.last().size)
        assertEquals(1, reported.size - reportsBefore)
    }

    @Test
    fun `with motion off the route group comes and goes at once`() {
        setReadout(MotionTier.OFF)

        commit { route = ROUTE }
        val arrived = count(clearButton)
        commit { route = null }

        assertEquals(1 to 0, arrived to count(clearButton))
    }

    // The route was cleared, and the group that is fading out still shows the clear button: a tap on it must neither
    // clear again nor fall through to the readout's own tap.
    @Test
    fun `a tap on the leaving route group's clear button does nothing`() {
        route = ROUTE
        setReadout()

        commit { route = null }
        rule.onNode(clearButton, useUnmergedTree = true).performClick()
        val midExit = clears to expands
        endIdle()

        assertEquals(0 to 0, midExit)
    }

    private companion object {
        // 12.4 km left, which the row shows in whole kilometres.
        val ROUTE = RouteProgress(remainingMeters = 12_400.0, remainingSeconds = 1_080.0)
        const val ROUTE_DISTANCE = "12"

        const val COMMIT_FRAMES = 2

        // The test clock's frame.
        const val FRAME_MS = 16L

        // Frames a leaving part must stay composed for its fade to be seen at all.
        const val MIN_FADE_FRAMES = 3

        // Longer than any transition Motion gives.
        const val TRANSITION_BOUND_MS = 2_000L
    }
}
