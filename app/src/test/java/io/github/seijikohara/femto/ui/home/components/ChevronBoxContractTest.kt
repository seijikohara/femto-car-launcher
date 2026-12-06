package io.github.seijikohara.femto.ui.home.components

import io.github.seijikohara.femto.testfixtures.ChevronViewBoxSize
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Drift guard for the vehicle chevron's box, which the map page draws and the host restates: `#self-marker`'s svg in
 * `webmap/index.html` against [ChevronHalfBox] (the reach the route cards keep clear of) and the dashboard fixture's
 * [ChevronViewBoxSize] (the still chevron the goldens draw in its place).
 *
 * The host cannot read the page at run time, so a marker resized on the page alone lets the cards overlap it, and the
 * fixture keeps drawing the old chevron, so the goldens agree with the wrong value. These assertions are the only place
 * that drift becomes visible.
 */
class ChevronBoxContractTest {
    // Gradle runs unit tests with the module directory as the working directory.
    private val svg =
        checkNotNull(SELF_MARKER_SVG.find(File("../webmap/index.html").readText())) {
            "webmap/index.html has no #self-marker svg"
        }.groupValues[1]

    @Test fun `the page draws the chevron in the box the host keeps clear`() {
        val box = (ChevronHalfBox * 2).value
        assertEquals(listOf(box, box), listOf(attribute("width"), attribute("height")).map(String::toFloat))
    }

    @Test fun `the page's chevron view box is the one the fixture scales`() {
        assertEquals(
            listOf(0f, 0f, ChevronViewBoxSize, ChevronViewBoxSize),
            attribute("viewBox").split(' ').map(String::toFloat),
        )
    }

    private fun attribute(name: String): String =
        checkNotNull(Regex("""\b$name="([^"]+)"""").find(svg)) { "the #self-marker svg has no $name" }.groupValues[1]

    private companion object {
        val SELF_MARKER_SVG = Regex("""id="self-marker"[\s\S]*?<svg\b([^>]*)>""")
    }
}
