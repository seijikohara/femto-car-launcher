package io.github.seijikohara.femto.ui.common

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

private const val STEP = 100f

// The four items in one row, as the drawer's pinned dock and a one-row dock lay them out.
private val RowOfFour = ReorderGrid(perLine = 4, stepX = STEP, stepY = 0f)

// Seven items five to a row, as a dock that wraps its tiles lays them out: a b c d e / f g.
private val GridOfFive = ReorderGrid(perLine = 5, stepX = STEP, stepY = STEP)

// Seven items four to a column, as a rail that wraps its tiles lays them out: a e / b f / c g / d.
private val ColumnsOfFour = ReorderGrid(perLine = 4, stepX = STEP, stepY = STEP, byColumn = true)

class ReorderEditModeTest {
    private val items = listOf("a", "b", "c", "d")
    private val gridItems = listOf("a", "b", "c", "d", "e", "f", "g")

    @Test
    fun `a small delta moves nothing and keeps the residual`() {
        val (reordered, residual) = reorderByDrag(items, fromIndex = 1, dragDelta = Offset(40f, 0f), grid = RowOfFour)
        assertEquals(items, reordered)
        assertEquals(Offset(40f, 0f), residual)
    }

    @Test
    fun `crossing half a slot to the right swaps one position and rebases the delta`() {
        val (reordered, residual) = reorderByDrag(items, fromIndex = 1, dragDelta = Offset(60f, 0f), grid = RowOfFour)
        assertEquals(listOf("a", "c", "b", "d"), reordered)
        assertEquals(Offset(-40f, 0f), residual)
    }

    @Test
    fun `crossing half a slot to the left swaps one position`() {
        val (reordered, residual) = reorderByDrag(items, fromIndex = 2, dragDelta = Offset(-60f, 0f), grid = RowOfFour)
        assertEquals(listOf("a", "c", "b", "d"), reordered)
        assertEquals(Offset(40f, 0f), residual)
    }

    @Test
    fun `a fast fling crosses multiple slots in one frame`() {
        // 260 px crosses the half-slot boundaries at 50/150/250 px: three swaps,
        // leaving the item rebased 40 px short of its new slot centre.
        val (reordered, residual) = reorderByDrag(items, fromIndex = 0, dragDelta = Offset(260f, 0f), grid = RowOfFour)
        assertEquals(listOf("b", "c", "d", "a"), reordered)
        assertEquals(Offset(-40f, 0f), residual)
    }

    @Test
    fun `the first item cannot move further left`() {
        val (reordered, residual) = reorderByDrag(items, fromIndex = 0, dragDelta = Offset(-500f, 0f), grid = RowOfFour)
        assertEquals(items, reordered)
        assertEquals(Offset(-500f, 0f), residual)
    }

    @Test
    fun `the last item cannot move further right`() {
        val (reordered, residual) = reorderByDrag(items, fromIndex = 3, dragDelta = Offset(500f, 0f), grid = RowOfFour)
        assertEquals(items, reordered)
        assertEquals(Offset(500f, 0f), residual)
    }

    @Test
    fun `an out-of-range index is a no-op`() {
        val (reordered, residual) = reorderByDrag(items, fromIndex = 9, dragDelta = Offset(500f, 0f), grid = RowOfFour)
        assertEquals(items, reordered)
        assertEquals(Offset(500f, 0f), residual)
    }

    @Test
    fun `a non-positive step is a no-op`() {
        val (reordered, residual) =
            reorderByDrag(items, fromIndex = 1, dragDelta = Offset(500f, 0f), grid = RowOfFour.copy(stepX = 0f))
        assertEquals(items, reordered)
        assertEquals(Offset(500f, 0f), residual)
    }

    @Test
    fun `a single column moves along y alone`() {
        val (reordered, residual) =
            reorderByDrag(items, fromIndex = 1, dragDelta = Offset(500f, 60f), grid = ReorderGrid(1, 0f, STEP))
        assertEquals(listOf("a", "c", "b", "d"), reordered)
        assertEquals(Offset(500f, -40f), residual)
    }

    @Test
    fun `crossing half a row down moves the item to the slot below`() {
        val (reordered, residual) =
            reorderByDrag(gridItems, fromIndex = 1, dragDelta = Offset(0f, 60f), grid = GridOfFive)
        assertEquals(listOf("a", "c", "d", "e", "f", "g", "b"), reordered)
        assertEquals(Offset(0f, -40f), residual)
    }

    @Test
    fun `crossing half a row up moves the item to the slot above`() {
        val (reordered, residual) =
            reorderByDrag(gridItems, fromIndex = 5, dragDelta = Offset(0f, -60f), grid = GridOfFive)
        assertEquals(listOf("f", "a", "b", "c", "d", "e", "g"), reordered)
        assertEquals(Offset(0f, 40f), residual)
    }

    @Test
    fun `a diagonal drag moves along both axes`() {
        val (reordered, residual) =
            reorderByDrag(gridItems, fromIndex = 0, dragDelta = Offset(110f, 90f), grid = GridOfFive)
        assertEquals(listOf("b", "c", "d", "e", "f", "g", "a"), reordered)
        assertEquals(Offset(10f, -10f), residual)
    }

    @Test
    fun `a slot past the last item lands on the last item and keeps the item under the finger`() {
        // d sits in column 3; the slot below it lies past g, the end of the short last row, in column 1.
        val (reordered, residual) =
            reorderByDrag(gridItems, fromIndex = 3, dragDelta = Offset(0f, 60f), grid = GridOfFive)
        assertEquals(listOf("a", "b", "c", "e", "f", "g", "d"), reordered)
        assertEquals(Offset(2 * STEP, -40f), residual)
    }

    @Test
    fun `the last row cannot move further down`() {
        val (reordered, residual) =
            reorderByDrag(gridItems, fromIndex = 6, dragDelta = Offset(0f, 500f), grid = GridOfFive)
        assertEquals(gridItems, reordered)
        assertEquals(Offset(0f, 500f), residual)
    }

    @Test
    fun `in a column-filled grid crossing half a slot down moves the item to the next slot`() {
        val (reordered, residual) =
            reorderByDrag(gridItems, fromIndex = 0, dragDelta = Offset(0f, 60f), grid = ColumnsOfFour)
        assertEquals(listOf("b", "a", "c", "d", "e", "f", "g"), reordered)
        assertEquals(Offset(0f, -40f), residual)
    }

    @Test
    fun `in a column-filled grid crossing half a column across moves the item into the next column`() {
        // b sits in row 1 of column 0; the slot beside it is f's.
        val (reordered, residual) =
            reorderByDrag(gridItems, fromIndex = 1, dragDelta = Offset(60f, 0f), grid = ColumnsOfFour)
        assertEquals(listOf("a", "c", "d", "e", "f", "b", "g"), reordered)
        assertEquals(Offset(-40f, 0f), residual)
    }

    @Test
    fun `in a column-filled grid a slot past the last item lands on the last item`() {
        // d sits at the foot of column 0; the slot beside it lies past g, the end of the short last column.
        val (reordered, residual) =
            reorderByDrag(gridItems, fromIndex = 3, dragDelta = Offset(60f, 0f), grid = ColumnsOfFour)
        assertEquals(listOf("a", "b", "c", "e", "f", "g", "d"), reordered)
        assertEquals(Offset(-40f, STEP), residual)
    }
}
