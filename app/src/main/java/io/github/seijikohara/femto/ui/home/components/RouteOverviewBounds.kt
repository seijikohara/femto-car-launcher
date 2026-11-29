package io.github.seijikohara.femto.ui.home.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo

/**
 * Where the map and the overlays over it are laid out, in the root's coordinates, as [routeOverviewPart] reports
 * them: read from layout, so the overview follows wherever the dashboard places each overlay without a second copy
 * of the placement arithmetic. A part that leaves the composition, or whose modifier is dropped, leaves the map.
 */
internal class RouteOverviewBounds {
    private val parts = mutableStateMapOf<RouteOverviewPart, Rect>()

    /** The bounds every part reported; a read in a snapshot observer follows their changes. */
    val bounds: Map<RouteOverviewPart, Rect> get() = parts.toMap()

    fun report(
        part: RouteOverviewPart,
        rect: Rect,
    ) {
        // An unchanged place is no change: layout reports every pass, and the
        // state map would otherwise notify its readers each time.
        if (parts[part] != rect) parts[part] = rect
    }

    fun forget(part: RouteOverviewPart) {
        parts.remove(part)
    }
}

/**
 * Whether the info cards are aside for the overview, from the [plan] the dashboard holds for the open choice now, null
 * where it asks the page for nothing ([infoCardsAside] is the rule). Like `Motion.rememberLastNonNull` it is kept
 * during composition rather than in an effect, so the frame that brings the plan already sends the cards away.
 *
 * Kept across a change of choice too, for as long as there is a plan: a choice that replaces the open one finds the
 * cards away and unmeasured, and bringing them back to measure them would show them for the frames that takes, at
 * full strength with motion off.
 */
@Composable
internal fun rememberInfoCardsAside(plan: RouteOverviewPlan?): Boolean =
    remember { InfoCardsLeave() }.let { leave ->
        infoCardsAside(leave.aside, plan).also { leave.aside = it }
    }

// The holder behind rememberInfoCardsAside. Not snapshot state: it is written while composing, and only the
// composition that writes it reads it.
private class InfoCardsLeave {
    var aside = false
}

/**
 * Report this element's bounds to [bounds] as [part], or nothing where [bounds] is null: the dashboard passes it only
 * while a route choice is open, so an ordinary drive measures nothing more. Apply it after the element's own
 * alignment, padding and size, and outside any enter or exit animation, so it reports the element's settled place.
 */
internal fun Modifier.routeOverviewPart(
    bounds: RouteOverviewBounds?,
    part: RouteOverviewPart,
): Modifier = bounds?.let { this then RouteOverviewPartElement(it, part) } ?: this

private data class RouteOverviewPartElement(
    val bounds: RouteOverviewBounds,
    val part: RouteOverviewPart,
) : ModifierNodeElement<RouteOverviewPartNode>() {
    override fun create() = RouteOverviewPartNode(bounds, part)

    override fun update(node: RouteOverviewPartNode) = node.retarget(bounds, part)

    override fun InspectorInfo.inspectableProperties() {
        name = "routeOverviewPart"
        properties["part"] = part
    }
}

private class RouteOverviewPartNode(
    private var bounds: RouteOverviewBounds,
    private var part: RouteOverviewPart,
) : Modifier.Node(),
    GlobalPositionAwareModifierNode {
    override fun onGloballyPositioned(coordinates: LayoutCoordinates) = bounds.report(part, coordinates.boundsInRoot())

    // A part no longer composed, or no longer measured, covers nothing.
    override fun onDetach() = bounds.forget(part)

    fun retarget(
        bounds: RouteOverviewBounds,
        part: RouteOverviewPart,
    ) {
        if (bounds !== this.bounds || part != this.part) {
            this.bounds.forget(this.part)
            this.bounds = bounds
            this.part = part
        }
    }
}
