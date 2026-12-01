package io.github.seijikohara.femto.ui.home.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.seijikohara.femto.ui.common.platformDensity

/**
 * The dashboard's side of the route overview, as [rememberRouteOverviewHost] holds it for one composition of
 * DashboardScaffold: [partBounds] for the overlays to report into while it measures, whether the [infoCardsAside], the
 * [request] for the map, the zoom buttons' [onZoom], and the map's two reports back ([onOverviewChange],
 * [onTakesOverviewChange]).
 */
internal class RouteOverviewHost(
    val partBounds: RouteOverviewBounds?,
    val infoCardsAside: Boolean,
    val request: RouteOverviewRequest?,
    val onZoom: (Int) -> Unit,
    val onOverviewChange: (Boolean) -> Unit,
    val onTakesOverviewChange: (Boolean) -> Unit,
)

/**
 * Hold the route overview's state for the open choice [choiceSession] (see DashboardScaffold): asked only of an
 * [osmMap] with a fix ([hasFix]); [onAdjustZoom] takes the zoom buttons' press whenever the overview is not shown.
 */
@Composable
internal fun rememberRouteOverviewHost(
    choiceSession: Long?,
    osmMap: Boolean,
    hasFix: Boolean,
    onAdjustZoom: (Int) -> Unit,
): RouteOverviewHost {
    val overviewBounds = remember { RouteOverviewBounds() }
    // Whether the map on screen is a page that can be asked for an overview, as
    // it reports it (WebMapView.onTakesOverviewChange). Without one nothing is
    // measured or asked for and the cards keep their place: a map that shows a
    // notice instead of its page, or is still loading it, would take the cards
    // away for an overview that never comes, and with the vehicle at a
    // standstill nothing would bring them back before the choice ends.
    var mapTakesOverview by remember { mutableStateOf(false) }
    val measuringOverview =
        choiceSession != null && mapTakesOverview && osmMap && hasFix
    val overviewPartBounds = overviewBounds.takeIf { measuringOverview }
    // The floor in the pixels the page judges by: its CSS px are dp of the
    // platform's density, not of LocalDensity, which the Display size scales.
    val context = LocalContext.current
    val overviewMinSidePx = remember(context) { ROUTE_OVERVIEW_MIN_SIDE_CSS_PX * platformDensity(context).density }
    // Derived, so a part that moves without moving the rectangle (the clock's
    // seconds, say) recomposes nothing.
    val measuredOverviewPlan by remember(overviewBounds, overviewMinSidePx) {
        derivedStateOf { routeOverviewPlanOrNull(overviewBounds.bounds, overviewMinSidePx) }
    }
    // The page left the overview it was showing for this choice while the host
    // still asked for it: the driver pressed locate to follow again. Nothing
    // more is asked for this choice, so the request goes, the cards come back,
    // and no later change of the layout takes the map out of the follow again.
    // Saved, because the choice outlives the activity (ActiveRouteStore keeps it
    // with its session): a rotation or a font-scale change must not ask again.
    var overviewDismissed by rememberSaveable(choiceSession) { mutableStateOf(false) }
    val overviewPlan = measuredOverviewPlan.takeIf { measuringOverview && !overviewDismissed }
    // Aside as soon as the plan says so, not once the page shows the overview:
    // the page can only fit the routes into room that is already free.
    val infoCardsAside = rememberInfoCardsAside(overviewPlan)
    var overviewZoomSteps by remember(choiceSession) { mutableIntStateOf(0) }
    val routeOverview =
        choiceSession?.let { session ->
            overviewPlan?.request?.copy(zoomSteps = overviewZoomSteps, session = session)
        }
    // What the page reports for the request it holds now. A request withdrawn
    // or replaced by a new choice's starts unshown, and so does one made again
    // once a reloaded page takes it. The map passes on nothing the page says of
    // an overview the host cleared (WebMapView's overview effect), so a `false`
    // that finds this true is the page leaving the overview by itself.
    var overviewShown by remember(routeOverview?.session) { mutableStateOf(false) }
    val steppingOverview = overviewShown && routeOverview != null
    val onZoom: (Int) -> Unit = { delta ->
        if (steppingOverview) {
            overviewZoomSteps = steppedOverviewZoom(overviewZoomSteps, delta)
        } else {
            onAdjustZoom(delta)
        }
    }
    val onOverviewChange: (Boolean) -> Unit = { shown ->
        if (overviewShown && !shown) overviewDismissed = true
        overviewShown = shown
    }
    val onTakesOverviewChange: (Boolean) -> Unit = { mapTakesOverview = it }
    return RouteOverviewHost(
        partBounds = overviewPartBounds,
        infoCardsAside = infoCardsAside,
        request = routeOverview,
        onZoom = onZoom,
        onOverviewChange = onOverviewChange,
        onTakesOverviewChange = onTakesOverviewChange,
    )
}
