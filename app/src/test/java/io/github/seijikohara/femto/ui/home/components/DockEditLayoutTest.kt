package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.ui.common.EditChipHeight
import io.github.seijikohara.femto.ui.common.EditIconChipWidth
import org.junit.Test
import kotlin.test.assertEquals

private const val TILES = 7

// The two edit actions side by side with their labels, about as wide as the English labels set them.
private val Labelled = 240.dp

private val IconsOnly = EditIconChipWidth * 2 + DockEditActionGap

// The width seven tiles take at [gap], with the separator and [actions] beside them.
private fun oneRow(
    gap: Dp,
    actions: Dp,
): Dp = DockEditTileSize * TILES + gap * (TILES - 1) + DockEditSeparatorSpan + actions

/**
 * How [dockEditLayout] fits the dock's edit mode into a width: fewest rows first, then labels. The tiles' gap shrinks
 * before the labels go, the labels go before the tiles wrap, and wrapped tiles leave the actions the end of their last
 * row where it has room, else a row of their own.
 */
class DockEditLayoutTest {
    @Test
    fun `a wide dock holds the tiles and the labelled actions in one row at the widest gap`() =
        assertEquals(
            DockEditLayout(columns = TILES, gap = DockEditTileGapMax, labelled = true, actionsOwnRow = false),
            dockEditLayout(oneRow(DockEditTileGapMax, Labelled) + 100.dp, TILES, Labelled, IconsOnly),
        )

    @Test
    fun `the tiles' gap shrinks before the labels go`() {
        val gap = (DockEditTileGapMin + DockEditTileGapMax) / 2
        assertEquals(
            DockEditLayout(columns = TILES, gap = gap, labelled = true, actionsOwnRow = false),
            dockEditLayout(oneRow(gap, Labelled), TILES, Labelled, IconsOnly),
        )
    }

    @Test
    fun `the labels go before the tiles wrap`() {
        val width = oneRow(DockEditTileGapMin, Labelled) - 1.dp
        assertEquals(
            DockEditLayout(
                columns = TILES,
                gap = ((width - DockEditSeparatorSpan - IconsOnly - DockEditTileSize * TILES) / (TILES - 1))
                    .coerceAtMost(DockEditTileGapMax),
                labelled = false,
                actionsOwnRow = false,
            ),
            dockEditLayout(width, TILES, Labelled, IconsOnly),
        )
    }

    // A phone in portrait: five tiles to a row, and the icons end the short second row.
    @Test
    fun `wrapped tiles leave the actions the end of their last row where it has room`() {
        val width = 356.dp
        assertEquals(
            DockEditLayout(
                columns = 5,
                gap = (width - DockEditTileSize * 5) / 4,
                labelled = false,
                actionsOwnRow = false,
            ),
            dockEditLayout(width, TILES, Labelled, IconsOnly),
        )
    }

    // The head unit at the large display size: all seven tiles fill one row, so the actions go below it.
    @Test
    fun `the actions take a row of their own below a full last row`() {
        val width = 584.dp
        assertEquals(
            DockEditLayout(
                columns = TILES,
                gap = (width - DockEditTileSize * TILES) / (TILES - 1),
                labelled = true,
                actionsOwnRow = true,
            ),
            dockEditLayout(width, TILES, Labelled, IconsOnly),
        )
    }

    // A tall rail (a phone in portrait): one column, the icons stacked at its foot, at the widest gap.
    @Test
    fun `a tall rail holds the tiles and the stacked icons in one column`() =
        assertEquals(
            RailEditLayout(rows = TILES, gap = DockEditTileGapMax, labelled = false, actionsOwnRow = false),
            railEditLayout(843.dp, TILES, Labelled, IconsOnly),
        )

    // The head unit's rail: the first column takes as many tiles as fit, and the icons end the second.
    @Test
    fun `a short rail fills its first column and stacks the icons at the foot of the last`() =
        assertEquals(
            RailEditLayout(
                rows = 6,
                gap = (440.dp - DockEditTileSize * 6) / 5,
                labelled = false,
                actionsOwnRow = false,
            ),
            railEditLayout(440.dp, TILES, Labelled, IconsOnly),
        )

    // The rail one column of tiles fits but the stacked icons do not: a second column, not icons wider than the rail.
    @Test
    fun `a rail one column of tiles fits still grows a column for the actions`() =
        assertEquals(
            RailEditLayout(rows = 6, gap = DockEditTileGapMax, labelled = false, actionsOwnRow = false),
            railEditLayout(624.dp, TILES, Labelled, IconsOnly),
        )

    // Two full columns leave the last no room at its foot, and the row below them none for its tiles: a third column.
    @Test
    fun `a rail too short for the actions beside two columns takes a third`() =
        assertEquals(
            RailEditLayout(rows = 3, gap = DockEditTileGapMax, labelled = false, actionsOwnRow = false),
            railEditLayout(340.dp, TILES, Labelled, IconsOnly),
        )

    // Eight tiles: five to a column leave the actions room neither at the third tile of the last column nor in a row
    // below, and four to a column fill both columns, so the actions take the row across their feet.
    @Test
    fun `the actions take a row across the columns where the last column's foot has no room`() {
        val height = 360.dp
        assertEquals(
            RailEditLayout(
                rows = 4,
                gap = (height - EditChipHeight - DockEditTileSize * 4) / 4,
                labelled = false,
                actionsOwnRow = true,
            ),
            railEditLayout(height, 8, Labelled, IconsOnly),
        )
    }
}
