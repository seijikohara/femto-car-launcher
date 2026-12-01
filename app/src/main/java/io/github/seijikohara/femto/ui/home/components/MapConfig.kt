package io.github.seijikohara.femto.ui.home.components

import androidx.compose.runtime.Immutable
import io.github.seijikohara.femto.data.display.DEFAULT_MAP_MARKER_POS
import io.github.seijikohara.femto.data.display.DEFAULT_MAP_TILT_DEG
import io.github.seijikohara.femto.data.display.DEFAULT_MAP_ZOOM
import io.github.seijikohara.femto.data.display.GoogleMapType
import io.github.seijikohara.femto.data.display.GoogleMapsRendering
import io.github.seijikohara.femto.data.display.MapBackend
import io.github.seijikohara.femto.data.display.MapColorScheme
import io.github.seijikohara.femto.data.display.MapStyleSetting
import io.github.seijikohara.femto.data.routing.OnLinePoint
import io.github.seijikohara.femto.data.routing.RoutePoint

// User-tunable map rendering config (derived from DisplaySettings): light/dark
// style, oblique tilt, zoom, the user-picked backend, and the OSM-only feature
// toggles (3D buildings / terrain relief).
internal data class MapConfig(
    val style: MapStyleSetting = MapStyleSetting.AUTO,
    val schemeLight: MapColorScheme = MapColorScheme.STANDARD,
    val schemeDark: MapColorScheme = MapColorScheme.STANDARD,
    val tiltDeg: Int = DEFAULT_MAP_TILT_DEG,
    val zoom: Int = DEFAULT_MAP_ZOOM,
    // North-up pins the camera to north (the chevron rotates to the heading
    // instead); false is heading-up, the driving default.
    val northUp: Boolean = false,
    // Which map page to load — see MapBackend for what each value means. Kept as
    // a MapConfig field so the WebView host can branch page URL and bridge calls
    // without reaching into DisplaySettings.
    val backend: MapBackend = MapBackend.OSM,
    // Google Maps-specific fields; ignored when backend != GOOGLEMAPS.
    val googleMapsApiKey: String = "",
    val googleMapsMapId: String = "",
    // Construction-time for the Maps JS API, so a change rebuilds the WebView
    // (see WebMapView's effectiveGoogleRendering).
    val googleMapsRendering: GoogleMapsRendering = GoogleMapsRendering.AUTO,
    val googleMapsMapType: GoogleMapType = GoogleMapType.ROADMAP,
    val googleMapsTraffic: Boolean = false,
    // OSM-only: the user's tile-host override (blank = the build default). The
    // host resolves it into the ordered host list the page rotates through on
    // retries — see WebMapView.mapTileHosts.
    val tileHostOverride: String = "",
    // OSM-only: the hosted style the CUSTOM scheme loads (blank = CUSTOM renders
    // as STANDARD). May carry a provider key — see MapScheme.mapStyleRefFor.
    val customStyleUrl: String = "",
    val markerPos: Int = DEFAULT_MAP_MARKER_POS,
    // Fraction (0..1) of the map height the bottom overlays occupy (the speed
    // readout, the portrait card band, a bottom dock), measured at layout time
    // (not a persisted setting). The marker drop is clamped against it so the
    // chevron clears the overlays regardless of markerPos or screen aspect, and
    // past one half the marker rises to their top edge (webmap/src/style.ts
    // markerDrop); 0 means "unmeasured", leaving the MAX_MARKER_DROP cap as the
    // only bound.
    val bottomSafeFraction: Float = 0f,
    // Fraction (0..1) of the map width covered from the right edge — the floating
    // cards of a RIGHT driver side, a dock on the right edge, or both — measured at
    // layout time; the horizontal analogue of [bottomSafeFraction]. The page puts
    // the marker at the middle of what is left between this and [leftSafeFraction]
    // (webmap/src/style.ts: markerSpot, on both map backends). 0 on both sides
    // keeps the marker centred.
    val rightSafeFraction: Float = 0f,
    // Fraction (0..1) of the map width covered from the left edge — the cards of
    // a LEFT driver side, a dock on the left edge, or both; the mirror of
    // [rightSafeFraction]. Both can be set at once (cards on one side, the dock on
    // the other).
    val leftSafeFraction: Float = 0f,
    val buildings3d: Boolean = false,
    val terrain: Boolean = false,
)

/**
 * What the live map draws of the route, from the dashboard's active route and its overview: passed whole through
 * [MapPanel] to [WebMapView], whose effects push each field on its own (see the route, alternatives and overview
 * effects there). The line, the alternatives and the overview are drawn on the OSM backend only.
 *
 * Immutable because the dashboard builds a new layer on every recomposition: compared by instance, MapPanel and
 * WebMapView would never skip. The lists are the route state's own, never mutated once emitted.
 */
@Immutable
internal data class MapRouteLayer(
    // The route line, in travel order; null draws none.
    val line: List<RoutePoint>? = null,
    // The other routes on the open choice card, drawn thin and muted under the route.
    val alternatives: List<List<RoutePoint>> = emptyList(),
    // Where the live map draws the vehicle instead of at the fix: the point of the route line it drives along,
    // stamped with its fix, which the camera centres on in place of the fix's position (cameraPosition, cameraKey);
    // null keeps the fix's. The heading stays the fix's course.
    val vehicle: OnLinePoint? = null,
    // The route overview while the choice card is open; null shows none.
    val overview: RouteOverviewRequest? = null,
)
