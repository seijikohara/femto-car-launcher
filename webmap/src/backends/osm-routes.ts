// The route lines on the OSM map, installed by osm.ts's init: the bridge
// functions that show or clear the route and the other routes, edited in the
// loaded style in place, and the lines they hand the route overview.
import type { PageReporter } from "../bridge";
import { errorMessage } from "../bridge";
import type { FollowEngine } from "../follow-camera";
import {
    decodeRoute,
    decodeRouteAlternatives,
    type RouteAlternatives,
    type RouteLine,
    type RouteMap,
    showRoute,
    showRouteAlternatives,
} from "../route";

// The route state init holds: these functions write it, and init's
// applyStyle reads it when a style swap re-injects the lines.
export interface RouteState {
    route: RouteLine | null;
    routeAlternatives: RouteAlternatives | null;
}

export function installRoutes(
    liveMap: RouteMap,
    engine: Pick<FollowEngine, "setOverviewLines">,
    log: PageReporter["log"],
    state: RouteState,
): void {
    // Android -> JS: show or clear the route line. Unlike setFeatures, this
    // edits the loaded style in place rather than re-applying it: a route
    // change must not cross-fade the whole map. The state is what a later
    // style swap re-injects (applyStyle), so the line survives a scheme
    // change, the accent recolour and the feature toggles; a page reload
    // starts without one, and the host sends it again once the page is
    // ready.
    function syncRoute(): void {
        try {
            showRoute(liveMap, state.route);
        } catch (e) {
            // A style still loading refuses new sources. On the first
            // load that is the constructor's style, which has no
            // transformStyle: the route is recovered by the host's
            // page-ready setStyleUrl push, whose transformStyle
            // (applyStyle) reads state.route when its style arrives —
            // as does every later setStyleUrl / setFeatures swap.
            log(`route deferred to the style load: ${errorMessage(e)}`);
        }
    }
    // The lines a route overview fits are the ones the state holds, drawn
    // or still waiting for the style: the camera does not need the style.
    function syncOverviewLines(): void {
        engine.setOverviewLines([
            ...(state.route ? [state.route.coordinates] : []),
            ...(state.routeAlternatives?.lines ?? []),
        ]);
    }
    window.setRoute = (latLons, lineColor, casingColor) => {
        state.route = decodeRoute(latLons, lineColor, casingColor);
        if (!state.route) log("route payload rejected; route cleared");
        syncRoute();
        syncOverviewLines();
    };
    window.clearRoute = () => {
        state.route = null;
        syncRoute();
        syncOverviewLines();
    };
    // Android -> JS: show or clear the other routes on the choice card,
    // edited in place like the route and re-injected on a style swap.
    function syncRouteAlternatives(): void {
        try {
            showRouteAlternatives(liveMap, state.routeAlternatives);
        } catch (e) {
            // As syncRoute: the next style push's transformStyle reads
            // state.routeAlternatives.
            log(`route alternatives deferred to the style load: ${errorMessage(e)}`);
        }
    }
    window.setRouteAlternatives = (latLonsList, color) => {
        state.routeAlternatives = decodeRouteAlternatives(latLonsList, color);
        if (!state.routeAlternatives) log("route alternatives payload rejected; cleared");
        syncRouteAlternatives();
        syncOverviewLines();
    };
    window.clearRouteAlternatives = () => {
        state.routeAlternatives = null;
        syncRouteAlternatives();
        syncOverviewLines();
    };
}
