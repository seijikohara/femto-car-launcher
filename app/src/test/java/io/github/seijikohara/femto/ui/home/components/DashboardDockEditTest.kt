package io.github.seijikohara.femto.ui.home.components

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.dock.DockNavId
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.countOf
import io.github.seijikohara.femto.testfixtures.fakeSystemStatus
import io.github.seijikohara.femto.testfixtures.lift
import io.github.seijikohara.femto.testfixtures.overlaps
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.pressAndDrag
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The dashboard dock's edit mode: a long press on a nav button enters it, a tile's × badge hides the button, a drag
 * commits the new order, within a row and across rows (on a side rail, across columns), in a right-to-left layout as
 * in a left-to-right one, with the held tile drawn above the edit actions, Reset dock restores the dock, and Done
 * brings the status cluster back in place of the edit actions, on the bar and the rail alike. The drag detector exists
 * only while editing, so the drag is its own gesture after the long press has been released.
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

    // The edit strip's icon of [id], which sits at the centre of its tile.
    private fun stripIcon(id: DockNavId) =
        rule
            .onNode(
                hasContentDescription(context.getString(navSpecFor(id).labelRes)) and !hasClickAction(),
                useUnmergedTree = true,
            ).getBoundsInRoot()

    // The strip's pitch from one tile to the next in a row, in px: the gap shrinks to fit the dock's width.
    private fun stripPitchPx(): Float =
        with(rule.density) { (stripIcon(DockNavId.MUSIC).left - stripIcon(DockNavId.APPS).left).toPx() }

    // Every action the dock dispatched, in order.
    private val actions = mutableListOf<HomeAction>()

    private fun setDock(
        position: DockPosition = DockPosition.BOTTOM,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                FemtoTheme {
                    DashboardDock(
                        systemStatus = fakeSystemStatus(),
                        onAction = { actions += it },
                        position = position,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    // Drag [from]'s tile onto [to]'s slot, by the distance between their icons on the screen, and expect the drop to
    // move [from] to [to]'s place in the order.
    private fun assertDragOnto(
        from: DockNavId,
        to: DockNavId,
    ) {
        val start = stripIcon(from)
        val end = stripIcon(to)
        val by = with(rule.density) { Offset((end.left - start.left).toPx(), (end.top - start.top).toPx()) }
        val tile = hasContentDescription(context.getString(navSpecFor(from).labelRes)) and !hasClickAction()
        rule.pressAndDrag(tile, by)
        rule.lift(tile)

        val moved =
            DockNavId.entries.toMutableList().apply {
                add(DockNavId.entries.indexOf(to), removeAt(indexOf(from)))
            }
        assertEquals(listOf<HomeAction>(HomeAction.SetDockNavOrder(moved)), actions)
    }

    // The tile in the same row as [id]'s, in the next column of tiles on the screen.
    private fun tileBeside(id: DockNavId): DockNavId? {
        val start = stripIcon(id)
        return DockNavId.entries.firstOrNull { other ->
            stripIcon(other).let { it.top == start.top && it.left != start.left }
        }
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

        rule.pressAndDrag(stripApps, Offset(stripPitchPx(), 0f))
        rule.lift(stripApps)

        val swapped =
            DockNavId.entries.toMutableList().apply {
                val apps = indexOf(DockNavId.APPS)
                add(apps + 1, removeAt(apps))
            }
        assertEquals(listOf<HomeAction>(HomeAction.SetDockNavOrder(swapped)), actions)
    }

    @Test
    fun a_second_drag_of_a_dropped_tile_moves_the_neighbour_it_crosses() {
        // The dock fed back its own committed order, as the dashboard does, so a drop re-seeds the strip.
        rule.setContent {
            FemtoTheme {
                var dockConfig by remember { mutableStateOf(DockConfig()) }
                DashboardDock(
                    systemStatus = fakeSystemStatus(),
                    onAction = { action ->
                        if (action is HomeAction.SetDockNavOrder) dockConfig = dockConfig.copy(navOrder = action.order)
                    },
                    dockConfig = dockConfig,
                )
            }
        }
        rule.waitForIdle()
        enterEditMode()
        val stepPx = stripPitchPx()
        rule.pressAndDrag(stripApps, Offset(stepPx, 0f))
        rule.lift(stripApps)
        val navigationLeft = { stripIcon(DockNavId.NAVIGATION).left }
        val before = navigationLeft()

        // Apps now sits just before Navigation: crossing half a slot swaps the two while the finger is down.
        rule.pressAndDrag(stripApps, Offset(stepPx * 0.75f, 0f))
        val moved = before - navigationLeft()
        rule.lift(stripApps)

        assertEquals(with(rule.density) { stepPx.toDp() }, moved)
    }

    @Test
    fun reset_dock_dispatches_reset_dock() {
        setDock()
        enterEditMode()

        rule.onNodeWithText(context.getString(R.string.settings_reset_dock)).performClickAndSettle(rule)

        assertEquals(listOf<HomeAction>(HomeAction.ResetDock), actions)
    }

    @Test
    fun the_edit_actions_take_the_status_cluster_place_until_done() = assertStatusClusterReturns(DockPosition.BOTTOM)

    // The head unit's rail is too short to keep its status cluster at rest; a phone's in portrait keeps it.
    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun on_a_rail_the_edit_actions_take_the_status_cluster_place_until_done() =
        assertStatusClusterReturns(DockPosition.LEFT)

    // Done is labelled on the head unit's bar and an icon named Done on its rail.
    private fun assertStatusClusterReturns(position: DockPosition) {
        setDock(position)
        val wifi = hasContentDescription(context.getString(R.string.status_wifi_connected))
        val done = context.getString(R.string.edit_done)

        enterEditMode()
        val editing = rule.countOf(wifi)
        rule.onNode((hasText(done) or hasContentDescription(done)) and hasClickAction()).performClickAndSettle(rule)
        val after = rule.countOf(wifi)

        assertEquals(0 to 1, editing to after)
    }

    // The head unit's rail has no room for the seven tiles in one column, so they wrap into a second.
    @Test
    fun on_a_rail_dragging_a_tile_across_a_column_moves_it_to_the_slot_beside() =
        assertRailDragAcrossColumns(LayoutDirection.Ltr)

    // Right to left, the left rail sits at the screen's right edge and its second column lies to the left of the first.
    @Test
    fun right_to_left_on_a_rail_dragging_a_tile_across_a_column_moves_it_to_the_slot_beside() =
        assertRailDragAcrossColumns(LayoutDirection.Rtl)

    private fun assertRailDragAcrossColumns(layoutDirection: LayoutDirection) {
        setDock(DockPosition.LEFT, layoutDirection)
        enterEditMode()
        val first = DockNavId.entries.first()
        val beside = tileBeside(first)
        assertNotNull(beside, "no tile beside $first: the tiles do not wrap into columns")

        assertDragOnto(first, beside)
    }

    // A phone in portrait has no room for the seven tiles in one row, so they wrap.
    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun dragging_a_tile_down_a_row_moves_it_to_the_slot_below() {
        setDock()
        enterEditMode()
        val apps = stripIcon(DockNavId.APPS)
        val below =
            DockNavId.entries.firstOrNull { id ->
                stripIcon(id).let { it.left == apps.left && it.top > apps.top }
            }
        assertNotNull(below, "no tile below Apps: the tiles do not wrap")

        assertDragOnto(DockNavId.APPS, below)
    }

    // Right to left, the next slot in the row lies to the left on the screen: a drag from the first slot to the one
    // below its neighbour crosses a column and a row.
    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun right_to_left_dragging_a_tile_down_and_across_moves_it_to_the_slot_below_its_neighbour() {
        setDock(layoutDirection = LayoutDirection.Rtl)
        enterEditMode()
        val first = DockNavId.entries[0]
        val neighbour = stripIcon(DockNavId.entries[1])
        val below =
            DockNavId.entries.firstOrNull { id ->
                stripIcon(id).let { it.left == neighbour.left && it.top > neighbour.top }
            }
        assertNotNull(below, "no tile below ${DockNavId.entries[1]}: the tiles do not wrap")

        assertDragOnto(first, below)
    }

    // Right to left, the head unit's one row runs from the right: the next slot lies to the left on the screen.
    @Test
    fun right_to_left_dragging_a_tile_one_step_toward_the_row_end_moves_it_to_the_next_slot() {
        setDock(layoutDirection = LayoutDirection.Rtl)
        enterEditMode()

        assertDragOnto(DockNavId.APPS, DockNavId.MUSIC)
    }

    // The last tile dragged past the last slot follows the finger over Reset dock: the tile's hide badge, an opaque
    // disc, keeps its own colour there instead of hiding under the chip.
    @Test
    fun a_tile_dragged_over_the_edit_actions_draws_above_them() {
        setDock()
        enterEditMode()
        val last = DockNavId.entries.last()
        val badge = { rule.onAllNodesWithContentDescription(hideLabel)[DockNavId.entries.lastIndex].getBoundsInRoot() }
        val reset =
            rule
                .onNode(hasText(context.getString(R.string.settings_reset_dock)) and hasClickAction())
                .getBoundsInRoot()
        val restColour = discColour(badge())
        val start = stripIcon(last)
        val by =
            with(rule.density) {
                Offset(
                    (reset.left + reset.right - start.left - start.right).toPx() / 2,
                    (reset.top + reset.bottom - start.top - start.bottom).toPx() / 2,
                )
            }
        val tile = hasContentDescription(context.getString(navSpecFor(last).labelRes)) and !hasClickAction()

        rule.pressAndDrag(tile, by)
        val held = badge()
        val heldColour = discColour(held)
        rule.lift(tile)

        assertTrue(held.overlaps(reset), "the badge $held never reached Reset dock $reset")
        assertEquals(restColour, heldColour)
    }

    // The screen's colour inside [badge]'s disc, left of its × glyph, as ARGB hex.
    private fun discColour(badge: DpRect): String {
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        return with(rule.density) {
            bitmap
                .getPixel(
                    (badge.left + badge.width * 0.2f).roundToPx(),
                    ((badge.top + badge.bottom) / 2).roundToPx(),
                ).toUInt()
                .toString(radix = 16)
        }
    }
}
