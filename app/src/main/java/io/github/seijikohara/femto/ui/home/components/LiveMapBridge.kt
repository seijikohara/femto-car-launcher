package io.github.seijikohara.femto.ui.home.components

import android.os.Handler
import android.os.SystemClock
import android.util.Log
import android.webkit.JavascriptInterface
import androidx.compose.runtime.IntState
import io.github.seijikohara.femto.BuildConfig
import io.github.seijikohara.femto.data.map.MapRuntimeSignals
import io.github.seijikohara.femto.data.routing.RoutePoint

// The kinds the page's `onMapEvent` reports (`MapEventKind` in
// webmap/src/bridge.ts), named once for the decoder below and for
// RouteOverviewContractTest, which finds OVERVIEW in webmap/src/bridge.ts.
internal object MapEventKinds {
    const val READY = "ready"
    const val TILE = "tile"
    const val ERROR = "error"
    const val FATAL = "fatal"
    const val FOLLOW = "follow"
    const val OVERVIEW = "overview"
    const val FRAMES = "frames"
    const val LENS = "lens"
    const val LONG_PRESS = "longpress"
    const val BEARING = "bearing"
}

// One report of the page, decoded from its kind and detail (the kinds are
// described at `MapEventKind` in webmap/src/bridge.ts).
internal sealed interface MapEvent {
    data class Ready(
        val renderer: String,
    ) : MapEvent

    data object Tile : MapEvent

    data class TransientError(
        val detail: String,
    ) : MapEvent

    data class Fatal(
        val detail: String,
    ) : MapEvent

    data class Follow(
        val on: Boolean,
    ) : MapEvent

    data class Overview(
        val shown: Boolean,
    ) : MapEvent

    data class Frames(
        val detail: String,
    ) : MapEvent

    data class Lens(
        val detail: String,
    ) : MapEvent

    data class LongPress(
        val point: RoutePoint,
    ) : MapEvent

    data class Bearing(
        val degrees: Float,
    ) : MapEvent

    data class Unknown(
        val kind: String,
        val detail: String,
    ) : MapEvent
}

// The event a page's report names, or null for a `longpress` or `bearing`
// whose detail does not parse: the host drops such a report without a log
// line, never as an unknown kind.
internal fun mapEventOrNull(
    kind: String,
    detail: String,
): MapEvent? =
    when (kind) {
        MapEventKinds.READY -> MapEvent.Ready(detail)
        MapEventKinds.TILE -> MapEvent.Tile
        MapEventKinds.ERROR -> MapEvent.TransientError(detail)
        MapEventKinds.FATAL -> MapEvent.Fatal(detail)
        MapEventKinds.FOLLOW -> MapEvent.Follow(detail.toBoolean())
        MapEventKinds.OVERVIEW -> MapEvent.Overview(detail.toBoolean())
        MapEventKinds.FRAMES -> MapEvent.Frames(detail)
        MapEventKinds.LENS -> MapEvent.Lens(detail)
        MapEventKinds.LONG_PRESS -> longPressPointOrNull(detail)?.let(MapEvent::LongPress)
        MapEventKinds.BEARING -> detail.toFloatOrNull()?.let(MapEvent::Bearing)
        else -> MapEvent.Unknown(kind, detail)
    }

// The live map page's `femtoBridge`, one per WebView page. The page calls
// every member on the WebView's bridge thread, so the getters and the
// diagnostics run there; only the reactions that change the host's state are
// posted to the main thread through [mainHandler]. The members stay public and
// keep their names: the page calls them by name, and Kotlin mangles the JVM
// name of an internal member. [tileHosts], [mapConfig], [googleDark] and
// [googleMapsBackend] are the ones the page was built with; [tileHostRotation]
// and [currentStyleUrl] are read when the page asks. [mapPage] is the page's
// token for the per-page diagnostics (MapRuntimeSignals.recordMapPageLoad).
internal class LiveMapBridge(
    private val tileHosts: List<String>,
    private val tileHostRotation: IntState,
    private val currentStyleUrl: () -> String,
    private val mapConfig: MapConfig,
    private val googleDark: Boolean,
    private val googleMapsBackend: Boolean,
    private val mapPage: Long,
    private val mainHandler: Handler,
    private val reactions: Reactions,
) {
    // What the host does on the main thread for the page's reports. A
    // reaction that acts only for the page on screen checks that itself, when
    // it runs.
    interface Reactions {
        fun googleDataArrived()

        fun pageDataArrived()

        fun pageFailed(detail: String)

        fun followChanged(on: Boolean)

        fun overviewChanged(shown: Boolean)

        fun pointLongPressed(point: RoutePoint)

        fun bearingChanged(degrees: Float)
    }

    // Block body: a @JavascriptInterface method must not leak
    // a non-primitive return type to the JS side.

    // Read synchronously by the osm backend module before map
    // initialisation: the origin that serves tiles, styles, sprites
    // and glyphs — the user's override when set, else the build
    // default — walked by the host rotation so a dead host gives
    // way to the next on the following reload (tileHostAt).
    @JavascriptInterface
    fun tileHost(): String = tileHostAt(tileHosts, tileHostRotation.intValue)

    // The raster-DEM TileJSON the page injects while the Terrain
    // switch is on; a build-time endpoint (MAP_TERRAIN_TILEJSON_URL).
    @JavascriptInterface
    fun terrainTileJsonUrl(): String = BuildConfig.MAP_TERRAIN_TILEJSON_URL

    // The style the page constructs the map with. Without it the
    // page would fetch a hosted style on every cold start only to
    // replace it with the bundled one the pushed scheme selects.
    @JavascriptInterface
    fun initialStyleUrl(): String = currentStyleUrl()

    // Read synchronously by the googlemaps backend module before map initialisation
    // to authenticate the Maps JavaScript API instance. The key comes
    // from MapConfig (user-supplied at runtime via DisplaySettings).
    @JavascriptInterface
    fun googleMapsApiKey(): String = mapConfig.googleMapsApiKey

    // Read synchronously by the googlemaps backend module to enable vector
    // rendering; empty string means the default raster map is used.
    @JavascriptInterface
    fun googleMapsMapId(): String = mapConfig.googleMapsMapId

    // Read synchronously by the googlemaps backend module before map
    // initialisation: raster/vector is a construction-time option, and an
    // explicit value overrides the Map ID's cloud configuration. AUTO sends
    // nothing and leaves that configuration in charge.
    @JavascriptInterface
    fun googleMapsRendering(): String = mapConfig.googleMapsRendering.name

    // Read synchronously by the googlemaps backend module before map
    // initialisation: the light/dark context as a ColorScheme name.
    // Construction-time only, hence googleDark among the WebView
    // keys, and the page reads the same held value its key names.
    @JavascriptInterface
    fun googleMapsColorScheme(): String = if (googleDark) "DARK" else "LIGHT"

    @JavascriptInterface
    fun onMapEvent(
        kind: String,
        detail: String,
    ) {
        when (val event = mapEventOrNull(kind, detail)) {
            // The backend painted its first frame. Recorded for
            // the MAP diagnostics section, which otherwise cannot
            // tell a working map from one that failed silently —
            // onPageFinished only proves the script ran. Google's
            // `ready` is its first tilesloaded, so its data is in;
            // the OSM page sends `ready` once its style has
            // loaded, which a page without data does too (a
            // failed TileJSON counts as loaded), so its data is
            // `tile`'s to report.
            is MapEvent.Ready -> {
                MapRuntimeSignals.recordRendered(event.renderer)
                // Like `tile`: only the page on screen, and only
                // while it has not failed, may clear a failure.
                if (googleMapsBackend) {
                    mainHandler.post { reactions.googleDataArrived() }
                }
            }

            // The OSM page's success signal: the first tile of
            // its current style arrived (webmap/src/load-outcome.ts).
            // Never `ready`, for the reason above. Honoured from
            // the OSM page only: a Google page's tile events can
            // fire on a page that then reports a rejected key,
            // and a reset there would turn its bounded retries,
            // each one a billed map load, into an endless billed
            // loop. A replaced page's late signal is dropped
            // (livePage).
            MapEvent.Tile -> {
                if (!googleMapsBackend) {
                    mainHandler.post { reactions.pageDataArrived() }
                }
            }

            // Transient by definition (tile / style / DEM
            // fetch): log only. The removed auto-downgrade
            // misfired on exactly such ambiguous signals —
            // never UI here.
            is MapEvent.TransientError -> {
                Log.w(TAG, "LIVE map transient error: ${event.detail}")
            }

            is MapEvent.Fatal -> {
                Log.e(TAG, "LIVE map fatal: ${event.detail}")
                // Kept beyond this composable's lifetime so the
                // diagnostics report can state why the map is
                // blank; the log tail alone is bounded and drops
                // the line once enough logging follows it.
                MapRuntimeSignals.recordFailure(event.detail, SystemClock.elapsedRealtime())
                // Bridge calls arrive on a background thread. A
                // replaced page's late fatal never reaches its
                // successor (livePage).
                mainHandler.post { reactions.pageFailed(event.detail) }
            }

            // Camera-follow state flips (a user drag detached
            // it, the auto-refollow re-attached it) so the
            // host's locate button can reflect the mode.
            is MapEvent.Follow -> {
                mainHandler.post { reactions.followChanged(event.on) }
            }

            // The route overview came on screen or left it
            // (webmap/src/follow-camera.ts), so the host's zoom
            // buttons step the overview only while it shows.
            // Only from the page on screen: a replaced page's
            // late report says nothing about its successor.
            // And not while a clear is pending: the report is
            // then about the overview the host has cleared
            // (see the overview effect).
            is MapEvent.Overview -> {
                mainHandler.post { reactions.overviewChanged(event.shown) }
            }

            // A burst of the page's own frame intervals, for the
            // MAP diagnostics section (see bridge.ts
            // startFrameSampler).
            is MapEvent.Frames -> {
                MapRuntimeSignals.recordPageFrames(event.detail, SystemClock.elapsedRealtime())
            }

            // Whether the Google page measured its tilted map's
            // perspective, for the MAP diagnostics section.
            is MapEvent.Lens -> {
                MapRuntimeSignals.recordGoogleLens(event.detail, mapPage)
            }

            // A touch held still on the OSM map
            // (webmap/src/long-press.ts): the point it
            // picked, for a destination. Only from the page
            // on screen, and never from the Google page,
            // where no route may be drawn. A press whose
            // finger lifted before this post ran was a tap.
            is MapEvent.LongPress -> {
                mainHandler.post { reactions.pointLongPressed(event.point) }
            }

            // Throttled camera bearing for the compass overlay.
            is MapEvent.Bearing -> {
                mainHandler.post { reactions.bearingChanged(event.degrees) }
            }

            is MapEvent.Unknown -> {
                Log.w(TAG, "Unknown map event '${event.kind}': ${event.detail}")
            }

            // A `longpress` or `bearing` whose detail does not parse.
            null -> {}
        }
    }
}
