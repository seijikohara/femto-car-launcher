package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.geometry.Rect

// The route overview's policy: while the route choice card is open, the OSM map
// shows the whole route from above in the part of the map no overlay covers
// (webmap/src/follow-camera.ts), and where the overlays leave no such part the
// info cards step aside to make one. The dashboard measures what lies over the
// map (RouteOverviewPart, RouteOverviewBounds); the functions below turn those
// bounds into the page's request and the cards' leave. They are pure, so the
// policy is tested without composing anything.

/** What the dashboard measures for the overview: the map itself, and every overlay that can lie over it. */
internal enum class RouteOverviewPart {
    /** The box the map fills, the frame every request fraction is a share of. */
    MAP,
    CLOCK,
    ROUTE_CHOICE,
    SPEED,
    COMPASS,
    MAP_CONTROLS,
    VIDEO_WINDOW,
    DOCK,

    /** The info cards: the column in landscape, the band in portrait. */
    INFO_CARDS,
}

/**
 * What the dashboard asks the OSM page to show the routes in: how much of the map each overlay side covers, as a share
 * of the map's height ([top], [bottom]) or width ([right], [left]), each in 0..1, and [zoomSteps], the overview's own
 * zoom-button offset. [session] is the choice the request belongs to; the page never sees it, but a new one starts a
 * new overview, cleared before it is set.
 */
internal data class RouteOverviewRequest(
    val top: Float,
    val right: Float,
    val bottom: Float,
    val left: Float,
    val zoomSteps: Int = 0,
    val session: Long = 0L,
)

/**
 * The shortest side a free rectangle may have for the overview to use it, in the map page's CSS pixels: the page's own
 * floor, OVERVIEW_MIN_FREE_PX plus OVERVIEW_MARGIN_PX on both sides (webmap/src/camera.ts), which
 * RouteOverviewContractTest holds this value to. The page would refuse anything smaller and leave the request waiting,
 * the routes drawn nowhere.
 *
 * Not a Dp: a CSS pixel in the WebView is one dp of the platform's density, while a Dp resolves through LocalDensity,
 * which carries the Display size setting on top (FemtoTheme). Converted with LocalDensity, the host's floor would be
 * two thirds of the page's at the Small size and four thirds of it at Large. platformDensity gives the pixels.
 */
internal const val ROUTE_OVERVIEW_MIN_SIDE_CSS_PX = 160

/**
 * How far the zoom buttons may step the overview from its fit, either way: eight levels go from a whole country to a
 * town, more than any choice of routes needs, and the count can then never run away from the page's own limit
 * (MAX_OVERVIEW_ZOOM_STEPS in webmap/src/camera.ts).
 */
private val RouteOverviewZoomSteps = -8..8

/** The overview's zoom-button count after a press of [delta], held within [RouteOverviewZoomSteps]. */
internal fun steppedOverviewZoom(
    steps: Int,
    delta: Int,
): Int = (steps + delta).coerceIn(RouteOverviewZoomSteps)

/**
 * What the dashboard does for the overview: it shows the routes in [rect], a rectangle of [map] (both as the dashboard
 * measured them, in one frame of reference), and where [cardsStepAside] the info cards leave for it, because [rect]
 * lies where they are.
 */
internal data class RouteOverviewPlan(
    val map: Rect,
    val rect: Rect,
    val cardsStepAside: Boolean,
) {
    /** The request that shows the routes in [rect], as shares of [map]; at no zoom steps and in no session. */
    val request: RouteOverviewRequest
        get() =
            RouteOverviewRequest(
                top = ((rect.top - map.top) / map.height).coerceIn(0f, 1f),
                right = ((map.right - rect.right) / map.width).coerceIn(0f, 1f),
                bottom = ((map.bottom - rect.bottom) / map.height).coerceIn(0f, 1f),
                left = ((rect.left - map.left) / map.width).coerceIn(0f, 1f),
            )
}

/**
 * The overview's plan from the bounds the dashboard measured ([RouteOverviewPart.MAP] among them), or null while the
 * map is not measured or the overlays leave no room for the routes.
 *
 * The largest rectangle clear of every overlay with no side under [minSide], and the info cards stay: a display with
 * room to spare. Else the largest such rectangle clear of every overlay but the info cards, which step aside for it:
 * the routes are then seen whole in the room the cards leave, where a rectangle reaching under the clock, the speed
 * readout and the choice card showed only their middle. Else nothing, and the cards stay.
 */
internal fun routeOverviewPlanOrNull(
    bounds: Map<RouteOverviewPart, Rect>,
    minSide: Float,
): RouteOverviewPlan? =
    bounds[RouteOverviewPart.MAP]?.let { map ->
        (bounds - RouteOverviewPart.MAP).let { overlays ->
            largestFreeRect(map, overlays.values, minSide)
                .orNullIfEmpty()
                ?.let { RouteOverviewPlan(map, it, cardsStepAside = false) }
                ?: (overlays - RouteOverviewPart.INFO_CARDS)
                    // Without the cards among them this is the search that has just failed.
                    .takeIf { it.size < overlays.size }
                    ?.let { largestFreeRect(map, it.values, minSide).orNullIfEmpty() }
                    ?.let { RouteOverviewPlan(map, it, cardsStepAside = true) }
        }
    }

/**
 * Whether the info cards are aside for the overview, from whether they [wereAside] and the [plan] the dashboard holds
 * for the open choice, null where it asks the page for nothing.
 *
 * Cards that are aside are not measured, so the plan made without them reads as one that leaves them alone, for the
 * same rectangle: it cannot tell cards that are out of the way from cards that are not there. They therefore stay
 * aside for as long as there is a plan, and come back when there is none.
 */
internal fun infoCardsAside(
    wereAside: Boolean,
    plan: RouteOverviewPlan?,
): Boolean = plan != null && (wereAside || plan.cardsStepAside)

/**
 * The largest rectangle inside [container] that overlaps none of [obstacles] (sharing an edge with one is not an
 * overlap) and has no side under [minSide], or [Rect.Zero] where there is none. The side floor is part of the search,
 * not a check on its result: on a crowded map the largest rectangle overall is often a thin band between two
 * overlays, while a smaller one that the routes fit in sits beside it.
 *
 * Exact: a largest rectangle has its left and right edges on the container's or an obstacle's, so every pair of
 * those edges is tried, each with the tallest gap the obstacles across it leave. The first of equal areas wins, so the
 * result does not depend on the order of equal candidates.
 */
internal fun largestFreeRect(
    container: Rect,
    obstacles: Collection<Rect>,
    minSide: Float = 0f,
): Rect {
    val inside = obstacles.mapNotNull { it.intersectOrNull(container) }
    val edges =
        (listOf(container.left, container.right) + inside.flatMap { listOf(it.left, it.right) })
            .distinct()
            .sorted()
    return edges.indices
        .flatMap { i -> (i + 1 until edges.size).map { j -> edges[i] to edges[j] } }
        .filter { (left, right) -> right - left >= minSide }
        .mapNotNull { (left, right) ->
            tallestGapOrNull(container, inside.filter { it.left < right && left < it.right })
                ?.takeIf { (top, bottom) -> bottom - top >= minSide }
                ?.let { (top, bottom) -> Rect(left, top, right, bottom) }
        }.fold(Rect.Zero) { best, candidate -> if (candidate.area > best.area) candidate else best }
}

// The tallest vertical stretch of [container] that none of [across] covers, as its top and bottom.
private fun tallestGapOrNull(
    container: Rect,
    across: List<Rect>,
): Pair<Float, Float>? =
    across
        .sortedBy { it.top }
        .fold(listOf<Pair<Float, Float>>() to container.top) { (gaps, cursor), obstacle ->
            (if (obstacle.top > cursor) gaps + (cursor to obstacle.top) else gaps) to maxOf(cursor, obstacle.bottom)
        }.let { (gaps, cursor) -> if (cursor < container.bottom) gaps + (cursor to container.bottom) else gaps }
        .maxByOrNull { (top, bottom) -> bottom - top }

private fun Rect.intersectOrNull(other: Rect): Rect? = intersect(other).takeIf { it.width > 0f && it.height > 0f }

private fun Rect.orNullIfEmpty(): Rect? = takeIf { it.width > 0f && it.height > 0f }

private val Rect.area: Float get() = width * height
