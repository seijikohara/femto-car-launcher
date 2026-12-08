package io.github.seijikohara.femto.ui.home.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.ui.common.EditChipHeight
import io.github.seijikohara.femto.ui.theme.FemtoDimens

// The edit mode's tile: the tap-target floor, so every tile stays a legal target
// however tight the dock.
internal val DockEditTileSize: Dp = FemtoDimens.MinTouchTarget

// The widest gap between edit tiles: the normal pill's per-button spacing (a
// DockButtonMargin on each side), which the tiles keep wherever the dock has the
// room.
internal val DockEditTileGapMax: Dp = FemtoDimens.DockButtonMargin * 2

// The narrowest gap the tiles shrink to before they wrap into another row. A
// tile's × badge sits inside the tile's own square, so no gap lets a badge cover
// a neighbour.
internal val DockEditTileGapMin: Dp = FemtoDimens.CardSectionGapCompact

// The room between the two edit actions, as between the tiles at their tightest.
internal val DockEditActionGap: Dp = DockEditTileGapMin

// What parts the tiles from the edit actions where the two share a row (or, on
// the rail, a column): the hairline of the normal dock's nav / status seam, a
// DockButtonMargin on each side.
internal val DockEditSeparatorSpan: Dp = FemtoDimens.DockButtonMargin * 2

/**
 * How the horizontal dock lays out its edit mode: the tiles [columns] to a row,
 * [gap] apart on both axes, and the edit actions (Reset dock, Done) [labelled] or
 * as icons alone, at the end of the last row of tiles or, with [actionsOwnRow], in
 * a row of their own below the tiles. One row of tiles with the actions beside it
 * keeps the dock its normal height; any more rows grow the dock toward the map
 * while editing.
 */
internal data class DockEditLayout(
    val columns: Int,
    val gap: Dp,
    val labelled: Boolean,
    val actionsOwnRow: Boolean,
) {
    /** The rows [tileCount] tiles take. */
    fun tileRows(tileCount: Int): Int = ((tileCount + columns - 1) / columns).coerceAtLeast(1)

    /** Whether [tileCount] tiles and the actions share one row: the dock keeps its normal height. */
    fun oneRow(tileCount: Int): Boolean = !actionsOwnRow && tileRows(tileCount) == 1
}

// The length [tiles] tiles take in a row or a column, [gap] apart.
private fun lineLength(
    tiles: Int,
    gap: Dp,
): Dp = if (tiles > 0) DockEditTileSize * tiles + gap * (tiles - 1) else 0.dp

// The widest gap, up to DockEditTileGapMax, at which [tiles] tiles fit [room];
// null where they do not fit even at DockEditTileGapMin.
private fun fittingGap(
    tiles: Int,
    room: Dp,
): Dp? =
    when {
        lineLength(tiles, DockEditTileGapMin) > room -> null
        tiles < 2 -> DockEditTileGapMax
        else -> ((room - DockEditTileSize * tiles) / (tiles - 1)).coerceAtMost(DockEditTileGapMax)
    }

/**
 * Lay out [tileCount] edit tiles and the edit actions in a dock [width] wide (its
 * content width, inside the bar's padding). [labelledActions] and [iconActions]
 * are the widths the two actions take side by side with their labels and as icons
 * alone. Fewest rows first, then labels: one row with the actions labelled, then
 * as icons; else the tiles wrap at the narrowest gap, and the actions end their
 * last row, labelled, then as icons, or take a row of their own, labelled where
 * the labels fit the width.
 */
internal fun dockEditLayout(
    width: Dp,
    tileCount: Int,
    labelledActions: Dp,
    iconActions: Dp,
): DockEditLayout {
    val tiles = tileCount.coerceAtLeast(1)
    val beside =
        listOf(true to labelledActions, false to iconActions).firstNotNullOfOrNull { (labelled, actions) ->
            fittingGap(tiles, width - DockEditSeparatorSpan - actions)?.let { gap ->
                DockEditLayout(columns = tiles, gap = gap, labelled = labelled, actionsOwnRow = false)
            }
        }
    if (beside != null) return beside
    val columns =
        ((width + DockEditTileGapMin) / (DockEditTileSize + DockEditTileGapMin)).toInt().coerceIn(1, tiles)
    val gap = fittingGap(columns, width) ?: DockEditTileGapMin
    val wrapped = DockEditLayout(columns = columns, gap = gap, labelled = true, actionsOwnRow = false)
    val lastRowEnd =
        lineLength(tiles - (wrapped.tileRows(tiles) - 1) * columns, gap) + DockEditSeparatorSpan
    return when {
        lastRowEnd + labelledActions <= width -> wrapped
        lastRowEnd + iconActions <= width -> wrapped.copy(labelled = false)
        else -> wrapped.copy(labelled = labelledActions <= width, actionsOwnRow = true)
    }
}

/**
 * How the side rail lays out its edit mode: the tiles [rows] to a column, filled
 * column by column, [gap] apart on both axes, and the edit actions (Reset dock,
 * Done) at the rail's bottom end: as icons stacked at the foot of the last column
 * or, with [actionsOwnRow], side by side in a row across the columns' feet,
 * [labelled] or as icons alone. One column of tiles keeps the rail its normal
 * width; any more columns grow the rail toward the map while editing.
 */
internal data class RailEditLayout(
    val rows: Int,
    val gap: Dp,
    val labelled: Boolean,
    val actionsOwnRow: Boolean,
) {
    /** The columns [tileCount] tiles take. */
    fun tileColumns(tileCount: Int): Int = ((tileCount + rows - 1) / rows).coerceAtLeast(1)
}

/**
 * Lay out [tileCount] edit tiles and the edit actions in a rail [height] tall (its
 * content height, inside the rail's padding). [labelledActions] and [iconActions]
 * are the widths the two actions take side by side with their labels and as icons
 * alone. A column, the rail's width at rest, has room for neither side by side, so
 * at a column's foot the actions stack as icons. Fewest columns first, the bar's
 * rule turned 90 degrees: each column takes as many tiles as fit at the narrowest
 * gap, and the actions take the foot of the last column, else a row of their own
 * across the columns' feet, labelled where the labels fit the row. Where neither
 * fits, each column takes one tile fewer. On a rail too short for even one tile
 * and the actions, the tiles take one to a column and the actions overflow.
 */
internal fun railEditLayout(
    height: Dp,
    tileCount: Int,
    labelledActions: Dp,
    iconActions: Dp,
): RailEditLayout {
    val tiles = tileCount.coerceAtLeast(1)
    val stackedActions = DockEditSeparatorSpan + EditChipHeight * 2 + DockEditActionGap
    return (tiles downTo 1).firstNotNullOfOrNull { rows ->
        val gap = fittingGap(rows, height) ?: return@firstNotNullOfOrNull null
        val columns = (tiles + rows - 1) / rows
        val lastColumn = tiles - (columns - 1) * rows
        val atFoot =
            fittingGap(lastColumn, height - stackedActions)?.let { footGap ->
                RailEditLayout(rows = rows, gap = minOf(gap, footGap), labelled = false, actionsOwnRow = false)
            }
        atFoot ?: run {
            // The row of actions as one more line of the grid: every column's tiles, a gap, then the row.
            val rowGap = ((height - EditChipHeight - DockEditTileSize * rows) / rows).coerceAtMost(DockEditTileGapMax)
            val rowWidth = lineLength(columns, rowGap)
            RailEditLayout(rows = rows, gap = rowGap, labelled = labelledActions <= rowWidth, actionsOwnRow = true)
                .takeIf { rowGap >= DockEditTileGapMin && iconActions <= rowWidth }
        }
    } ?: RailEditLayout(rows = 1, gap = DockEditTileGapMin, labelled = false, actionsOwnRow = false)
}

/**
 * Lay [content]'s tiles out line by line, [perLine] to a line and [gap] apart on
 * both axes, each in a [DockEditTileSize] square: the lines are rows, or columns
 * where [byColumn]. These are the slots the drag-reorder steps through, so the
 * pitch here is the step the caller hands it. One layout for every line, so a tile
 * dragged into another line stays the same child and its drag goes on.
 */
@Composable
internal fun DockEditTileGrid(
    perLine: Int,
    gap: Dp,
    modifier: Modifier = Modifier,
    byColumn: Boolean = false,
    content: @Composable () -> Unit,
) = Layout(content = content, modifier = modifier) { measurables, constraints ->
    val tile = DockEditTileSize.roundToPx()
    val gapPx = gap.roundToPx()
    val placeables = measurables.map { it.measure(Constraints.fixed(tile, tile)) }
    // The length [count] slots take along an axis, with no gap after the last.
    val span = { count: Int -> (count * tile + (count - 1) * gapPx).coerceAtLeast(0) }
    val along = span(perLine.coerceAtMost(placeables.size))
    val across = span((placeables.size + perLine - 1) / perLine)
    layout(
        width = (if (byColumn) across else along).coerceIn(constraints.minWidth, constraints.maxWidth),
        height = (if (byColumn) along else across).coerceIn(constraints.minHeight, constraints.maxHeight),
    ) {
        placeables.forEachIndexed { index, placeable ->
            val slot = index % perLine * (tile + gapPx)
            val line = index / perLine * (tile + gapPx)
            placeable.placeRelative(x = if (byColumn) line else slot, y = if (byColumn) slot else line)
        }
    }
}
