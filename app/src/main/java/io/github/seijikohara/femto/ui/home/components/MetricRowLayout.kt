package io.github.seijikohara.femto.ui.home.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

/**
 * Lay out the speed readout's metric row: [speed], [distance] and [average], then [separator], [since] and [reset].
 * [distance] and [average] each bring the separator before them, so it goes when they do.
 *
 * Every cell keeps its own width, so none is ever cut. A Row narrows its last child first, which on a phone held
 * upright was the reset, the one control that starts a new trip by hand. Where the row is too wide, the gaps narrow
 * to [NarrowestGap]; where that is not enough, the row gives up [since], then [average], then [distance], and the gaps
 * share out the room left over, so the reset keeps its place at the end.
 *
 * The choice reads the cells' widths, which reserve room for their widest usual value ([WidthReserve]), so it holds
 * while the values change.
 */
@Composable
internal fun MetricRowLayout(
    speed: @Composable () -> Unit,
    distance: @Composable () -> Unit,
    average: @Composable () -> Unit,
    separator: @Composable () -> Unit,
    since: @Composable () -> Unit,
    reset: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) = Layout(
    contents = listOf(speed, distance, average, separator, since, reset),
    modifier = modifier,
    measurePolicy = MetricRowMeasurePolicy,
)

// The groups of [MetricRowLayout]'s contents that the row can give up, by their index, the first to go first.
private const val DISTANCE_GROUP = 1
private const val AVERAGE_GROUP = 2
private const val SINCE_GROUP = 4
private val GivenUpInOrder = listOf(SINCE_GROUP, AVERAGE_GROUP, DISTANCE_GROUP)

private val Gap = 12.dp

// Wide enough to keep the reset's tap target, which reaches 4 dp beyond its cell, off the cell before it.
private val NarrowestGap = 5.dp

private val MetricRowMeasurePolicy =
    MultiContentMeasurePolicy { groups, constraints ->
        val cells = groups.map { group: List<Measurable> -> group.map { it.measure(Constraints()) } }
        val shown =
            GivenUpInOrder
                .runningFold(cells.indices.toSet()) { kept, group -> kept - group }
                .map { kept -> cells.filterIndexed { index, _ -> index in kept }.flatten() }
                .let { choices ->
                    choices.firstOrNull { row ->
                        row.sumOf { it.width } + NarrowestGap.roundToPx() * (row.size - 1) <= constraints.maxWidth
                    } ?: choices.last()
                }
        val cellsWidth = shown.sumOf { it.width }
        // The room between the cells. A row that gave up a cell is measured in less than its full width, so this
        // takes all of it.
        val gaps =
            cells
                .flatten()
                .let { all -> all.sumOf { it.width } + Gap.roundToPx() * (all.size - 1) }
                .coerceAtMost(constraints.maxWidth) - cellsWidth
        val width = (cellsWidth + gaps).coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = shown.maxOf { it.height }.coerceIn(constraints.minHeight, constraints.maxHeight)
        val startsWithoutGaps = shown.runningFold(0) { before, cell -> before + cell.width }
        layout(width, height) {
            shown.forEachIndexed { index, cell ->
                cell.placeRelative(
                    x = startsWithoutGaps[index] + gaps * index / (shown.size - 1),
                    y = Alignment.CenterVertically.align(cell.height, height),
                )
            }
        }
    }
