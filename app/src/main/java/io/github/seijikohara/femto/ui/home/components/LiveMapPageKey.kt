package io.github.seijikohara.femto.ui.home.components

import io.github.seijikohara.femto.data.display.GoogleMapsRendering
import io.github.seijikohara.femto.data.display.MapBackend

/**
 * The identity of the page [WebMapView] loads: a change of any field tears the
 * WebView down and loads a fresh page, because the page reads each of them once,
 * when it is built. Each field is scoped to the active backend (see
 * [liveMapPageKey]), so a setting of the inactive backend never rebuilds the page.
 *
 * One value, so every state that must follow the page — the WebView itself, its
 * readiness, and the failure and retry state — keys on all of its fields: a state
 * that gates pushes on a narrower key would keep its old value across a rebuild,
 * and every later push would silently do nothing.
 */
internal data class LiveMapPageKey(
    val backend: MapBackend,
    val googleKey: String,
    val googleMapId: String,
    val googleRendering: GoogleMapsRendering,
    val googleDark: Boolean,
    val tileHostOverride: String,
)

/**
 * Return the [LiveMapPageKey] of [mapConfig], with [googleDark] the light/dark
 * context the Google page is built for (held by [WebMapView] while the launcher
 * is hidden, and false off Google).
 */
internal fun liveMapPageKey(
    mapConfig: MapConfig,
    googleDark: Boolean,
): LiveMapPageKey {
    val google = mapConfig.backend == MapBackend.GOOGLEMAPS
    return LiveMapPageKey(
        backend = mapConfig.backend,
        // Only the active backend's credential can affect the loaded page, so an edit
        // to the inactive backend's stored key must not rebuild the WebView — editing a
        // stored Google Maps key while OSM is active must not reload the OSM page.
        googleKey = if (google) mapConfig.googleMapsApiKey else "",
        googleMapId = if (google) mapConfig.googleMapsMapId else "",
        // The Maps JS API fixes raster/vector at construction, so a change has to
        // rebuild the WebView rather than push into the live page.
        googleRendering = if (google) mapConfig.googleMapsRendering else GoogleMapsRendering.AUTO,
        googleDark = googleDark,
        // The tile host is OSM-only state by the same logic: an override typed while
        // Google Maps is active must not reload the Google page.
        tileHostOverride = if (mapConfig.backend == MapBackend.OSM) mapConfig.tileHostOverride else "",
    )
}

/**
 * Return the URL the CUSTOM scheme is actually loading for [styleRef] on
 * [backend], or blank.
 *
 * A dead custom style is corrected in Settings (a new URL, or leaving CUSTOM),
 * so [WebMapView]'s failure state keys on this URL, exactly like the tile-host
 * override: the correction gets a fresh page at once instead of waiting out the
 * retry ladder. Blank whenever no custom style is active, so nothing else is
 * disturbed, and OSM-only like the override: on Google, a flip onto or off a
 * scheme saved as CUSTOM would otherwise clear a failure and load a fresh,
 * billed page.
 */
internal fun activeCustomStyleUrl(
    backend: MapBackend,
    styleRef: MapStyleRef,
): String =
    if (backend == MapBackend.OSM) {
        (styleRef as? MapStyleRef.Hosted)?.takeIf { it.custom }?.url.orEmpty()
    } else {
        ""
    }
