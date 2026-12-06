package io.github.seijikohara.femto.ui.home.components

import io.github.seijikohara.femto.data.display.GoogleMapType
import io.github.seijikohara.femto.data.location.isRealCoordinate
import io.github.seijikohara.femto.data.routing.RoutePoint
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.roundToLong

// The page functions the scripts below call (`interface Window` in
// webmap/src/bridge.ts), named once for the builders and for
// MapPageContractTest, which finds each one there. Every call is
// feature-detected, so a name that drifts from the page fails silently.
internal object HostFunctions {
    const val UPDATE_CAMERA = "updateCamera"
    const val SET_GOOGLE_MAPS_OPTIONS = "setGoogleMapsOptions"
    const val SET_NORTH_UP = "setNorthUp"
    const val SET_FOLLOW = "setFollow"
    const val SET_FEATURES = "setFeatures"
    const val ON_HOST_RESUME = "onHostResume"
    const val SET_STYLE_URL = "setStyleUrl"
    const val SET_ROUTE = "setRoute"
    const val CLEAR_ROUTE = "clearRoute"
    const val SET_ROUTE_ALTERNATIVES = "setRouteAlternatives"
    const val CLEAR_ROUTE_ALTERNATIVES = "clearRouteAlternatives"
    const val SET_ROUTE_OVERVIEW = "setRouteOverview"
    const val CLEAR_ROUTE_OVERVIEW = "clearRouteOverview"
}

// The updateCamera bridge call: the camera position, the bearing, the camera
// settings of [config] and the marker colour, in the page's argument order.
// The numbers go out as Kotlin's toString writes them; an exponent form such
// as 1.0E-5 is a JS number literal too.
internal fun updateCameraScript(
    camera: RoutePoint,
    bearing: Float,
    config: MapConfig,
    markerColor: String,
): String =
    "window.${HostFunctions.UPDATE_CAMERA} && ${HostFunctions.UPDATE_CAMERA}(" +
        "${camera.latitude}, ${camera.longitude}, $bearing, ${config.zoom}, ${config.tiltDeg}, " +
        "${config.markerPos}, ${config.bottomSafeFraction}, ${config.rightSafeFraction}, " +
        "${config.leftSafeFraction}, '$markerColor')"

// The Google page's map type, by its enum name, and the traffic layer flag.
internal fun setGoogleMapsOptionsScript(
    mapType: GoogleMapType,
    traffic: Boolean,
): String =
    "window.${HostFunctions.SET_GOOGLE_MAPS_OPTIONS} && ${HostFunctions.SET_GOOGLE_MAPS_OPTIONS}(" +
        "'${mapType.name}', $traffic)"

internal fun setNorthUpScript(northUp: Boolean): String =
    "window.${HostFunctions.SET_NORTH_UP} && ${HostFunctions.SET_NORTH_UP}($northUp)"

internal const val SET_FOLLOW_SCRIPT = "window.${HostFunctions.SET_FOLLOW} && ${HostFunctions.SET_FOLLOW}(true)"

// The OSM page's 3D buildings and terrain flags and the buildings' colour.
internal fun setFeaturesScript(
    buildings: Boolean,
    terrain: Boolean,
    buildingColor: String,
): String =
    "window.${HostFunctions.SET_FEATURES} && ${HostFunctions.SET_FEATURES}($buildings, $terrain, '$buildingColor')"

internal const val ON_HOST_RESUME_SCRIPT =
    "window.${HostFunctions.ON_HOST_RESUME} && ${HostFunctions.ON_HOST_RESUME}()"

// The setStyleUrl bridge call for a resolved style: the URL the page loads
// plus the accent palette (empty = no recolour) and the attribution flag. The
// URL is quoted as a JS string literal: a custom style URL is user input, and
// a stray quote in it must not become code.
internal fun setStyleUrlScript(
    url: String,
    accent: AccentMapColors?,
    pageAttribution: Boolean,
): String =
    "window.${HostFunctions.SET_STYLE_URL} && ${HostFunctions.SET_STYLE_URL}(${url.toJsStringLiteral()}, " +
        "'${accent?.background ?: ""}', '${accent?.water ?: ""}', '${accent?.land ?: ""}', " +
        "'${accent?.roadMajor ?: ""}', '${accent?.roadMinor ?: ""}', '${accent?.roadCasing ?: ""}', " +
        "'${accent?.building ?: ""}', '${accent?.label ?: ""}', $pageAttribution)"

// The setRoute bridge call for [points]: a flat [lat, lon, lat, lon, …] number
// array literal, which carries nothing a script could misread, plus the two
// colours (the theme's own hex, quoted like the style push's palette). A route
// the page could not draw — fewer than two points, or a coordinate that is not
// finite or out of range — becomes the clear call: NaN or Infinity would
// otherwise land in the script as identifiers. The page validates the payload
// again (webmap/src/route.ts decodeRoute).
internal fun setRouteScript(
    points: List<RoutePoint>,
    lineColor: String,
    casingColor: String,
): String =
    if (points.size < 2 || !points.all { it.isDrawable() }) {
        CLEAR_ROUTE_SCRIPT
    } else {
        buildString {
            append("window.${HostFunctions.SET_ROUTE} && ${HostFunctions.SET_ROUTE}([")
            points.forEachIndexed { index, point ->
                if (index > 0) append(',')
                appendDegrees(point.latitude).append(',').appendDegrees(point.longitude)
            }
            append("], '")
                .append(lineColor)
                .append("', '")
                .append(casingColor)
                .append("')")
        }
    }

internal const val CLEAR_ROUTE_SCRIPT = "window.${HostFunctions.CLEAR_ROUTE} && ${HostFunctions.CLEAR_ROUTE}()"

// The setRouteAlternatives bridge call for [lines]: one flat lat, lon array per
// route, encoded as setRouteScript encodes the route, plus the colour. A route
// the page could not draw is left out, and with none left the call is the
// clear call (the page validates the payload again: route.ts
// decodeRouteAlternatives).
internal fun setRouteAlternativesScript(
    lines: List<List<RoutePoint>>,
    color: String,
): String =
    lines
        .filter { line -> line.size >= 2 && line.all { it.isDrawable() } }
        .takeIf { it.isNotEmpty() }
        ?.let { drawable ->
            buildString {
                append("window.${HostFunctions.SET_ROUTE_ALTERNATIVES} && ${HostFunctions.SET_ROUTE_ALTERNATIVES}([")
                drawable.forEachIndexed { lineIndex, line ->
                    if (lineIndex > 0) append(',')
                    append('[')
                    line.forEachIndexed { index, point ->
                        if (index > 0) append(',')
                        appendDegrees(point.latitude).append(',').appendDegrees(point.longitude)
                    }
                    append(']')
                }
                append("], '").append(color).append("')")
            }
        } ?: CLEAR_ROUTE_ALTERNATIVES_SCRIPT

internal const val CLEAR_ROUTE_ALTERNATIVES_SCRIPT =
    "window.${HostFunctions.CLEAR_ROUTE_ALTERNATIVES} && ${HostFunctions.CLEAR_ROUTE_ALTERNATIVES}()"

// The setRouteOverview bridge call for [request]: the four side shares to the
// thousandth (under a pixel on any map this launcher draws) and the zoom
// steps. The page validates them again (camera.ts decodeOverviewRequest).
internal fun setRouteOverviewScript(request: RouteOverviewRequest): String =
    listOf(request.top, request.right, request.bottom, request.left)
        .joinToString(separator = ",", postfix = ",${request.zoomSteps})") { it.toShareLiteral() }
        .let { "window.${HostFunctions.SET_ROUTE_OVERVIEW} && window.${HostFunctions.SET_ROUTE_OVERVIEW}($it" }

internal const val CLEAR_ROUTE_OVERVIEW_SCRIPT =
    "window.${HostFunctions.CLEAR_ROUTE_OVERVIEW} && window.${HostFunctions.CLEAR_ROUTE_OVERVIEW}()"

// [this] share in 0..1 cut off at the thousandth, as the shortest decimal: 0,
// 0.1, 0.428, 1. Cut, never rounded: a share is what an overlay covers, and one
// rounded up takes up to a thousandth of the map off the free rectangle, which
// puts a rectangle of exactly the page's minimum under it (overviewFit refuses
// that one, and the overview never shows). Cut the other way the routes may
// reach under an overlay's edge by less than a pixel, inside the page's margin.
//
// The cut is made on the float's own decimal (toBigDecimal reads toString, the
// shortest decimal that names it), so 0.06f goes out as 0.06 although its
// binary value lies just under. Neither BigDecimal nor toPlainString consults
// the device locale, and toPlainString writes no exponent.
//
// A share that is not a number (a map measured at no size) goes out as 0; such
// a map has no rectangle to ask for anyway.
private fun Float.toShareLiteral(): String =
    (if (isNaN()) 0f else coerceIn(0f, 1f))
        .toBigDecimal()
        .setScale(SHARE_DECIMALS, RoundingMode.DOWN)
        .stripTrailingZeros()
        .toPlainString()

private const val SHARE_DECIMALS = 3

private fun RoutePoint.isDrawable() = isRealCoordinate(latitude, longitude)

// [degrees] at six decimals (about 0.1 m), built from the rounded integer
// micro-degrees rather than String.format or Double.toString: the format
// follows the device locale (a decimal comma would split one number into two
// array elements), and toString switches to exponent notation for small values.
private fun StringBuilder.appendDegrees(degrees: Double): StringBuilder {
    val micros = (degrees * MICROS_PER_DEGREE).roundToLong()
    val whole = abs(micros) / MICROS_PER_DEGREE.toLong()
    val fraction = (abs(micros) % MICROS_PER_DEGREE.toLong()).toString().padStart(6, '0')
    return append(if (micros < 0) "-" else "").append(whole).append('.').append(fraction)
}

private const val MICROS_PER_DEGREE = 1_000_000.0

// [this] as a double-quoted JS string literal. Only the URL needs it (the
// palette values are the theme's own hex), so this covers exactly what a URL
// can carry: the backslash, the quote, control characters, and the two Unicode
// line terminators a JS source may not contain unescaped on the WebView floor.
// Hand-rolled rather than org.json: the JVM unit tests run against the Android
// stubs, where JSONObject.quote is a no-op returning null.
internal fun String.toJsStringLiteral(): String =
    map { ch ->
        when {
            ch == '\\' -> "\\\\"
            ch == '"' -> "\\\""
            ch < ' ' || ch == '\u2028' || ch == '\u2029' -> "\\u%04x".format(ch.code)
            else -> ch.toString()
        }
    }.joinToString(separator = "", prefix = "\"", postfix = "\"")
