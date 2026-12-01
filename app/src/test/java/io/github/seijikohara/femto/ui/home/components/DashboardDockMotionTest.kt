package io.github.seijikohara.femto.ui.home.components

import android.content.Context
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.data.dock.DockNavId
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.fakeSystemStatus
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * The dock's edit strip dissolves with the bar's normal content as edit mode ends, and the update dot fades in and out
 * on the Settings button. No settled frame shows a transition, so the clock is held and each assertion lands
 * mid-transition and after it. With motion off, each switch is immediate. Tapping Done in the edit toolbar ends edit
 * mode, as the user does; the clock runs again before each test ends, so the test ends idle.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class DashboardDockMotionTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settingsLabel = context.getString(R.string.nav_settings)

    private var updateBadge by mutableStateOf(false)

    // The normal bar's Settings button takes a tap; the edit strip's Settings tile is an icon under its hide badge.
    private val normalSettings = hasContentDescription(settingsLabel) and hasClickAction()
    private val stripSettings = hasContentDescription(settingsLabel) and !hasClickAction()

    // Every action the dock dispatched, in order.
    private val actions = mutableListOf<HomeAction>()

    private fun setDock(
        motionTier: MotionTier = MotionTier.STANDARD,
        position: DockPosition = DockPosition.BOTTOM,
        modifier: Modifier = Modifier,
    ) {
        rule.setContent {
            FemtoTheme(motionTier = motionTier) {
                DashboardDock(
                    systemStatus = fakeSystemStatus(),
                    onAction = { actions += it },
                    updateBadge = updateBadge,
                    position = position,
                    modifier = modifier,
                )
            }
        }
        rule.waitForIdle()
    }

    // Long-press into edit mode with the clock running, then hold the clock and tap Done.
    private fun leaveEditMode() {
        rule.onNode(normalSettings, useUnmergedTree = true).performTouchInput { longClick() }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText(context.getString(R.string.edit_done)).performClick()
        Snapshot.sendApplyNotifications()
        repeat(COMMIT_FRAMES) { rule.mainClock.advanceTimeByFrame() }
    }

    private fun commit(change: () -> Unit) {
        rule.mainClock.autoAdvance = false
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

    private fun content() = count(stripSettings) to count(normalSettings)

    private fun badges() = count(hasContentDescription(context.getString(R.string.update_available)))

    @Test
    fun `the edit strip dissolves into the normal bar as edit mode ends`() {
        setDock()

        leaveEditMode()
        val midTransition = content()
        finishTransitions()
        val after = content()
        endIdle()

        assertEquals(listOf(1 to 1, 0 to 1), listOf(midTransition, after))
    }

    @Test
    fun `with motion off the edit strip leaves at once`() {
        setDock(MotionTier.OFF)

        leaveEditMode()
        val after = content()
        endIdle()

        assertEquals(0 to 1, after)
    }

    // On the rail the edit strip centres in the whole rail and the normal column in its slot above the status cluster,
    // so a hide badge of the leaving strip can lie over a gap of the arriving rail: on a rail this tall, over the gap
    // between the nav buttons and the cluster. A tap there must not hide a button.
    @Test
    @Config(qualifiers = "w853dp-h1280dp-mdpi")
    fun `a tap on the leaving strip's hide badge does nothing and the arriving rail takes taps after`() {
        setDock(position = DockPosition.LEFT, modifier = Modifier.height(GAPPED_RAIL_HEIGHT))

        leaveEditMode()
        val badge = uncoveredHideBadge()
        rule.onNode(SemanticsMatcher("uncovered hide badge") { it.id == badge }, useUnmergedTree = true).performClick()
        val midDissolve = actions.toList()
        finishTransitions()
        rule.onNode(normalSettings, useUnmergedTree = true).performClick()
        val after = actions.toList()
        endIdle()

        assertEquals(
            listOf(emptyList<HomeAction>(), listOf(navSpecFor(DockNavId.SETTINGS).action)),
            listOf(midDissolve, after),
        )
    }

    // A hide badge whose centre no tappable node of the arriving rail covers, so the tap can reach only the strip.
    private fun uncoveredHideBadge(): Int {
        val hideLabel = context.getString(R.string.dock_hide)
        val pressable = hasClickAction() or SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)
        val tappable =
            rule
                .onAllNodes(pressable and !hasContentDescription(hideLabel), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .map { it.boundsInRoot }
        return rule
            .onAllNodes(hasContentDescription(hideLabel), useUnmergedTree = true)
            .fetchSemanticsNodes()
            // A tile the strip has no room for is not placed: its badge has no bounds to tap.
            .filter { !it.boundsInRoot.isEmpty }
            .first { badge -> tappable.none { it.contains(badge.boundsInRoot.center) } }
            .id
    }

    @Test
    fun `the update dot fades out and is gone after`() {
        updateBadge = true
        setDock()

        commit { updateBadge = false }
        val midExit = badges()
        finishTransitions()
        val after = badges()
        endIdle()

        assertEquals(listOf(1, 0), listOf(midExit, after))
    }

    @Test
    fun `with motion off the update dot leaves at once`() {
        updateBadge = true
        setDock(MotionTier.OFF)

        commit { updateBadge = false }
        val after = badges()
        endIdle()

        assertEquals(0, after)
    }

    private companion object {
        const val COMMIT_FRAMES = 2

        // Longer than any dissolve or exit Motion gives.
        const val TRANSITION_BOUND_MS = 2_000L

        // A rail that shows the status cluster and centres the strip so that a hide badge lies over the gap between
        // the arriving nav buttons and the cluster (measured: rail heights 748 to 856 dp do).
        val GAPPED_RAIL_HEIGHT = 800.dp
    }
}
