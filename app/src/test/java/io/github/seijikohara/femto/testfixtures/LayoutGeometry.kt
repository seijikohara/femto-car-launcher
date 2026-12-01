package io.github.seijikohara.femto.testfixtures

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.data.display.UiScale
import io.github.seijikohara.femto.ui.home.components.DashboardTags

/**
 * The bounds of the node tagged [tag], in the dashboard's own dp: a node's bounds come in the density it was laid out
 * with, which a Display size scales. The lookup reads the unmerged tree because a clickable card merges its
 * descendants' semantics, so the tagged children exist only there.
 */
internal fun SemanticsNodeInteractionsProvider.unmergedBoundsOf(tag: String): DpRect =
    onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

/** Whether the two rectangles share an area; rectangles that only touch along an edge do not overlap. */
internal fun DpRect.overlaps(other: DpRect): Boolean =
    left < other.right && other.left < right && top < other.bottom && other.top < bottom

/** Whether [other] lies inside this rectangle, edges included. */
internal fun DpRect.contains(other: DpRect): Boolean =
    other.left >= left && other.right <= right && other.top >= top && other.bottom <= bottom

/**
 * The tags of the dashboard overlays a floating card or window must not cover: the compass, the map control column,
 * the clock, the speed readout and the info cards.
 */
internal val DashboardCoverTags: List<String> =
    listOf(
        DashboardTags.COMPASS,
        DashboardTags.MAP_CONTROLS,
        DashboardTags.CLOCK,
        DashboardTags.SPEED,
        DashboardTags.CARDS,
    )

/**
 * Every line of text inside the node tagged [cardTag], laid out in full and shown in full: none ellipsised, none taller
 * than its box, none outside the card. A line may wrap; nothing is cut. Width overflow is not asked: for plain text the
 * layout reports its paragraph at the full width offered, wider than the text it draws. The box is unclipped, so a
 * line the card cuts off still shows outside it, and in the density the node was laid out with, which a Display size
 * scales.
 *
 * @return one failure line, led by [case], for each line of text that is cut short
 */
internal fun SemanticsNodeInteractionsProvider.cutLines(
    case: String,
    cardTag: String,
): List<String> {
    val card = unmergedBoundsOf(cardTag)
    return onAllNodes(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) and hasAnyAncestor(hasTestTag(cardTag)),
        useUnmergedTree = true,
    ).fetchSemanticsNodes()
        .mapNotNull { node ->
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString()
            val layout =
                mutableListOf<TextLayoutResult>()
                    .also {
                        node.config
                            .getOrNull(SemanticsActions.GetTextLayoutResult)
                            ?.action
                            ?.invoke(it)
                    }.firstOrNull()
            val box =
                with(node.layoutInfo.density) {
                    val origin = node.positionInRoot
                    DpRect(
                        left = origin.x.toDp(),
                        top = origin.y.toDp(),
                        right = (origin.x + node.size.width).toDp(),
                        bottom = (origin.y + node.size.height).toDp(),
                    )
                }
            "$case: \"$text\" is cut short".takeIf {
                layout == null ||
                    layout.didOverflowHeight ||
                    (0 until layout.lineCount).any(layout::isLineEllipsized) ||
                    !card.contains(box)
            }
        }
}

/**
 * [failures] for every arrangement of the dashboard geometry matrix ([DashboardGeometries]) at every Display size,
 * on both driver sides and with the dock on each edge, 480 in all. A Display size multiplies the density, so a screen
 * at a scale lays out like the same screen with its sides divided by the scale's factor.
 *
 * @param arrange puts the dashboard in one arrangement: the window size to lay out at, the driver side and the dock
 *   edge. It is followed by one `waitForIdle` on [rule], then [failures] reads the layout.
 * @param failures returns the failures of the current arrangement; its argument names the arrangement
 */
internal fun eachDashboardArrangement(
    rule: ComposeTestRule,
    arrange: (width: Dp, height: Dp, side: DriverSide, dock: DockPosition) -> Unit,
    failures: (case: String) -> List<String>,
): List<String> =
    DashboardGeometries.all.flatMap { geometry ->
        UiScale.entries.flatMap { scale ->
            DriverSide.entries.flatMap { side ->
                DockPosition.entries.flatMap { dock ->
                    arrange(
                        (geometry.widthDp / scale.factor).dp,
                        (geometry.heightDp / scale.factor).dp,
                        side,
                        dock,
                    )
                    rule.waitForIdle()
                    failures("${geometry.id} ${scale.name} ${side.name} ${dock.name}")
                }
            }
        }
    }
