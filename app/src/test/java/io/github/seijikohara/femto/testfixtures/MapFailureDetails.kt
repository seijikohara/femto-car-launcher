package io.github.seijikohara.femto.testfixtures

// Page `fatal` details as the map page sends them (webmap/src/load-outcome.ts
// sets the kinds). A test names the detail it needs here instead of spelling
// the text or picking a list position, which a reorder would silently change.

// The hosted style the OSM page loads by default, and a user's custom style.
internal val OpenFreeMapStyleUrl = "https://tiles.openfreemap.org/styles/positron"
internal val CustomStyleUrl = "https://styles.example.test/basic/style.json"

// The OSM page with no tile arrived.
internal val TileHostUnreachableDetail =
    "tile-host-unreachable: AJAXError: Failed to fetch (0): https://tiles.openfreemap.org/planet"

// The Google Maps script that never arrived.
internal val GoogleLoadFailedDetail = "backend-load-failed: The Google Maps JavaScript API could not load."

// A rejected Google key: a bounded failure, retried only within the budget.
internal val GoogleAuthFailureDetail = "google-maps-auth"

internal val NoWebglDetail = "no-webgl-context"

internal val MapInitExceptionDetail = "map-init-exception: mapsLib.Map is not a constructor"

// A tile host that answers 403.
internal val TileHostRejectedDetail =
    "tile-host-rejected: AJAXError: Forbidden (403): https://tiles.example.test/planet"

// The fatal a page reports when the hosted style at [url] never loaded.
internal fun styleLoadFailedDetail(url: String) = "style-load-failed: AJAXError: Failed to fetch (0): $url"

// The fatal a page reports when the server hosting its style [url] refused
// it: a mistyped custom style URL's 404.
internal fun styleLoadRejectedDetail(url: String) = "style-load-rejected: AJAXError: Not Found (404): $url"

// The network kinds say the map data could not be reached: the OSM page with no
// tile arrived, a hosted style that never loaded, the Google Maps script that
// never arrived.
internal val NetworkFailureDetails =
    listOf(
        TileHostUnreachableDetail,
        styleLoadFailedDetail(OpenFreeMapStyleUrl),
        GoogleLoadFailedDetail,
    )

// Every other kind: a rejected credential, a server that refused the request
// (a mistyped style URL, a tile host that answers 403), no WebGL, or an
// exception thrown once the map library had loaded.
internal val BoundedFailureDetails =
    listOf(
        GoogleAuthFailureDetail,
        NoWebglDetail,
        MapInitExceptionDetail,
        styleLoadRejectedDetail(CustomStyleUrl),
        TileHostRejectedDetail,
    )
