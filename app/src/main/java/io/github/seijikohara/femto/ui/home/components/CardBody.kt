package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import io.github.seijikohara.femto.ui.common.expandOnClick
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import kotlin.math.max

// The inset around the card body's head and rows: the compact padding that packs both into the short head-unit
// info-pane card.
private val CardBodyPadding = FemtoDimens.CardPaddingCompact

/**
 * The body of the weather and calendar cards: a fixed [head] over [rows] that scroll beneath it in a
 * [WholeRowScrollColumn], the whole card one expand tap ([expandLabel], [onExpand]). Each child [rows] emits is one
 * row of that column, [rowGap] apart, and the viewport ends on a row boundary; [preferredRows] is how many rows a
 * loosely measured card shows (see [WholeRowScrollColumn]). The body has no clickable children, so Compose routes a
 * tap to the expand click and a vertical drag to the scroll without a nested-gesture conflict.
 *
 * The body sizes to its constraints rather than filling them: below the head and a gap, the rows get the card's
 * maximum height less the head and the gap as their maximum, and the card's minimum less the same as their minimum.
 * A loosely measured card then wraps its whole rows, and a card measured with a fixed height fills it.
 *
 * Call it inside the data branch of the card's state dissolve, never around the dissolve: the scroll state then
 * lives as long as that branch, so a refresh keeps the user's scroll position and only a pass through another state
 * resets it. A fade keyed on the data goes in [head], above the scrolling rows, for the same reason (see
 * [io.github.seijikohara.femto.ui.theme.Motion.ContentCrossfade]).
 */
@Composable
internal fun ExpandableCardBody(
    expandLabel: String,
    onExpand: () -> Unit,
    head: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    rowGap: Dp = FemtoDimens.CardSectionGapCompact,
    preferredRows: Int = Int.MAX_VALUE,
    rows: @Composable () -> Unit,
) {
    val bodyScroll = rememberWholeRowScrollState()
    Layout(
        contents =
            listOf(
                {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGapCompact),
                        content = head,
                    )
                },
                {
                    WholeRowScrollColumn(
                        state = bodyScroll,
                        modifier = Modifier.fillMaxWidth(),
                        rowGap = rowGap,
                        preferredRows = preferredRows,
                        content = rows,
                    )
                },
            ),
        modifier = modifier.expandOnClick(expandLabel, onExpand).padding(CardBodyPadding),
        measurePolicy = CardBodyMeasurePolicy,
    )
}

/**
 * Return the width [ExpandableCardBody] leaves its rows inside a card [cardWidthPx] wide, for rows sized from that
 * width (the forecast's shared hour-label size), which the rows cannot measure for themselves before they compose.
 */
internal fun Density.cardBodyWidthPx(cardWidthPx: Int): Int =
    (cardWidthPx - CardBodyPadding.roundToPx() * 2).coerceAtLeast(0)

// The head at its own height, then the rows below the head and one section gap in what the card's constraints leave.
private val CardBodyMeasurePolicy =
    MultiContentMeasurePolicy { (headMeasurables, rowMeasurables), constraints ->
        val head = headMeasurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val rowsTop = head.height + FemtoDimens.CardSectionGapCompact.roundToPx()
        val rowsMax =
            if (constraints.hasBoundedHeight) {
                (constraints.maxHeight - rowsTop).coerceAtLeast(
                    0,
                )
            } else {
                Constraints.Infinity
            }
        val rowsMin = (constraints.minHeight - rowsTop).coerceIn(0, rowsMax)
        val rows =
            rowMeasurables
                .single()
                .measure(Constraints(maxWidth = constraints.maxWidth, minHeight = rowsMin, maxHeight = rowsMax))
        val width =
            if (constraints.hasBoundedWidth) {
                constraints.maxWidth
            } else {
                max(
                    constraints.minWidth,
                    max(head.width, rows.width),
                )
            }
        layout(width, (rowsTop + rows.height).coerceIn(constraints.minHeight, constraints.maxHeight)) {
            head.placeRelative(0, 0)
            rows.placeRelative(0, rowsTop)
        }
    }
