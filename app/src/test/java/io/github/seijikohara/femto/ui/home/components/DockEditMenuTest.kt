package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.RequestedWindowSizeRule
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// DockEditMenu belongs to the status cluster alone (StatusCluster, its only
// caller); nav buttons long-press into the dock's edit mode instead. These tests pin
// its orientation-aware move labels directly, without needing a long-press
// gesture to open it first.
@RunWith(RobolectricTestRunner::class)
class DockEditMenuTest {
    // The menu opens in a popup window.
    @get:Rule(order = 0)
    val requestedWindowSizeRule = RequestedWindowSizeRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private val moveUpLabel = stringRes(R.string.dock_move_up)
    private val moveDownLabel = stringRes(R.string.dock_move_down)
    private val moveLeftLabel = stringRes(R.string.drawer_move_left)
    private val moveRightLabel = stringRes(R.string.drawer_move_right)

    @Test
    fun vertical_menu_shows_move_up_and_move_down_labels() {
        rule.setContent {
            FemtoTheme {
                DockEditMenu(
                    expanded = true,
                    onDismiss = {},
                    canMoveLeft = true,
                    canMoveRight = true,
                    onMoveLeft = {},
                    onMoveRight = {},
                    onHide = {},
                    onResetDock = {},
                    vertical = true,
                )
            }
        }
        rule.onNodeWithText(moveUpLabel).assertIsDisplayed()
        rule.onNodeWithText(moveDownLabel).assertIsDisplayed()
        // The horizontal labels must not leak into the vertical rail's menu — a
        // left/right arrow and label would point the wrong way on a rail dock.
        rule.onNodeWithText(moveLeftLabel).assertDoesNotExist()
        rule.onNodeWithText(moveRightLabel).assertDoesNotExist()
    }

    @Test
    fun horizontal_menu_keeps_move_left_and_move_right_labels() {
        rule.setContent {
            FemtoTheme {
                // vertical defaults to false — the status cluster as the horizontal
                // bar hosts it, whose left/right labels predate the rail support
                // and must stay unchanged.
                DockEditMenu(
                    expanded = true,
                    onDismiss = {},
                    canMoveLeft = true,
                    canMoveRight = true,
                    onMoveLeft = {},
                    onMoveRight = {},
                    onHide = {},
                    onResetDock = {},
                )
            }
        }
        rule.onNodeWithText(moveLeftLabel).assertIsDisplayed()
        rule.onNodeWithText(moveRightLabel).assertIsDisplayed()
        rule.onNodeWithText(moveUpLabel).assertDoesNotExist()
        rule.onNodeWithText(moveDownLabel).assertDoesNotExist()
    }
}
