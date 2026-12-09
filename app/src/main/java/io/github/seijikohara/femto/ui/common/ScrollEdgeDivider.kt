package io.github.seijikohara.femto.ui.common

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import io.github.seijikohara.femto.ui.theme.dividerColor

/** Test tag of the divider at the start edge of a scrolling region ([ScrollEdgeDivider] with `forward = false`). */
internal const val SCROLL_EDGE_TOP_TEST_TAG = "scroll-edge-top"

/** Test tag of the divider at the end edge of a scrolling region ([ScrollEdgeDivider] with `forward = true`). */
internal const val SCROLL_EDGE_BOTTOM_TEST_TAG = "scroll-edge-bottom"

/**
 * Draw the divider at one edge of a scrolling region, only while [scroll] can still scroll past that edge: the cue that
 * content continues beyond the edge, so a row sliced by it reads as "scrolls on" rather than "cut off". [forward]
 * selects the end edge (content can scroll forward) over the start edge (content can scroll back). Works with any
 * [ScrollableState]: a [androidx.compose.foundation.ScrollState] or a lazy list or grid state.
 *
 * It always takes its place, so showing it never moves the rows, and it reads the scroll position in the draw layer
 * alone, so a scroll redraws the divider without recomposing it. [color] defaults to the Material divider colour; the
 * scrolling panel bodies pass the shared hairline ([ScrollEdgeFrame]).
 */
@Composable
internal fun ScrollEdgeDivider(
    scroll: ScrollableState,
    forward: Boolean,
    modifier: Modifier = Modifier,
    color: Color = DividerDefaults.color,
) = HorizontalDivider(
    modifier =
        modifier
            .testTag(if (forward) SCROLL_EDGE_BOTTOM_TEST_TAG else SCROLL_EDGE_TOP_TEST_TAG)
            .graphicsLayer {
                val canScrollPast = if (forward) scroll.canScrollForward else scroll.canScrollBackward
                alpha = if (canScrollPast) 1f else 0f
            },
    color = color,
)

/**
 * Frame a scrolling panel body with a [ScrollEdgeDivider] at each edge, so every maximize panel marks where its content
 * scrolls on in the same way. The body, which must scroll with [scroll], fills the space between the two dividers.
 * With [edges] false the body fills [modifier]'s space alone and takes no divider, for a host that already draws its
 * own seam at that edge.
 */
@Composable
internal fun ScrollEdgeFrame(
    scroll: ScrollableState,
    modifier: Modifier = Modifier,
    edges: Boolean = true,
    content: @Composable () -> Unit,
) = Column(modifier = modifier) {
    val color = dividerColor()
    if (edges) ScrollEdgeDivider(scroll = scroll, forward = false, color = color)
    Box(modifier = Modifier.weight(1f).fillMaxSize()) { content() }
    if (edges) ScrollEdgeDivider(scroll = scroll, forward = true, color = color)
}
