package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.geometry.Rect

// The route overview's policy: while the route choice card is open, the OSM map
// shows the whole route from above in the part of the map no overlay covers
// (webmap/src/follow-camera.ts). The dashboard measures what lies over the map
// (RouteOverviewPart, RouteOverviewBounds); the functions below turn those
// bounds into the page's request. They are pure, so the policy is tested
// without composing anything.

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
 * The rectangle the overview shows the routes in, from the bounds the dashboard measured ([RouteOverviewPart.MAP]
 * among them), or null while the map is not measured or no rectangle is large enough. The largest rectangle clear of
 * every overlay with no side under [minSide], else, where there is none, [fallbackOverviewRectOrNull].
 */
internal fun routeOverviewRectOrNull(
    bounds: Map<RouteOverviewPart, Rect>,
    minSide: Float,
): Rect? =
    bounds[RouteOverviewPart.MAP]?.let { map ->
        largestFreeRect(map, bounds.filterKeys { it != RouteOverviewPart.MAP }.values, minSide).orNullIfEmpty()
            ?: fallbackOverviewRectOrNull(map, bounds, minSide)
    }

/**
 * The overlays the fallback keeps clear of: those docked to the map's edges. The glass cards that float over the map
 * (the clock, the route choice card, the speed readout, the video window) are left out, and the route runs under them.
 */
private val FallbackObstacles =
    setOf(
        RouteOverviewPart.DOCK,
        RouteOverviewPart.INFO_CARDS,
        RouteOverviewPart.MAP_CONTROLS,
        RouteOverviewPart.COMPASS,
    )

/**
 * The rectangle the overview falls back to where no rectangle clear of every overlay is large enough, or null where
 * this one is not either. A deliberate product choice under review: a map too crowded for a clear rectangle still
 * shows the whole route, under the floating cards, rather than none. Changing or dropping the fallback happens here.
 */
private fun fallbackOverviewRectOrNull(
    map: Rect,
    bounds: Map<RouteOverviewPart, Rect>,
    minSide: Float,
): Rect? = largestFreeRect(map, bounds.filterKeys { it in FallbackObstacles }.values, minSide).orNullIfEmpty()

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

/**
 * The request that shows the routes in [routeOverviewRectOrNull]'s rectangle, as shares of the map, or null where
 * there is none; at no zoom steps and in no session, which the caller sets.
 */
internal fun routeOverviewRequestOrNull(
    bounds: Map<RouteOverviewPart, Rect>,
    minSide: Float,
): RouteOverviewRequest? =
    bounds[RouteOverviewPart.MAP]?.let { map ->
        routeOverviewRectOrNull(bounds, minSide)?.let { rect ->
            RouteOverviewRequest(
                top = ((rect.top - map.top) / map.height).coerceIn(0f, 1f),
                right = ((map.right - rect.right) / map.width).coerceIn(0f, 1f),
                bottom = ((map.bottom - rect.bottom) / map.height).coerceIn(0f, 1f),
                left = ((rect.left - map.left) / map.width).coerceIn(0f, 1f),
            )
        }
    }
