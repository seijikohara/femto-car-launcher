package io.github.seijikohara.femto.ui.home

import android.content.Context
import android.location.Location
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getAlignmentLinePosition
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.data.geocoding.ShortAddress
import io.github.seijikohara.femto.data.routing.RerouteStatus
import io.github.seijikohara.femto.data.routing.RouteProgress
import io.github.seijikohara.femto.data.routing.RouteRowTime
import io.github.seijikohara.femto.testfixtures.COMMIT_FRAMES
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.TEST_FRAME_MS
import io.github.seijikohara.femto.testfixtures.TRANSITION_BOUND_MS
import io.github.seijikohara.femto.testfixtures.commit
import io.github.seijikohara.femto.testfixtures.countOf
import io.github.seijikohara.femto.testfixtures.endIdle
import io.github.seijikohara.femto.testfixtures.fakeAddress
import io.github.seijikohara.femto.testfixtures.fakeTripState
import io.github.seijikohara.femto.testfixtures.finishTransitions
import io.github.seijikohara.femto.testfixtures.settleAndHoldClock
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
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class SpeedReadoutMotionTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private var route: RouteProgress? by mutableStateOf(null)
    private var reroute by mutableStateOf(RerouteStatus.NONE)
    private var routeTime by mutableStateOf(RouteRowTime.ARRIVAL)
    private var location: Location? by mutableStateOf(null)
    private var address: ShortAddress? by mutableStateOf(ADDRESS)
    private var startedAtEpochMs: Long? by mutableStateOf(null)

    // Every size the readout reports, in order, as the dashboard's onSizeChanged receives them.
    private val reported = mutableListOf<IntSize>()
    private var clears = 0
    private var expands = 0

    private fun setReadout(motionTier: MotionTier = MotionTier.STANDARD) {
        rule.setContent {
            FemtoTheme(motionTier = motionTier) {
                SpeedOverlay(
                    location = location,
                    address = address,
                    tripState = fakeTripState(startedAtEpochMs = startedAtEpochMs),
                    speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                    is24Hour = true,
                    onReset = {},
                    onExpand = { expands++ },
                    route = route,
                    reroute = reroute,
                    onClearRoute = { clears++ },
                    clock = DashboardFixtures.fixedClock,
                    routeTime = routeTime,
                    modifier = Modifier.onSizeChanged { reported += it },
                )
            }
        }
        rule.settleAndHoldClock()
    }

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
        return List((TRANSITION_BOUND_MS / TEST_FRAME_MS).toInt()) {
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

        val frames = framesOf({ rule.countOf(clearButton) == 1 }) { route = ROUTE }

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

        val frames =
            framesOf({ rule.countOf(clearButton) == 1 && rule.countOf(hasText(ROUTE_DISTANCE)) == 1 }) {
                route =
                    null
            }

        assertTrue(frames.takeWhile { it.composed }.size >= MIN_FADE_FRAMES, "the route group left without a fade")
        assertTrue(frames.dropWhile { it.composed }.none { it.composed }, "the route group came back")
        assertSizeFollowsRoom(frames, withPart = withRoute, withoutPart = frames.last().size)
        assertEquals(1, reported.size - reportsBefore)
    }

    @Test
    fun `with motion off the route group comes and goes at once`() {
        setReadout(MotionTier.OFF)

        rule.commit { route = ROUTE }
        val arrived = rule.countOf(clearButton)
        rule.commit { route = null }

        assertEquals(1 to 0, arrived to rule.countOf(clearButton))
    }

    // The route was cleared, and the group that is fading out still shows the clear button: a tap on it must neither
    // clear again nor fall through to the readout's own tap.
    @Test
    fun `a tap on the leaving route group's clear button does nothing`() {
        route = ROUTE
        setReadout()

        rule.commit { route = null }
        rule.onNode(clearButton, useUnmergedTree = true).performClick()
        val midExit = clears to expands
        rule.endIdle()

        assertEquals(0 to 0, midExit)
    }

    // The clear button's tap target overhangs the route group into the card's padding, so a tap at the target's bottom
    // edge lies outside the leaving group's bounds, where a guard that watched only its own bounds would not see it.
    @Test
    fun `a tap on the overhang of the leaving route group's clear button does nothing`() {
        route = ROUTE
        setReadout()

        rule.commit { route = null }
        rule.onNode(clearButton).performTouchInput { click(bottomCenter) }
        val midExit = clears to expands
        rule.endIdle()

        assertEquals(0 to 0, midExit)
    }

    // How many nodes show each of [texts] on every frame of the route group's fade out, from the frame after [change]
    // to the last one the group is composed on.
    private fun leavingRouteFrames(
        vararg texts: String,
        change: () -> Unit,
    ): List<List<Int>> {
        change()
        Snapshot.sendApplyNotifications()
        return generateSequence {
            rule.mainClock.advanceTimeByFrame()
            texts.map { rule.countOf(hasText(it)) }.takeIf { rule.countOf(clearButton) == 1 }
        }.take((TRANSITION_BOUND_MS / TEST_FRAME_MS).toInt()).toList()
    }

    // The leaving row shows [shown] alone on every frame of its fade: the arrival time, which the row's defaults would
    // put in its place, never dissolves in.
    private fun assertLeavingRowKeeps(
        shown: String,
        change: () -> Unit,
    ) {
        val frames = leavingRouteFrames(shown, ROUTE_ARRIVAL, change = change)
        assertTrue(frames.size >= MIN_FADE_FRAMES, "the route group left without a fade")
        assertEquals(List(frames.size) { listOf(1, 0) }, frames)
    }

    // The dashboard hands the readout the default time setting and reroute status in the frame the route ends, as the
    // two changes below do.
    @Test
    fun `a leaving route group keeps showing the time left through its fade`() {
        route = ROUTE
        routeTime = RouteRowTime.REMAINING
        setReadout()

        assertLeavingRowKeeps(ROUTE_REMAINING) {
            route = null
            routeTime = RouteRowTime.ARRIVAL
        }
    }

    @Test
    fun `a leaving route group keeps showing its reroute status through its fade`() {
        route = ROUTE
        reroute = RerouteStatus.REROUTING
        setReadout()

        assertLeavingRowKeeps(context.getString(R.string.speed_route_rerouting)) {
            route = null
            reroute = RerouteStatus.NONE
        }
    }

    // Where [text]'s first baseline lies in the root, once per node that shows it.
    private fun baselines(text: String): List<Dp> =
        rule.onAllNodes(hasText(text), useUnmergedTree = true).let { nodes ->
            List(nodes.fetchSemanticsNodes().size) { index ->
                nodes[index].getUnclippedBoundsInRoot().top + nodes[index].getAlignmentLinePosition(FirstBaseline)
            }
        }

    @Test
    fun `the route row's distance and time dissolve as they change`() {
        route = ROUTE
        setReadout()
        val texts = listOf(ROUTE_DISTANCE, ROUTE_ARRIVAL, NEXT_DISTANCE, NEXT_ARRIVAL)

        rule.commit { route = NEXT_ROUTE }
        val midDissolve = texts.map { rule.countOf(hasText(it)) }
        rule.finishTransitions()

        assertEquals(
            listOf(listOf(1, 1, 1, 1), listOf(0, 0, 1, 1)),
            listOf(
                midDissolve,
                texts.map {
                    rule.countOf(hasText(it))
                },
            ),
        )
    }

    @Test
    fun `a reroute's status dissolves in over the time it replaces`() {
        route = ROUTE
        setReadout()
        val rerouting = context.getString(R.string.speed_route_rerouting)

        rule.commit { reroute = RerouteStatus.REROUTING }
        val midDissolve = rule.countOf(hasText(ROUTE_ARRIVAL)) to rule.countOf(hasText(rerouting))
        rule.finishTransitions()

        assertEquals(
            listOf(1 to 1, 0 to 1),
            listOf(
                midDissolve,
                rule.countOf(hasText(ROUTE_ARRIVAL)) to rule.countOf(hasText(rerouting)),
            ),
        )
    }

    @Test
    fun `with motion off the route row's texts change at once`() {
        route = ROUTE
        setReadout(MotionTier.OFF)

        rule.commit { route = NEXT_ROUTE }

        assertEquals(
            listOf(0, 0, 1, 1),
            listOf(ROUTE_DISTANCE, ROUTE_ARRIVAL, NEXT_DISTANCE, NEXT_ARRIVAL).map { rule.countOf(hasText(it)) },
        )
    }

    // Mid-dissolve, both layers of each text sit on the baseline the settled text has, and the readout reports no new
    // size: a dissolve changes no line box.
    @Test
    fun `the route row's texts keep their baselines and the readout its size through a dissolve`() {
        route = ROUTE
        setReadout()
        val distance = baselines(ROUTE_DISTANCE).single()
        val arrival = baselines(ROUTE_ARRIVAL).single()
        val reportsBefore = reported.size

        rule.commit { route = NEXT_ROUTE }
        val midDissolve = baselines(ROUTE_DISTANCE) + baselines(NEXT_DISTANCE) to
            baselines(ROUTE_ARRIVAL) + baselines(NEXT_ARRIVAL)
        rule.finishTransitions()
        val settled = baselines(NEXT_DISTANCE) to baselines(NEXT_ARRIVAL)

        assertEquals(
            listOf(listOf(distance, distance) to listOf(arrival, arrival), listOf(distance) to listOf(arrival), 0),
            listOf(midDissolve, settled, reported.size - reportsBefore),
        )
    }

    @Test
    fun `the address dissolves to a new place`() {
        setReadout()
        val places = listOf(ADDRESS.displayString(), NEXT_ADDRESS.displayString())

        rule.commit { address = NEXT_ADDRESS }
        val midDissolve = places.map { rule.countOf(hasText(it)) }
        rule.finishTransitions()

        assertEquals(listOf(listOf(1, 1), listOf(0, 1)), listOf(midDissolve, places.map { rule.countOf(hasText(it)) }))
    }

    // A fix shows the speed, so the address placeholder is the only dash on the readout.
    @Test
    fun `the address dissolves in over its placeholder`() {
        location = Location("test")
        address = null
        setReadout()

        rule.commit { address = ADDRESS }
        val midDissolve = rule.countOf(hasText(NO_ADDRESS)) to rule.countOf(hasText(ADDRESS.displayString()))
        rule.finishTransitions()

        assertEquals(
            listOf(1 to 1, 0 to 1),
            listOf(
                midDissolve,
                rule.countOf(hasText(NO_ADDRESS)) to rule.countOf(hasText(ADDRESS.displayString())),
            ),
        )
    }

    @Test
    fun `with motion off the address changes at once`() {
        setReadout(MotionTier.OFF)

        rule.commit { address = NEXT_ADDRESS }

        assertEquals(
            0 to 1,
            rule.countOf(hasText(ADDRESS.displayString())) to rule.countOf(hasText(NEXT_ADDRESS.displayString())),
        )
    }

    @Test
    fun `the address keeps its baseline and the readout its size through a dissolve`() {
        setReadout()
        val baseline = baselines(ADDRESS.displayString()).single()
        val reportsBefore = reported.size

        rule.commit { address = NEXT_ADDRESS }
        val midDissolve = baselines(ADDRESS.displayString()) + baselines(NEXT_ADDRESS.displayString())
        rule.finishTransitions()

        assertEquals(
            listOf(listOf(baseline, baseline), listOf(baseline), 0),
            listOf(midDissolve, baselines(NEXT_ADDRESS.displayString()), reported.size - reportsBefore),
        )
    }

    private val altitude get() = context.getString(R.string.speed_altitude, ALTITUDE_M)

    private fun fixWithAltitude() = Location("test").apply { altitude = ALTITUDE_M.toDouble() }

    // The altitude sits in the address row, which the readout's height already holds, so it moves no size at all.
    @Test
    fun `an arriving altitude fades in at once in place and moves no size`() {
        location = Location("test")
        setReadout()
        val reportsBefore = reported.size

        val frames = framesOf({ rule.countOf(hasText(altitude)) == 1 }) { location = fixWithAltitude() }

        assertEquals(true to 0, frames.drop(COMMIT_FRAMES).all { it.composed } to reported.size - reportsBefore)
    }

    @Test
    fun `a leaving altitude keeps showing its last value through its fade and moves no size`() {
        location = fixWithAltitude()
        setReadout()
        val reportsBefore = reported.size

        val frames = framesOf({ rule.countOf(hasText(altitude)) == 1 }) { location = Location("test") }

        assertTrue(frames.takeWhile { it.composed }.size >= MIN_FADE_FRAMES, "the altitude left without a fade")
        assertEquals(false to 0, frames.last().composed to reported.size - reportsBefore)
    }

    @Test
    fun `with motion off the altitude comes and goes at once`() {
        location = Location("test")
        setReadout(MotionTier.OFF)

        rule.commit { location = fixWithAltitude() }
        val arrived = rule.countOf(hasText(altitude))
        rule.commit { location = Location("test") }

        assertEquals(1 to 0, arrived to rule.countOf(hasText(altitude)))
    }

    private val sinceLabel get() = hasText(context.getString(R.string.speed_trip_since_label))

    // The cell widens the readout, which centres on the vehicle marker: its room comes at the start of its fade in.
    @Test
    fun `an arriving since cell takes its room at once and keeps the readout's size through its fade`() {
        setReadout()
        val withoutSince = reported.last()
        val reportsBefore = reported.size

        val frames = framesOf({ rule.countOf(sinceLabel) == 1 }) { startedAtEpochMs = TRIP_START_MS }

        assertTrue(
            frames.drop(COMMIT_FRAMES).all { it.composed },
            "the since cell is missing on a frame of its fade in",
        )
        assertSizeFollowsRoom(frames, withPart = frames.last().size, withoutPart = withoutSince)
        assertEquals(1, reported.size - reportsBefore)
    }

    @Test
    fun `a leaving since cell keeps its room through its fade, then gives it back`() {
        startedAtEpochMs = TRIP_START_MS
        setReadout()
        val withSince = reported.last()
        val reportsBefore = reported.size

        val frames = framesOf({ rule.countOf(sinceLabel) == 1 }) { startedAtEpochMs = null }

        assertTrue(frames.takeWhile { it.composed }.size >= MIN_FADE_FRAMES, "the since cell left without a fade")
        assertTrue(frames.dropWhile { it.composed }.none { it.composed }, "the since cell came back")
        assertSizeFollowsRoom(frames, withPart = withSince, withoutPart = frames.last().size)
        assertEquals(1, reported.size - reportsBefore)
    }

    @Test
    fun `with motion off the since cell comes and goes at once`() {
        setReadout(MotionTier.OFF)

        rule.commit { startedAtEpochMs = TRIP_START_MS }
        val arrived = rule.countOf(sinceLabel)
        rule.commit { startedAtEpochMs = null }

        assertEquals(1 to 0, arrived to rule.countOf(sinceLabel))
    }

    private companion object {
        const val ALTITUDE_M = 42

        // The fixed clock's 10:00 on the trip's day.
        const val TRIP_START_MS = 1_777_629_600_000L

        val ADDRESS = fakeAddress()
        val NEXT_ADDRESS = fakeAddress(locality = "Minato-ku")
        const val NO_ADDRESS = "—"

        // 12.4 km and 18 minutes left, which the row shows in whole kilometres and the fixed clock turns into a 10:26
        // arrival; then a kilometre and a minute less.
        val ROUTE = RouteProgress(remainingMeters = 12_400.0, remainingSeconds = 1_080.0)
        const val ROUTE_DISTANCE = "12"
        const val ROUTE_ARRIVAL = "ETA 10:26"
        const val ROUTE_REMAINING = "18 min"
        val NEXT_ROUTE = RouteProgress(remainingMeters = 11_400.0, remainingSeconds = 1_020.0)
        const val NEXT_DISTANCE = "11"
        const val NEXT_ARRIVAL = "ETA 10:25"

        // Frames a leaving part must stay composed for its fade to be seen at all.
        const val MIN_FADE_FRAMES = 3
    }
}
