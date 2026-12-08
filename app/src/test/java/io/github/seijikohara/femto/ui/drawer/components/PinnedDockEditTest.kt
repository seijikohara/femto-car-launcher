package io.github.seijikohara.femto.ui.drawer.components

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.apps.DrawerIconSize
import io.github.seijikohara.femto.data.apps.key
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.dragInEditMode
import io.github.seijikohara.femto.testfixtures.fakeMapsApp
import io.github.seijikohara.femto.testfixtures.fakeMusicApp
import io.github.seijikohara.femto.testfixtures.fakePhoneApp
import io.github.seijikohara.femto.testfixtures.lift
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.pressAndDrag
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
    private val editLabel = context.getString(R.string.dock_edit)

    private val maps = fakeMapsApp()
    private val music = fakeMusicApp()
    private val phone = fakePhoneApp()

    private val launched = mutableListOf<ComponentName>()
    private val unpinned = mutableListOf<ComponentName>()
    private val reordered = mutableListOf<List<String>>()

    private fun setDock(layoutDirection: LayoutDirection = LayoutDirection.Ltr) {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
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

    // TalkBack announces a tile as a button and names what its long press does,
    // as it does on the dashboard dock.
    @Test
    fun a_tile_is_a_button_whose_long_press_is_named() {
        setDock()

        rule
            .onNodeWithContentDescription("Maps")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(
                SemanticsMatcher("long press labelled \"$editLabel\"") {
                    it.config.getOrNull(SemanticsActions.OnLongClick)?.label == editLabel
                },
            )
    }

    @Test
    fun a_second_press_drag_one_step_right_commits_the_swapped_order() {
        setDock()

        val stepPx = with(rule.density) { (ICON_SIZE.dimensions().tileWidth + FemtoDimens.GridGutter).toPx() }
        val mapsTile = hasContentDescription("Maps")
        rule.dragInEditMode(press = mapsTile, drag = mapsTile, by = Offset(stepPx, 0f))

        assertEquals(listOf(listOf("com.music/.Main", "com.maps/.Main", "com.phone/.Main")), reordered)
    }

    // Right to left, the row starts at the right edge: the slot after Maps lies to its left on the screen.
    @Test
    fun right_to_left_a_second_press_drag_one_step_left_commits_the_swapped_order() {
        setDock(LayoutDirection.Rtl)

        val stepPx = with(rule.density) { (ICON_SIZE.dimensions().tileWidth + FemtoDimens.GridGutter).toPx() }
        val mapsTile = hasContentDescription("Maps")
        rule.dragInEditMode(press = mapsTile, drag = mapsTile, by = Offset(-stepPx, 0f))

        assertEquals(listOf(listOf("com.music/.Main", "com.maps/.Main", "com.phone/.Main")), reordered)
    }

    @Test
    fun a_second_drag_of_a_dropped_tile_moves_the_neighbour_it_crosses() {
        // The dock fed back its own committed order, as the apps panel does, so a drop re-seeds the row.
        rule.setContent {
            FemtoTheme {
                var apps by remember { mutableStateOf(listOf(maps, music, phone)) }
                PinnedDock(
                    apps = apps,
                    iconSize = ICON_SIZE,
                    onLaunch = {},
                    onUnpin = {},
                    onReorder = { keys -> apps = keys.map { key -> apps.first { it.key == key } } },
                )
            }
        }
        rule.waitForIdle()
        val stepPx = with(rule.density) { (ICON_SIZE.dimensions().tileWidth + FemtoDimens.GridGutter).toPx() }
        val mapsTile = hasContentDescription("Maps")
        rule.dragInEditMode(press = mapsTile, drag = mapsTile, by = Offset(stepPx, 0f))
        val phoneLeft = { rule.onNodeWithContentDescription("Phone").getBoundsInRoot().left }
        val before = phoneLeft()

        // Maps now sits just before Phone: crossing half a slot swaps the two while the finger is down.
        rule.pressAndDrag(mapsTile, Offset(stepPx * 0.75f, 0f))
        val moved = before - phoneLeft()
        rule.lift(mapsTile)

        assertEquals(with(rule.density) { stepPx.toDp() }, moved)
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
    }
}
