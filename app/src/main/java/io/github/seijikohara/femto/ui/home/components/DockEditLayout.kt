package io.github.seijikohara.femto.ui.home.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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

// What parts the tiles from the edit actions where the two share a row: the
// hairline of the normal bar's nav / status seam, a DockButtonMargin on each side.
internal val DockEditSeparatorWidth: Dp = FemtoDimens.DockButtonMargin * 2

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

// The width [tiles] tiles take in a row, [gap] apart.
private fun rowWidth(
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
        rowWidth(tiles, DockEditTileGapMin) > room -> null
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
            fittingGap(tiles, width - DockEditSeparatorWidth - actions)?.let { gap ->
                DockEditLayout(columns = tiles, gap = gap, labelled = labelled, actionsOwnRow = false)
            }
        }
    if (beside != null) return beside
    val columns =
        ((width + DockEditTileGapMin) / (DockEditTileSize + DockEditTileGapMin)).toInt().coerceIn(1, tiles)
    val gap = fittingGap(columns, width) ?: DockEditTileGapMin
    val wrapped = DockEditLayout(columns = columns, gap = gap, labelled = true, actionsOwnRow = false)
    val lastRowEnd =
        rowWidth(tiles - (wrapped.tileRows(tiles) - 1) * columns, gap) + DockEditSeparatorWidth
    return when {
        lastRowEnd + labelledActions <= width -> wrapped
        lastRowEnd + iconActions <= width -> wrapped.copy(labelled = false)
        else -> wrapped.copy(labelled = labelledActions <= width, actionsOwnRow = true)
    }
}

/**
 * Lay [content]'s tiles out row by row, [columns] to a row and [gap] apart on both
 * axes, each in a [DockEditTileSize] square: the slots the drag-reorder steps
 * through, so the pitch here is the step the caller hands it. One layout for every
 * row, so a tile dragged into another row stays the same child and its drag goes
 * on.
 */
@Composable
internal fun DockEditTileGrid(
    columns: Int,
    gap: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) = Layout(content = content, modifier = modifier) { measurables, constraints ->
    val tile = DockEditTileSize.roundToPx()
    val gapPx = gap.roundToPx()
    val placeables = measurables.map { it.measure(Constraints.fixed(tile, tile)) }
    // The length [count] slots take along an axis, with no gap after the last.
    val span = { count: Int -> (count * tile + (count - 1) * gapPx).coerceAtLeast(0) }
    layout(
        width = span(columns.coerceAtMost(placeables.size)).coerceIn(constraints.minWidth, constraints.maxWidth),
        height = span((placeables.size + columns - 1) / columns).coerceIn(constraints.minHeight, constraints.maxHeight),
    ) {
        placeables.forEachIndexed { index, placeable ->
            placeable.placeRelative(x = index % columns * (tile + gapPx), y = index / columns * (tile + gapPx))
        }
    }
}
