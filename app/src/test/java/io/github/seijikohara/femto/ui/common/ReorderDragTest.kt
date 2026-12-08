package io.github.seijikohara.femto.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.dragHeld
import io.github.seijikohara.femto.testfixtures.lift
import io.github.seijikohara.femto.testfixtures.pressAndDrag
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

private val Tile = 64.dp
private val Gap = 16.dp
private val Step = Tile + Gap

/**
 * [reorderDrag] on a row whose commit re-seeds its working order, as both docks' rows do: the next drag of a dropped
 * tile in the same edit session must move its neighbours while the finger is down.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class ReorderDragTest {
    @get:Rule
    val rule = createComposeRule()

    private fun setRow() {
        rule.setContent {
            FemtoTheme {
                var committed by remember { mutableStateOf(listOf("a", "b", "c", "d")) }
                val order = remember(committed) { committed.toMutableStateList() }
                val drag = remember { ReorderDragState<String>() }
                val inputs =
                    rememberReorderInputs(
                        order = order,
                        keyOf = { it },
                        revertTo = committed,
                        onCommit = { ids: List<String> -> committed = ids },
                    )
                val stepPx = with(rule.density) { Step.toPx() }
                Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    order.forEach { id ->
                        key(id) {
                            Box(
                                modifier =
                                    Modifier
                                        .testTag(id)
                                        .size(Tile)
                                        .graphicsLayer {
                                            translationX =
                                                if (drag.draggingKey == id) drag.dragOffset.x else 0f
                                        }.reorderDrag(
                                            state = drag,
                                            key = id,
                                            inputs = inputs,
                                            grid = ReorderGrid(perLine = order.size, stepX = stepPx, stepY = 0f),
                                            layoutDirection = LocalLayoutDirection.current,
                                        ),
                            )
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun slotOf(tag: String) = rule.onNodeWithTag(tag).getBoundsInRoot().left / Step

    @Test
    fun a_second_drag_of_a_dropped_tile_moves_each_neighbour_it_crosses() {
        setRow()
        val a = hasTestTag("a")
        val stepPx = with(rule.density) { Step.toPx() }
        rule.pressAndDrag(a, Offset(stepPx, 0f))
        rule.lift(a)

        // Order b, a, c, d: a second drag of a past half a slot, then past one and a half, while the finger stays down.
        rule.pressAndDrag(a, Offset(stepPx * 0.75f, 0f))
        val cSlot = slotOf("c")
        rule.dragHeld(a, Offset(stepPx, 0f))
        val dSlot = slotOf("d")
        rule.lift(a)

        assertEquals(listOf(1f, 2f), listOf(cSlot, dSlot))
    }
}
