package io.github.seijikohara.femto.ui.home.components

import io.github.seijikohara.femto.testfixtures.MapPageOverviewRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Drift guard for what the route overview shares between Kotlin and the TypeScript page: the two functions the host
 * calls, the event the page sends back, and the shortest rectangle the two sides take.
 *
 * Every host call is feature-detected (`window.setRouteOverview && …`), so a function renamed on one side only makes
 * the call a silent no-op: the map never shows the overview, and nothing reports why. An event kind renamed on one
 * side lands in the host's unknown-event log, and the zoom buttons never step the overview. A floor changed on one side
 * only either has the host ask for rectangles the page refuses, again showing nothing, or has it fall back where the
 * page would have fitted the routes. Each side's own tests pin only their own literals, so these assertions are the
 * only place that drift becomes visible.
 */
class RouteOverviewContractTest {
    private val bridge = File("../webmap/src/bridge.ts").readText()

    @Test fun `the page declares the function the host's overview call names`() {
        assertDeclared(
            calledFunction(setRouteOverviewScript(RouteOverviewRequest(top = 0f, right = 0f, bottom = 0f, left = 0f))),
        )
    }

    @Test fun `the page declares the function the host's clear call names`() {
        assertDeclared(calledFunction(CLEAR_ROUTE_OVERVIEW_SCRIPT))
    }

    @Test fun `the page's event kinds include the one the host reads for the overview`() {
        val kinds = EVENT_KINDS
            .find(bridge)
            ?.groupValues
            ?.get(1)
            .orEmpty()
        assertTrue("MapEventKind lacks \"${MapEventKinds.OVERVIEW}\": $kinds", "\"${MapEventKinds.OVERVIEW}\"" in kinds)
    }

    @Test fun `the host's shortest side is the page's minimum with its margin on both sides`() {
        assertEquals(
            "webmap/src/camera.ts: OVERVIEW_MIN_FREE_PX + 2 × OVERVIEW_MARGIN_PX, against ROUTE_OVERVIEW_MIN_SIDE_CSS_PX",
            MapPageOverviewRule.minFreePx + 2 * MapPageOverviewRule.marginPx,
            ROUTE_OVERVIEW_MIN_SIDE_CSS_PX,
        )
    }

    // The function a host script feature-detects and calls: `window.<name> && window.<name>(`.
    private fun calledFunction(script: String): String =
        checkNotNull(CALL.find(script)) { "not a feature-detected call: $script" }.groupValues[1]

    // Declared as a property of the Window interface the host drives.
    private fun assertDeclared(name: String) =
        assertTrue("webmap/src/bridge.ts declares no window.$name", Regex("""\n\s+$name: \(""").containsMatchIn(bridge))

    private companion object {
        val CALL = Regex("""^window\.(\w+) && window\.\1\(""")
        val EVENT_KINDS = Regex("""export type MapEventKind\s*=([^;]+);""")
    }
}
