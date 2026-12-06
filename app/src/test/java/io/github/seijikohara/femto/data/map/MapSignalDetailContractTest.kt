package io.github.seijikohara.femto.data.map

import io.github.seijikohara.femto.data.map.MapRuntimeSignals.GoogleLens
import io.github.seijikohara.femto.data.map.MapRuntimeSignals.LensStatus
import io.github.seijikohara.femto.data.map.MapRuntimeSignals.PageFrames
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Drift guard for the `frames` and `lens` details the map page writes and [MapRuntimeSignals] parses.
 *
 * The host drops a detail it cannot read, on purpose and without a log, so a malformed sample never replaces a good
 * one. A key renamed on one side alone therefore only leaves the MAP diagnostics with no frame figures or no lens state.
 * Each side's own tests pin only their own literals, so these assertions are the only place that drift becomes visible.
 */
class MapSignalDetailContractTest {
    // Gradle runs unit tests with the module directory as the working directory.
    private val bridge = File("../webmap/src/bridge.ts").readText()
    private val googleMaps = File("../webmap/src/backends/googlemaps.ts").readText()

    @Test fun `the host reads the page's frame sample with the figures it carries`() {
        // A positive sample count: the host rejects the page's empty burst on purpose.
        val detail = filled(FRAME_DETAIL.capture(bridge), listOf("33", "66", "30"))
        assertEquals(
            "detail \"$detail\"",
            PageFrames(medianMs = 33, worstMs = 66, sampledFrames = 30, elapsedRealtimeMs = 0L),
            MapRuntimeSignals.pageFramesFrom(detail, elapsedRealtimeMs = 0L),
        )
    }

    @Test fun `the host reads every lens state the page reports`() {
        val details =
            REPORT_LENS
                .findAll(googleMaps)
                .flatMap { call -> DETAIL_LITERAL.findAll(call.groupValues[1]) }
                .map { literal -> filled(literal.groupValues[1].ifEmpty { literal.groupValues[2] }, LENS_VALUES) }
                .toSet()
        assertEquals(
            "details $details",
            setOf(
                GoogleLens(LensStatus.MEASURED, source = "webgl", fovyDeg = 27.3),
                GoogleLens(LensStatus.UNMEASURED, source = "webgl", fovyDeg = null),
                GoogleLens(LensStatus.UNUSED, source = null, fovyDeg = null),
            ),
            details.map(MapRuntimeSignals::googleLensFrom).toSet(),
        )
    }

    // The template with its placeholders replaced by [values], in order.
    private fun filled(
        template: String,
        values: List<String>,
    ): String = values.iterator().let { next -> PLACEHOLDER.replace(template) { next.next() } }

    private fun Regex.capture(text: String): String =
        checkNotNull(find(text)) { "no match for $pattern" }.groupValues[1]

    private companion object {
        // The source and the field of view a measured lens reports, in the order the page writes them.
        val LENS_VALUES = listOf("webgl", "27.3")

        val FRAME_DETAIL = Regex("""function frameSampleDetail\([^)]*\): string \{[\s\S]*?return `([^`]*)`;""")
        val REPORT_LENS = Regex("""(?<!function )reportLens\(([\s\S]*?)\);""")
        val DETAIL_LITERAL = Regex("""`([^`]*)`|"([^"]*)"""")
        val PLACEHOLDER = Regex("""\$\{[^}]*}""")
    }
}
