package io.github.seijikohara.femto.ui.home.components

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Drift guard for the route overview's names, which span Kotlin and the TypeScript page: the two functions the host
 * calls and the event the page sends back.
 *
 * Every host call is feature-detected (`window.setRouteOverview && …`), so a function renamed on one side only makes
 * the call a silent no-op: the map never shows the overview, and nothing reports why. An event kind renamed on one
 * side lands in the host's unknown-event log, and the zoom buttons never step the overview. Each side's own tests pin
 * only their own literals, so these assertions are the only place that drift becomes visible.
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
        assertTrue("MapEventKind lacks \"$OVERVIEW_EVENT_KIND\": $kinds", "\"$OVERVIEW_EVENT_KIND\"" in kinds)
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
