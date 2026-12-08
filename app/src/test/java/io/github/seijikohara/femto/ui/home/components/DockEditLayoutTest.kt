package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
): Dp = DockEditTileSize * TILES + gap * (TILES - 1) + DockEditSeparatorWidth + actions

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
                gap = ((width - DockEditSeparatorWidth - IconsOnly - DockEditTileSize * TILES) / (TILES - 1))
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
}
