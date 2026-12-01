package io.github.seijikohara.femto.ui.home.components

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.dock.DockNavId
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.fakeSystemStatus
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * The dashboard dock's edit mode: a long press on a nav button enters it, a tile's × badge hides the button, a drag
 * commits the new order, and the floating toolbar's Reset restores the dock. The drag detector exists only while
 * editing, so the drag is its own gesture after the long press has been released.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class DashboardDockEditTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val appsLabel = context.getString(R.string.nav_apps)
    private val hideLabel = context.getString(R.string.dock_hide)

    // The normal bar's Apps button takes a tap; the edit strip's Apps tile is an icon under its hide badge.
    private val normalApps = hasContentDescription(appsLabel) and hasClickAction()
    private val stripApps = hasContentDescription(appsLabel) and !hasClickAction()

    // Every action the dock dispatched, in order.
    private val actions = mutableListOf<HomeAction>()

    private fun setDock() {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    systemStatus = fakeSystemStatus(),
                    onAction = { actions += it },
                )
            }
        }
        rule.waitForIdle()
    }

    private fun enterEditMode() {
        rule.onNode(normalApps, useUnmergedTree = true).performTouchInput { longClick() }
        rule.waitForIdle()
    }

    @Test
    fun long_press_enters_edit_mode() {
        setDock()

        enterEditMode()

        rule.onAllNodesWithContentDescription(hideLabel).assertCountEquals(DockNavId.entries.size)
        rule.onNodeWithText(context.getString(R.string.settings_reset_dock)).assertExists()
        rule.onNodeWithText(context.getString(R.string.edit_done)).assertExists()
    }

    @Test
    fun the_hide_badge_dispatches_hide_dock_nav() {
        setDock()
        enterEditMode()

        // The badges follow the tiles' order, so the badge at Apps' index is Apps'.
        rule
            .onAllNodesWithContentDescription(hideLabel)[DockNavId.entries.indexOf(DockNavId.APPS)]
            .performClickAndSettle(rule)

        assertEquals(listOf<HomeAction>(HomeAction.HideDockNav(DockNavId.APPS)), actions)
    }

    @Test
    fun dragging_a_tile_one_step_right_dispatches_set_dock_nav_order() {
        setDock()
        enterEditMode()

        // The strip's pitch: one tap-target tile and the gap of a DockButtonMargin on each side.
        val stepPx = with(rule.density) { (FemtoDimens.MinTouchTarget + FemtoDimens.DockButtonMargin * 2).toPx() }
        rule.onNode(stripApps, useUnmergedTree = true).performTouchInput {
            down(center)
            repeat(DRAG_MOVES) {
                advanceEventTime(DRAG_MOVE_MS)
                moveBy(Offset(stepPx / DRAG_MOVES, 0f))
            }
            up()
        }
        rule.waitForIdle()

        val swapped =
            DockNavId.entries.toMutableList().apply {
                val apps = indexOf(DockNavId.APPS)
                add(apps + 1, removeAt(apps))
            }
        assertEquals(listOf<HomeAction>(HomeAction.SetDockNavOrder(swapped)), actions)
    }

    @Test
    fun the_toolbar_reset_dispatches_reset_dock() {
        setDock()
        enterEditMode()

        rule.onNodeWithText(context.getString(R.string.settings_reset_dock)).performClickAndSettle(rule)

        assertEquals(listOf<HomeAction>(HomeAction.ResetDock), actions)
    }

    private companion object {
        // A drag in small moves, each a frame apart, as a finger moves: one step to the right in total.
        const val DRAG_MOVES = 10
        const val DRAG_MOVE_MS = 16L
    }
}
