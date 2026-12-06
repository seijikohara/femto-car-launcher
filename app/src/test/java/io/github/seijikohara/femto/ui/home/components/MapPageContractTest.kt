package io.github.seijikohara.femto.ui.home.components

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import androidx.compose.runtime.mutableIntStateOf
import io.github.seijikohara.femto.data.diagnostics.FactHealth
import io.github.seijikohara.femto.data.diagnostics.health
import io.github.seijikohara.femto.data.diagnostics.webViewFactsFrom
import io.github.seijikohara.femto.data.display.DEFAULT_MAP_ZOOM
import io.github.seijikohara.femto.data.display.GoogleMapType
import io.github.seijikohara.femto.data.display.GoogleMapsRendering
import io.github.seijikohara.femto.data.display.MAX_MAP_ZOOM
import io.github.seijikohara.femto.data.display.MapBackend
import io.github.seijikohara.femto.data.location.LOCATION_STALE_THRESHOLD_MS
import io.github.seijikohara.femto.data.routing.RoutePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Drift guard for the names and values the Kotlin host and the TypeScript map page must agree on: the backend names in
 * the page URL, the event kinds the page reports, the functions the host calls with their argument counts, the bridge
 * object and its getters, the enum names that cross the bridge, the camera constants both sides apply, the WebView
 * floor, the terrain default and the long-press detail.
 *
 * None of these fails loudly on one side alone. The page resolves an unknown backend to OSM, the host logs an unknown
 * event kind and drops it, every host call is feature-detected (`window.f && f(…)`) and every getter read falls back
 * to a default, and the arguments are positional, so a rename or a swap only makes something silently not happen. Each
 * side's own tests pin only their own literals, so these assertions are the only place that drift becomes visible.
 * The route overview's share stays in [RouteOverviewContractTest].
 */
class MapPageContractTest {
    private val bridge = repoFile("webmap/src/bridge.ts").readText()
    private val camera = repoFile("webmap/src/camera.ts").readText()
    private val googleMaps = repoFile("webmap/src/backends/googlemaps.ts").readText()

    @Test fun `the page knows exactly the backend names the host loads it with`() {
        val pageBackends = QUOTED.values(MAP_BACKENDS.capture(repoFile("webmap/src/backend-name.ts").readText()))
        assertEquals(pageBackends, MapBackend.entries.map { mapPageUrl(it).substringAfter("?backend=") }.toSet())
    }

    @Test fun `the page's event kinds are exactly the host's`() {
        assertEquals(QUOTED.values(EVENT_KINDS.capture(bridge)), constantValues(MapEventKinds::class.java))
    }

    @Test fun `the host's scripts call exactly its named page functions`() {
        assertEquals(constantValues(HostFunctions::class.java), hostCalls.keys)
    }

    @Test fun `the page declares each function the host calls, with the arguments the host passes`() {
        val pageFunctions =
            WINDOW_FUNCTION
                .findAll(LINE_COMMENT.replace(WINDOW_INTERFACE.capture(bridge), ""))
                .associate { it.groupValues[1] to parameterCount(it.groupValues[2]) }
        hostCalls.forEach { (name, arguments) ->
            assertEquals("webmap/src/bridge.ts: parameters of window.$name", arguments, pageFunctions[name])
        }
    }

    @Test fun `the page's bridge members are exactly the host's, with the same parameter counts`() {
        val pageMembers =
            repoFile("webmap/src")
                .walkTopDown()
                .filter { it.isFile && it.name.endsWith(".ts") && !it.name.endsWith(".test.ts") }
                .flatMap { source -> FEMTO_BRIDGE.findAll(source.readText()).map { it.groupValues[1] } }
                .flatMap { members -> BRIDGE_MEMBER.findAll(LINE_COMMENT.replace(members, "")) }
                .associate { it.groupValues[1] to parameterCount(it.groupValues[2]) }
        val hostMembers =
            LiveMapBridge::class.java.methods
                .filter { it.isAnnotationPresent(JavascriptInterface::class.java) }
                .associate { it.name to it.parameterCount }
        assertEquals(pageMembers, hostMembers)
    }

    @Test fun `the page reads and reports through the bridge object the host registers`() {
        val name =
            BRIDGE_REGISTRATION.capture(
                repoFile(
                    "app/src/main/java/io/github/seijikohara/femto/ui/home/components/LiveMapWebView.kt",
                ).readText(),
            )
        assertTrue(
            "webmap/src/bridge.ts declares no window.$name",
            Regex("""\n\s+$name\?: FemtoBridge;""").containsMatchIn(WINDOW_INTERFACE.capture(bridge)),
        )
        assertTrue("webmap/src/bridge.ts reports through no window.$name", "window.$name?.onMapEvent(" in bridge)
    }

    @Test fun `the page maps exactly the host's Google map type names`() {
        val mapTypeIds = MAP_TYPE_IDS.capture(repoFile("webmap/src/backends/googlemaps-types.ts").readText())
        assertEquals(MAP_TYPE_KEY.values(mapTypeIds), GoogleMapType.entries.map { it.name }.toSet())
    }

    @Test fun `the page reads the rendering by the host's enum names`() {
        val pageRenderings = RENDERING_LITERAL.values(googleMaps)
        assertTrue("webmap/src/backends/googlemaps.ts compares the rendering with no name", pageRenderings.isNotEmpty())
        assertEquals(emptySet<String>(), pageRenderings - GoogleMapsRendering.entries.map { it.name }.toSet())
    }

    @Test fun `the page falls back to a colour scheme the host sends`() {
        val hostSchemes = listOf(false, true).map { googleDark -> colorSchemeFor(googleDark) }.toSet()
        val pageFallback = COLOR_SCHEME_FALLBACK.capture(googleMaps)
        assertTrue("$pageFallback is not one of $hostSchemes", pageFallback in hostSchemes)
    }

    @Test fun `the page ages a fix at the host's stale threshold`() {
        assertEquals(LOCATION_STALE_THRESHOLD_MS, cameraConstant("LOCATION_STALE_THRESHOLD_MS"))
    }

    @Test fun `the follow camera's deepest zoom is the host's zoom bound`() {
        assertEquals(MAX_MAP_ZOOM.toLong(), cameraConstant("FOLLOW_MAX_ZOOM"))
    }

    @Test fun `the page's fallback zoom is the host's default zoom`() {
        assertEquals(DEFAULT_MAP_ZOOM.toLong(), cameraConstant("DEFAULT_FOLLOW_ZOOM"))
    }

    @Test fun `the diagnostics floor is the page's build target`() {
        val target = BUILD_TARGET.capture(repoFile("webmap/vite.config.ts").readText()).toInt()
        assertEquals(
            "Chromium $target, then ${target - 1}, against the diagnostics floor",
            listOf(FactHealth.OK, FactHealth.WARNING),
            listOf(target, target - 1).map(::chromiumMajorHealth),
        )
    }

    @Test fun `the page's terrain default is the build's`() {
        assertEquals(
            TERRAIN_DEFAULT.capture(repoFile("app/build.gradle.kts").readText()),
            TERRAIN_FALLBACK.capture(repoFile("webmap/src/style.ts").readText()),
        )
    }

    @Test fun `the host reads the page's long-press detail as the point it names`() {
        val shape = LONG_PRESS_DETAIL.find(repoFile("webmap/src/long-press.ts").readText())
        checkNotNull(shape) { "webmap/src/long-press.ts: no longPressDetail(latitude, longitude) template" }
        val (latitudeName, longitudeName, template) = shape.destructured
        val values = mapOf(latitudeName to "35.681236", longitudeName to "139.767125")
        val detail =
            TO_FIXED.replace(template) { field ->
                BigDecimal(values.getValue(field.groupValues[1]))
                    .setScale(field.groupValues[2].toInt(), RoundingMode.HALF_UP)
                    .toPlainString()
            }
        assertEquals("detail \"$detail\"", RoutePoint(35.681236, 139.767125), longPressPointOrNull(detail))
    }

    // Each script the host evaluates, by the page function it calls, with the number of arguments it passes. Both
    // feature-detection forms count: `window.f && f(` and the overview's `window.f && window.f(`.
    private val hostCalls: Map<String, Int> =
        listOf(
            updateCameraScript(RoutePoint(35.0, 139.0), bearing = 90f, config = MapConfig(), markerColor = COLOR),
            setGoogleMapsOptionsScript(GoogleMapType.ROADMAP, traffic = true),
            setNorthUpScript(northUp = true),
            SET_FOLLOW_SCRIPT,
            setFeaturesScript(buildings = true, terrain = true, buildingColor = COLOR),
            ON_HOST_RESUME_SCRIPT,
            setStyleUrlScript("https://tiles.example/style.json", accent = null, pageAttribution = false),
            setRouteScript(ROUTE, lineColor = COLOR, casingColor = COLOR),
            CLEAR_ROUTE_SCRIPT,
            setRouteAlternativesScript(listOf(ROUTE, ROUTE), color = COLOR),
            CLEAR_ROUTE_ALTERNATIVES_SCRIPT,
            setRouteOverviewScript(RouteOverviewRequest(top = 0f, right = 0f, bottom = 0f, left = 0f)),
            CLEAR_ROUTE_OVERVIEW_SCRIPT,
        ).associate { script ->
            val call = checkNotNull(CALL.matchEntire(script)) { "not a feature-detected call: $script" }
            call.groupValues[1] to argumentCount(call.groupValues[2])
        }

    // The arguments of a script's call: string literals and array literals count as one each.
    private fun argumentCount(arguments: String): Int =
        generateSequence(JS_STRING.replace(arguments, "s")) { flat ->
            INNERMOST_ARRAY.replace(flat, "a").takeIf { it != flat }
        }.last()
            .let { flat -> if (flat.isBlank()) 0 else flat.count { it == ',' } + 1 }

    // The parameters of a TypeScript signature; a trailing comma adds none.
    private fun parameterCount(parameters: String): Int = parameters.split(',').count { it.isNotBlank() }

    // A whole-number `export const` of camera.ts, with or without digit separators.
    private fun cameraConstant(name: String): Long =
        Regex("""export const $name = ([\d_]+);""")
            .capture(camera)
            .replace("_", "")
            .toLong()

    private fun chromiumMajorHealth(major: Int): FactHealth =
        webViewFactsFrom(packageLabel = null, versionName = "$major.0.0.0", userAgent = null)
            .single { it.label == "Chromium major" }
            .health

    private fun colorSchemeFor(googleDark: Boolean): String =
        LiveMapBridge(
            tileHosts = emptyList(),
            tileHostRotation = mutableIntStateOf(0),
            currentStyleUrl = { "" },
            mapConfig = MapConfig(backend = MapBackend.GOOGLEMAPS),
            googleDark = googleDark,
            googleMapsBackend = true,
            mapPage = 0L,
            mainHandler = Handler(Looper.getMainLooper()),
            reactions =
                Proxy.newProxyInstance(
                    LiveMapBridge.Reactions::class.java.classLoader,
                    arrayOf(LiveMapBridge.Reactions::class.java),
                ) { _, _, _ -> null } as LiveMapBridge.Reactions,
        ).googleMapsColorScheme()

    // The values of an object's `const val` strings.
    private fun constantValues(holder: Class<*>): Set<String> =
        holder.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .map { it.get(null) as String }
            .toSet()

    // Gradle runs unit tests with the module directory as the working directory.
    private fun repoFile(path: String): File = File("../$path")

    private fun Regex.capture(text: String): String =
        checkNotNull(find(text)) { "no match for $pattern" }.groupValues[1]

    private fun Regex.values(text: String): Set<String> = findAll(text).map { it.groupValues[1] }.toSet()

    private companion object {
        const val COLOR = "#336699"
        val ROUTE = listOf(RoutePoint(35.0, 139.0), RoutePoint(35.001, 139.001))

        val CALL = Regex("""window\.(\w+) && (?:window\.)?\1\((.*)\)""", RegexOption.DOT_MATCHES_ALL)
        val JS_STRING = Regex("""'(?:[^'\\]|\\.)*'|"(?:[^"\\]|\\.)*"""")
        val INNERMOST_ARRAY = Regex("""\[[^\[\]]*]""")
        val LINE_COMMENT = Regex("""//[^\n]*""")
        val QUOTED = Regex(""""([^"]+)"""")

        val MAP_BACKENDS = Regex("""const MAP_BACKENDS = \[([^\]]*)]""")
        val EVENT_KINDS = Regex("""export type MapEventKind\s*=([^;]+);""")
        val WINDOW_INTERFACE = Regex("""interface Window \{([\s\S]*?)\n\s*}""")
        val WINDOW_FUNCTION = Regex("""(\w+)\??:\s*\(([^)]*)\)\s*=>""")
        val FEMTO_BRIDGE = Regex("""interface FemtoBridge \{([\s\S]*?)\n\s*}""")
        val BRIDGE_MEMBER = Regex("""(\w+)\??\(([^)]*)\)\s*:""")
        val BRIDGE_REGISTRATION = Regex("""addJavascriptInterface\(.*, "(\w+)"\)""")
        val MAP_TYPE_IDS = Regex("""export const MAP_TYPE_IDS[^=]*= \{([^}]*)}""")
        val MAP_TYPE_KEY = Regex("""(\w+):""")
        val RENDERING_LITERAL = Regex("""(?:rendering === |googleMapsRendering\?\.\(\) \?\? )"(\w+)"""")
        val COLOR_SCHEME_FALLBACK = Regex("""googleMapsColorScheme\?\.\(\) \?\? "(\w+)"""")
        val BUILD_TARGET = Regex("""target: "chrome(\d+)"""")
        val TERRAIN_DEFAULT = Regex(""""MAP_TERRAIN_TILEJSON_URL" to "([^"]+)"""")
        val TERRAIN_FALLBACK = Regex("""export const DEFAULT_TERRAIN_TILEJSON_URL = "([^"]+)";""")
        val LONG_PRESS_DETAIL =
            Regex("""function longPressDetail\((\w+): number, (\w+): number\): string \{\s*return `([^`]*)`;""")
        val TO_FIXED = Regex("""\$\{(\w+)\.toFixed\((\d+)\)}""")
    }
}
