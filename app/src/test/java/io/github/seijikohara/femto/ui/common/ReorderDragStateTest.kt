package io.github.seijikohara.femto.ui.common

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val STEP = 100f
private const val SLOP = 10f

class ReorderDragStateTest {
    private val items = listOf("a", "b", "c", "d")
    private val order = mutableStateListOf(*items.toTypedArray())
    private val state = ReorderDragState<String>()
    private val committed = mutableListOf<List<String>>()

    private fun dragB(
        vararg deltas: Float,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        state.start("b")
        deltas.forEach { delta ->
            state.dragBy(
                key = "b",
                delta = Offset(delta, 0f),
                touchSlop = SLOP,
                order = order,
                keyOf = { it },
                grid = ReorderGrid(perLine = items.size, stepX = STEP, stepY = 0f),
                layoutDirection = layoutDirection,
            )
        }
    }

    @Test
    fun `crossing half a slot swaps the held item and keeps the residual`() {
        dragB(30f, 30f)
        assertEquals(listOf("a", "c", "b", "d"), order.toList())
        assertEquals(Offset(-40f, 0f), state.dragOffset)
    }

    // Right to left, the slot after b's lies to its left on the screen, and the offset stays on the screen's axes.
    @Test
    fun `in a right-to-left layout crossing half a slot leftward swaps the held item with the next`() {
        dragB(-30f, -30f, layoutDirection = LayoutDirection.Rtl)
        assertEquals(listOf("a", "c", "b", "d"), order.toList())
        assertEquals(Offset(40f, 0f), state.dragOffset)
    }

    @Test
    fun `a drop after travelling commits the new key order once`() {
        dragB(60f)
        state.end(order, { it }, committed::add)
        assertEquals(listOf(listOf("a", "c", "b", "d")), committed)
    }

    @Test
    fun `a single frame of exactly one slot counts as travelled and commits on lift`() {
        // The swap rebases the offset to 0, so the slop check must see the offset before the rebase.
        dragB(STEP)
        state.end(order, { it }, committed::add)
        assertEquals(listOf(listOf("a", "c", "b", "d")), committed)
    }

    @Test
    fun `a drop within the touch slop commits nothing`() {
        dragB(5f, -3f)
        state.end(order, { it }, committed::add)
        assertEquals(emptyList<List<String>>(), committed)
    }

    @Test
    fun `a drop releases the held item and clears the offset`() {
        dragB(30f)
        state.end(order, { it }, committed::add)
        assertNull(state.draggingKey)
        assertEquals(Offset.Zero, state.dragOffset)
    }

    @Test
    fun `a cancel after travelling restores the revert list`() {
        dragB(60f)
        state.cancel(order, revertTo = items)
        assertEquals(items, order.toList())
    }

    @Test
    fun `a cancel within the touch slop keeps the working order`() {
        order.add(order.removeAt(0))
        dragB(5f)
        state.cancel(order, revertTo = items)
        assertEquals(listOf("b", "c", "d", "a"), order.toList())
    }
}
