package io.github.seijikohara.femto.testfixtures

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput

/** The moves an edit-mode drag is cut into, each a frame apart, as a finger moves. */
private const val EDIT_DRAG_MOVES = 10

/**
 * Long-press the node [press] finds to enter a dock's edit mode, wait for idle, then drag the node [drag] finds by [by]
 * in a second gesture and wait for idle again. The docks attach their drag detector only while editing, so a drag in
 * the long press's own gesture finds no detector: the press must be released and the drag must start anew. Both nodes
 * are found in the unmerged tree, because entering edit mode can replace the pressed node with another one.
 */
internal fun ComposeTestRule.dragInEditMode(
    press: SemanticsMatcher,
    drag: SemanticsMatcher,
    by: Offset,
) {
    onNode(press, useUnmergedTree = true).performTouchInput { longClick() }
    waitForIdle()
    pressAndDrag(drag, by)
    lift(drag)
}

/**
 * Put a finger down on the centre of the node [node] finds in the unmerged tree and move it by [by], a frame per move,
 * then wait for idle with the finger still down, so a test can look at the screen in the middle of a drag.
 */
internal fun ComposeTestRule.pressAndDrag(
    node: SemanticsMatcher,
    by: Offset,
) {
    onNode(node, useUnmergedTree = true).performTouchInput { down(center) }
    dragHeld(node, by)
}

/**
 * Move the finger [pressAndDrag] left down by [by], a frame per move, then wait for idle with the finger still down.
 * [node] finds any node of the window the finger is in; the move is relative to where the finger is.
 */
internal fun ComposeTestRule.dragHeld(
    node: SemanticsMatcher,
    by: Offset,
) {
    onNode(node, useUnmergedTree = true).performTouchInput {
        repeat(EDIT_DRAG_MOVES) {
            advanceEventTime(TEST_FRAME_MS)
            moveBy(by / EDIT_DRAG_MOVES.toFloat())
        }
    }
    waitForIdle()
}

/** Lift the finger [pressAndDrag] left down, then wait for idle. [node] finds any node of the window it is in. */
internal fun ComposeTestRule.lift(node: SemanticsMatcher) {
    onNode(node, useUnmergedTree = true).performTouchInput { up() }
    waitForIdle()
}
