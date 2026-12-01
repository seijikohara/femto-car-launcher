package io.github.seijikohara.femto.ui.drawer.components

import android.content.ComponentName
import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.apps.DrawerIconSize
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.fakeAppEntry
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.ui.drawer.dimensions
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
 * The pinned dock's edit mode: a long press enters it, a second press-drag reorders, the × badge unpins, and Done leaves
 * it; a tap launches only outside it. The drag detector exists only while editing, so the drag is its own gesture after
 * the long press has been released.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class PinnedDockEditTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val removeLabel = context.getString(R.string.drawer_remove_pin)
    private val doneLabel = context.getString(R.string.edit_done)

    private val maps = fakeAppEntry(packageName = "com.maps", className = ".Main", label = "Maps")
    private val music = fakeAppEntry(packageName = "com.music", className = ".Main", label = "Music")
    private val phone = fakeAppEntry(packageName = "com.phone", className = ".Main", label = "Phone")

    private val launched = mutableListOf<ComponentName>()
    private val unpinned = mutableListOf<ComponentName>()
    private val reordered = mutableListOf<List<String>>()

    private fun setDock() {
        rule.setContent {
            FemtoTheme {
                PinnedDock(
                    apps = listOf(maps, music, phone),
                    iconSize = ICON_SIZE,
                    onLaunch = { launched += it },
                    onUnpin = { unpinned += it },
                    onReorder = { reordered += it },
                )
            }
        }
        rule.waitForIdle()
    }

    private fun enterEditMode() {
        rule.onNodeWithContentDescription("Maps").performTouchInput { longClick() }
        rule.waitForIdle()
    }

    @Test
    fun long_press_enters_edit_mode() {
        setDock()

        enterEditMode()

        rule.onNodeWithText(doneLabel).assertExists()
        rule.onAllNodesWithContentDescription(removeLabel).assertCountEquals(3)
    }

    @Test
    fun a_second_press_drag_one_step_right_commits_the_swapped_order() {
        setDock()
        enterEditMode()

        val stepPx = with(rule.density) { (ICON_SIZE.dimensions().tileWidth + FemtoDimens.GridGutter).toPx() }
        rule.onNodeWithContentDescription("Maps").performTouchInput {
            down(center)
            repeat(DRAG_MOVES) {
                advanceEventTime(DRAG_MOVE_MS)
                moveBy(Offset(stepPx / DRAG_MOVES, 0f))
            }
            up()
        }
        rule.waitForIdle()

        assertEquals(listOf(listOf("com.music/.Main", "com.maps/.Main", "com.phone/.Main")), reordered)
    }

    @Test
    fun the_remove_badge_unpins_its_tile() {
        setDock()
        enterEditMode()

        // The badges follow the tiles' order, so the second badge is Music's.
        rule.onAllNodesWithContentDescription(removeLabel)[1].performClickAndSettle(rule)

        assertEquals(listOf(music.componentName), unpinned)
    }

    @Test
    fun done_leaves_edit_mode() {
        setDock()
        enterEditMode()

        rule.onNodeWithText(doneLabel).performClickAndSettle(rule)

        rule.onNodeWithText(doneLabel).assertDoesNotExist()
        rule.onAllNodesWithContentDescription(removeLabel).assertCountEquals(0)
    }

    @Test
    fun a_tap_outside_edit_mode_launches_the_app() {
        setDock()

        rule.onNodeWithContentDescription("Maps").performClickAndSettle(rule)

        assertEquals(listOf(maps.componentName), launched)
    }

    private companion object {
        val ICON_SIZE = DrawerIconSize.MEDIUM

        // A drag in small moves, each a frame apart, as a finger moves: one step to the right in total.
        const val DRAG_MOVES = 10
        const val DRAG_MOVE_MS = 16L
    }
}
