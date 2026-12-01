package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.fakeVideoUiState
import io.github.seijikohara.femto.ui.home.components.DashboardScaffold
import io.github.seijikohara.femto.ui.home.components.DashboardTags
import io.github.seijikohara.femto.ui.home.components.GlassConfig
import io.github.seijikohara.femto.ui.home.components.MapConfig
import io.github.seijikohara.femto.ui.home.components.PanelVisibility
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.video.VideoUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * The route overlays and the map controls come and go through Motion.Presence: a leaving turn card or route choice card
 * stays composed through its exit, still drawing its last state, and the video window the turn card hid fades in while
 * the card fades out; the compass and the control column fade out with the fix. No settled frame shows a transition,
 * so the clock is held and each assertion lands mid-exit and after it. With motion off, each leaves at once. The
 * mainstream geometry shows the full turn card in the top row, where it hides the video window (TurnCardLayoutTest).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
class DashboardPresenceTest {
    @get:Rule
    val rule = createComposeRule()

    private var uiState by mutableStateOf(DashboardFixtures.routeTurnState)
    private var video by mutableStateOf(VideoUiState.Off)

    // Settle with the clock running, then hold it so each assertion picks its frame.
    private fun setDashboard(motionTier: MotionTier = MotionTier.STANDARD) {
        rule.setContent {
            FemtoTheme(motionTier = motionTier) {
                DashboardScaffold(
                    uiState = uiState,
                    is24Hour = true,
                    showClockSeconds = true,
                    speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                    temperatureUnit = TemperatureUnit.CELSIUS,
                    mapConfig = MapConfig(),
                    panels = PanelVisibility(),
                    glassConfig = GlassConfig(),
                    onAction = {},
                    modifier = Modifier.fillMaxSize(),
                    clock = DashboardFixtures.fixedClock,
                    mapSurface = { _, _ -> Box(Modifier.fillMaxSize()) },
                    video = video,
                )
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    // Commit a test-thread write and run the frames that recompose on it and start the exit: far shorter than any exit
    // of a tier that animates.
    private fun commit(change: () -> Unit) {
        change()
        Snapshot.sendApplyNotifications()
        repeat(COMMIT_FRAMES) { rule.mainClock.advanceTimeByFrame() }
    }

    private fun finishTransitions() = rule.mainClock.advanceTimeBy(TRANSITION_BOUND_MS)

    private fun count(tag: String) =
        rule
            .onAllNodes(hasTestTag(tag), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .size

    private fun countIn(
        tag: String,
        text: String,
    ) = rule
        .onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .size

    private fun mapControls() = count(DashboardTags.COMPASS) to count(DashboardTags.MAP_CONTROLS)

    private fun withoutTurnCard(state: HomeUiState) = state.copy(activeRoute = state.activeRoute?.copy(turnCard = null))

    @Test
    fun `a leaving turn card still shows its last text mid-exit and is gone after it`() {
        setDashboard()

        commit { uiState = withoutTurnCard(uiState) }
        val midExit = count(DashboardTags.TURN_CARD) to countIn(DashboardTags.TURN_CARD, TURN_TEXT)
        finishTransitions()
        val after = count(DashboardTags.TURN_CARD) to countIn(DashboardTags.TURN_CARD, TURN_TEXT)

        assertEquals(listOf(1 to 1, 0 to 0), listOf(midExit, after))
    }

    @Test
    fun `a leaving route choice card still shows its routes mid-exit and is gone after it`() {
        uiState = DashboardFixtures.routeChoiceState
        setDashboard()

        commit { uiState = uiState.copy(activeRoute = uiState.activeRoute?.copy(choice = null)) }
        val midExit = count(DashboardTags.ROUTE_CHOICE) to countIn(DashboardTags.ROUTE_CHOICE, FIRST_ROUTE)
        finishTransitions()
        val after = count(DashboardTags.ROUTE_CHOICE) to countIn(DashboardTags.ROUTE_CHOICE, FIRST_ROUTE)

        assertEquals(listOf(1 to 1, 0 to 0), listOf(midExit, after))
    }

    // The window the card hid fades in while the card fades out: both composed, then the window alone.
    @Test
    fun `the hidden video window comes back while the leaving turn card fades out`() {
        video = fakeVideoUiState()
        setDashboard()
        val before = count(DashboardTags.TURN_CARD) to count(DashboardTags.VIDEO_WINDOW)

        commit { uiState = withoutTurnCard(uiState) }
        val midTransition = count(DashboardTags.TURN_CARD) to count(DashboardTags.VIDEO_WINDOW)
        finishTransitions()

        assertEquals(
            listOf(1 to 0, 1 to 1, 0 to 1),
            listOf(before, midTransition, count(DashboardTags.TURN_CARD) to count(DashboardTags.VIDEO_WINDOW)),
        )
    }

    // Closing turns the window off and empties the file in one step: the leaving window keeps what it showed.
    @Test
    fun `a closed video window fades out showing what it showed, not the pick prompt`() {
        uiState = DashboardFixtures.state
        video = fakeVideoUiState(playing = true)
        setDashboard()

        commit { video = VideoUiState.Off }
        val midExit = count(DashboardTags.VIDEO_WINDOW) to countIn(DashboardTags.VIDEO_WINDOW, PICK_PROMPT)
        finishTransitions()

        assertEquals(listOf(1 to 0, 0), listOf(midExit, count(DashboardTags.VIDEO_WINDOW)))
    }

    @Test
    fun `with motion off a leaving turn card is gone at once`() {
        setDashboard(MotionTier.OFF)

        commit { uiState = withoutTurnCard(uiState) }

        assertEquals(0, count(DashboardTags.TURN_CARD))
    }

    @Test
    fun `with motion off a leaving route choice card is gone at once`() {
        uiState = DashboardFixtures.routeChoiceState
        setDashboard(MotionTier.OFF)

        commit { uiState = uiState.copy(activeRoute = uiState.activeRoute?.copy(choice = null)) }

        assertEquals(0, count(DashboardTags.ROUTE_CHOICE))
    }

    @Test
    fun `with motion off a closed video window is gone at once`() {
        uiState = DashboardFixtures.state
        video = fakeVideoUiState()
        setDashboard(MotionTier.OFF)
        val before = count(DashboardTags.VIDEO_WINDOW)

        commit { video = VideoUiState.Off }

        assertEquals(1 to 0, before to count(DashboardTags.VIDEO_WINDOW))
    }

    // The compass and the control column come and go with the fix: a fix that drops away fades them out.
    @Test
    fun `the compass and the map controls fade out when the fix goes and are gone after`() {
        uiState = DashboardFixtures.state
        setDashboard()

        commit { uiState = uiState.copy(location = null) }
        val midExit = mapControls()
        finishTransitions()

        assertEquals(listOf(1 to 1, 0 to 0), listOf(midExit, mapControls()))
    }

    @Test
    fun `with motion off the compass and the map controls leave with the fix at once`() {
        uiState = DashboardFixtures.state
        setDashboard(MotionTier.OFF)

        commit { uiState = uiState.copy(location = null) }

        assertEquals(0 to 0, mapControls())
    }

    private companion object {
        // TurnCardFixtures.turn's line of text, and the choice card's first tile.
        const val TURN_TEXT = "Turn left"
        const val FIRST_ROUTE = "Route 1"
        const val PICK_PROMPT = "Pick a video"

        const val COMMIT_FRAMES = 2

        // Longer than any exit Motion.panelExit gives.
        const val TRANSITION_BOUND_MS = 2_000L
    }
}
