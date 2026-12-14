package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The scroll position of a [WholeRowScrollColumn]: how far its rows are scrolled up, in px. 0 shows the first rows
 * with the viewport ending on a whole row; [maxOffset] brings the last row flush to the viewport's bottom edge.
 *
 * Its own state rather than `ScrollState`, because the column decides its viewport itself (see
 * [WholeRowScrollColumn]); the consumption mirrors `ScrollState`'s, so a drag and a fling feel the same as in a
 * `verticalScroll`.
 */
@Stable
internal class WholeRowScrollState(
    initialOffset: Int = 0,
) : ScrollableState {
    var offset: Int by mutableIntStateOf(initialOffset)
        private set

    var maxOffset: Int by mutableIntStateOf(0)
        private set

    // The snapped viewport's height: the rows draw inside it and never in the blank strip a caller-sized column
    // leaves below it.
    var viewportHeight: Int by mutableIntStateOf(0)
        private set

    // The sub-pixel remainder of the consumed deltas, as ScrollState keeps it, so slow drags still move.
    private var accumulator = 0f

    private val scrollableState =
        ScrollableState { delta ->
            val absolute = offset + delta + accumulator
            val clamped = absolute.coerceIn(0f, maxOffset.toFloat())
            val consumed = clamped - offset
            val whole = consumed.roundToInt()
            offset += whole
            accumulator = consumed - whole
            // The raw delta when nothing was clamped avoids handing back a float rounding error as overscroll.
            if (absolute != clamped) consumed else delta
        }

    // Called from the column's measure. Re-clamps the offset when the content shrank (a refresh with fewer rows),
    // without the measure observing the offset it does not depend on.
    internal fun updateBounds(
        viewport: Int,
        contentHeight: Int,
    ) {
        viewportHeight = viewport
        maxOffset = (contentHeight - viewport).coerceAtLeast(0)
        Snapshot.withoutReadObservation { if (offset > maxOffset) offset = maxOffset }
    }

    override suspend fun scroll(
        scrollPriority: MutatePriority,
        block: suspend ScrollScope.() -> Unit,
    ) = scrollableState.scroll(scrollPriority, block)

    override fun dispatchRawDelta(delta: Float): Float = scrollableState.dispatchRawDelta(delta)

    override val isScrollInProgress: Boolean get() = scrollableState.isScrollInProgress

    override val canScrollForward: Boolean get() = offset < maxOffset

    override val canScrollBackward: Boolean get() = offset > 0

    companion object {
        // Keeps the position across an activity recreation, as rememberScrollState does.
        val Saver: Saver<WholeRowScrollState, Int> = Saver(save = { it.offset }, restore = { WholeRowScrollState(it) })
    }
}

/** Remember a [WholeRowScrollState] that survives an activity recreation. */
@Composable
internal fun rememberWholeRowScrollState(): WholeRowScrollState =
    rememberSaveable(saver = WholeRowScrollState.Saver) { WholeRowScrollState() }

/**
 * Stack [content]'s children (the rows) top to bottom, [rowGap] apart, in a scrolling viewport that ends on a row
 * boundary, so a card never shows a row cut through its glyphs at rest.
 *
 * Every row is measured with an unbounded height. The column aims for the larger of the incoming minimum height and
 * the height of the first [preferredRows] rows, capped by the incoming maximum; the viewport ends on the last row
 * boundary at or under that aim (0 when even the first row does not fit), and the column reports the larger of the
 * viewport and the incoming minimum. So a loosely measured column wraps to whole rows, and a column given a fixed
 * height fills it with as many whole rows as fit and leaves the rest, less than one row, blank below them.
 *
 * A row may report the bottom of what it draws through [KeepWholeBottom]: below its own bottom edge when it draws
 * past it (the calendar's date gutter beside a day's first event), or above it when its tail is blank padding. The
 * rows still stack on their own heights, so an overhang never pushes the next row down; a row boundary is the
 * furthest any row so far must be kept whole to, its kept-whole bottom or, when it reports none, its own bottom edge.
 * A boundary that an overhang carries past the next row's top is no boundary: the viewport cannot end there without
 * cutting into that row. So at rest the viewport keeps every row above its bottom edge whole to what the row reports,
 * and reaches into no row it leaves out. Below the boundary it ends on, the viewport takes as much of that row's tail,
 * down to the row's own bottom edge, as the aim leaves room for: a tail is clipped only where whole rows would not fit
 * otherwise. A row that reports less than it draws is not protected beyond what it reports.
 *
 * At scroll offset 0 the viewport's bottom edge is a row boundary or inside the tail below it; a scrolled position may
 * cut rows as any scroller does, and the end of the scroll brings the last row's bottom edge (or its kept-whole bottom,
 * where that is lower) flush to the viewport's bottom edge.
 *
 * It scrolls itself rather than through `Modifier.verticalScroll`, which takes its viewport from the incoming
 * constraints and the content height, and cannot be told a viewport this layout decides in the same pass. The
 * scrolling matches `verticalScroll`'s: [Modifier.scrollable] with the default fling and the platform overscroll
 * effect, the rows clipped to the viewport, and the same scroll semantics (the vertical axis range and a scroll-by
 * action), so TalkBack can still scroll the rows.
 */
@Composable
internal fun WholeRowScrollColumn(
    state: WholeRowScrollState,
    modifier: Modifier = Modifier,
    rowGap: Dp = 0.dp,
    preferredRows: Int = Int.MAX_VALUE,
    content: @Composable () -> Unit,
) {
    val overscroll = rememberOverscrollEffect()
    val scope = rememberCoroutineScope()
    // The finger moves with the content, so the drag direction is reversed against the offset, as verticalScroll
    // has it.
    val reverseDirection =
        ScrollableDefaults.reverseDirection(
            LocalLayoutDirection.current,
            Orientation.Vertical,
            reverseScrolling = false,
        )
    val measurePolicy = remember(state, rowGap, preferredRows) { wholeRowMeasurePolicy(state, rowGap, preferredRows) }
    Layout(
        content = content,
        modifier =
            modifier
                .drawWithContent {
                    clipRect(bottom = state.viewportHeight.toFloat()) { this@drawWithContent.drawContent() }
                }.overscroll(overscroll)
                .scrollable(
                    state = state,
                    orientation = Orientation.Vertical,
                    overscrollEffect = overscroll,
                    reverseDirection = reverseDirection,
                ).semantics {
                    verticalScrollAxisRange =
                        ScrollAxisRange(value = { state.offset.toFloat() }, maxValue = { state.maxOffset.toFloat() })
                    scrollBy { _, y ->
                        scope.launch { state.animateScrollBy(y) }
                        true
                    }
                },
        measurePolicy = measurePolicy,
    )
}

private fun wholeRowMeasurePolicy(
    state: WholeRowScrollState,
    rowGap: Dp,
    preferredRows: Int,
) = MeasurePolicy { measurables, constraints ->
    val gapPx = rowGap.roundToPx()
    val rows = measurables.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
    // Each row's top edge in the content, the gaps between rows included: rows stack on their own heights.
    val tops = rows.runningFold(0) { top, row -> top + row.height + gapPx }.dropLast(1)
    // Where the viewport may end below each row, from the furthest the rows so far must be kept whole to (first) down to
    // the row's own bottom edge where that lies lower (last), or null when an overhang carries the kept-whole bottom past
    // the next row's top, where ending the viewport would cut into the next row. Anywhere in the range keeps the rows
    // whole and reaches into no later row, since the next row starts a gap below this one's bottom edge.
    val ends =
        rows
            .mapIndexed { index, row ->
                tops[index] + (row[KeepWholeBottom].takeIf { it != AlignmentLine.Unspecified } ?: row.height)
            }.runningReduce(::max)
            .mapIndexed { index, keepWhole ->
                (keepWhole..max(keepWhole, tops[index] + rows[index].height)).takeIf {
                    index == rows.lastIndex || keepWhole <= tops[index + 1]
                }
            }
    val preferredHeight =
        ends.drop((preferredRows.coerceAtMost(ends.size) - 1).coerceAtLeast(0)).firstNotNullOfOrNull { it }?.last ?: 0
    val target = max(constraints.minHeight, preferredHeight).coerceAtMost(constraints.maxHeight)
    // The last row kept whole under the aim, with as much of its tail as the aim leaves room for: a row's blank tail,
    // or the part of a mark below what the row keeps whole, is clipped only where the aim falls inside it.
    val viewport = ends.lastOrNull { it != null && it.first <= target }?.let { min(it.last, target) } ?: 0
    state.updateBounds(viewport = viewport, contentHeight = ends.lastOrNull()?.last ?: 0)
    val width =
        if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            max(constraints.minWidth, rows.maxOfOrNull { it.width } ?: 0)
        }
    layout(width, max(viewport, constraints.minHeight)) {
        // Read in placement only, so a scroll re-places the rows without measuring them again.
        val offset = state.offset
        rows.forEachIndexed { index, row -> row.placeRelative(0, tops[index] - offset) }
    }
}

/**
 * The bottom, from a row's top, of what the row draws: a [WholeRowScrollColumn] never ends its viewport above it. It
 * may lie below the row's bottom edge (a mark that overhangs the row) or above it (a blank tail the viewport may clip).
 * A row that reports none is kept whole to its own bottom edge.
 */
internal val KeepWholeBottom = HorizontalAlignmentLine(merger = ::max)

/**
 * Report the row's last text baseline as its [KeepWholeBottom], for a row whose lowest drawn line is ASCII digits
 * (the forecast's temperatures), which sit on the baseline: the blank of the line box below them may be clipped. A row
 * with no baseline keeps its own bottom edge.
 */
internal fun Modifier.keepWholeToLastBaseline(): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val keepWhole = placeable[LastBaseline].takeIf { it != AlignmentLine.Unspecified } ?: placeable.height
        layout(placeable.width, placeable.height, mapOf(KeepWholeBottom to keepWhole)) { placeable.place(0, 0) }
    }

/**
 * Return how far, in px, the glyphs of [style] may reach below a baseline: the deepest descent among the fonts a line
 * in that style can draw with, without the leading a line height adds below it. A row that ends on a line of free
 * text (a calendar event's title, in any script) keeps that much below the line's baseline whole, and lets the rest
 * of the line box be clipped.
 *
 * The probe mixes scripts because a title in a script the style's font lacks is drawn by a fallback font, whose
 * descent may be deeper than the primary font's (CJK and Thai fonts commonly are, and Thai and Arabic place marks
 * below the line), and a line laid out with fallback line spacing takes the deepest descent of the fonts it uses.
 * Measuring the primary font alone could clip such a title by a pixel or two.
 */
@Composable
internal fun rememberFontDescentPx(style: TextStyle): Int {
    val measurer = rememberTextMeasurer()
    return remember(style, measurer) {
        measurer.measure(DESCENT_PROBE, style.copy(lineHeight = TextUnit.Unspecified)).let { layout ->
            layout.size.height - layout.lastBaseline.roundToInt()
        }
    }
}

// Latin descenders, then Japanese, Korean, Chinese, a Thai consonant with a
// below-vowel, and Arabic: one glyph from each fallback a title commonly needs.
private const val DESCENT_PROBE = "gjpqy \u3042 \uD55C \u4E2D \u0E01\u0E38 \u064A"
