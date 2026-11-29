package io.github.seijikohara.femto.ui.home.components

import io.github.seijikohara.femto.data.routing.RoutePoint
import org.junit.Test
import java.util.Locale
import kotlin.test.assertEquals

class RouteScriptTest {
    @Test fun `the route goes out as a flat lat, lon array at six decimals with both colours`() {
        assertEquals(
            "window.setRoute && setRoute([35.681236,139.767125,-33.868800,151.209300], '#3367D6', '#FFFFFF')",
            setRouteScript(
                listOf(RoutePoint(35.681236, 139.767125), RoutePoint(-33.8688, 151.2093)),
                lineColor = LINE,
                casingColor = CASING,
            ),
        )
    }

    @Test fun `small coordinates stay plain decimals, never exponent notation`() {
        assertEquals(
            "window.setRoute && setRoute([0.000010,-0.000020,0.000000,180.000000], '#3367D6', '#FFFFFF')",
            setRouteScript(
                listOf(RoutePoint(0.00001, -0.00002), RoutePoint(-0.0000004, 180.0)),
                lineColor = LINE,
                casingColor = CASING,
            ),
        )
    }

    @Test fun `the device locale never changes the numbers`() {
        val points = listOf(RoutePoint(48.137154, 11.576124), RoutePoint(48.2, 11.6))
        val expected = setRouteScript(points, lineColor = LINE, casingColor = CASING)
        val original = Locale.getDefault()
        try {
            // A decimal comma, and Arabic-Indic digits.
            listOf(Locale.GERMANY, Locale.forLanguageTag("ar-EG")).forEach { locale ->
                Locale.setDefault(locale)
                assertEquals(expected, setRouteScript(points, lineColor = LINE, casingColor = CASING), "$locale")
            }
        } finally {
            Locale.setDefault(original)
        }
        assertEquals(
            "window.setRoute && setRoute([48.137154,11.576124,48.200000,11.600000], '#3367D6', '#FFFFFF')",
            expected,
        )
    }

    @Test fun `a non-finite coordinate clears the route instead of reaching the script`() {
        listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { bad ->
            assertEquals(
                CLEAR_ROUTE_SCRIPT,
                setRouteScript(
                    listOf(RoutePoint(35.68, 139.76), RoutePoint(bad, 139.7), RoutePoint(35.7, 139.7)),
                    lineColor = LINE,
                    casingColor = CASING,
                ),
                "$bad",
            )
        }
    }

    @Test fun `an out-of-range coordinate clears the route`() {
        listOf(RoutePoint(90.5, 0.0), RoutePoint(0.0, -180.5)).forEach { bad ->
            assertEquals(
                CLEAR_ROUTE_SCRIPT,
                setRouteScript(listOf(RoutePoint(0.0, 0.0), bad), lineColor = LINE, casingColor = CASING),
                "$bad",
            )
        }
    }

    @Test fun `fewer than two points clear the route`() {
        listOf(emptyList(), listOf(RoutePoint(35.68, 139.76))).forEach { points ->
            assertEquals(CLEAR_ROUTE_SCRIPT, setRouteScript(points, lineColor = LINE, casingColor = CASING))
        }
    }

    @Test fun `the alternatives go out as one flat lat, lon array per route with their colour`() {
        assertEquals(
            "window.setRouteAlternatives && setRouteAlternatives(" +
                "[[35.681236,139.767125,35.689500,139.691700],[0.000010,-0.000020,0.500000,0.500000]], '#79747E')",
            setRouteAlternativesScript(
                listOf(
                    listOf(RoutePoint(35.681236, 139.767125), RoutePoint(35.6895, 139.6917)),
                    listOf(RoutePoint(0.00001, -0.00002), RoutePoint(0.5, 0.5)),
                ),
                color = MUTED,
            ),
        )
    }

    @Test fun `an alternative the page could not draw is left out`() {
        assertEquals(
            "window.setRouteAlternatives && setRouteAlternatives([[35.680000,139.760000,35.700000,139.700000]], " +
                "'#79747E')",
            setRouteAlternativesScript(
                listOf(
                    listOf(RoutePoint(35.68, 139.76), RoutePoint(Double.NaN, 139.7)),
                    listOf(RoutePoint(35.68, 139.76)),
                    listOf(RoutePoint(35.68, 139.76), RoutePoint(35.7, 139.7)),
                ),
                color = MUTED,
            ),
        )
    }

    @Test fun `no drawable alternative clears them`() {
        listOf(emptyList(), listOf(listOf(RoutePoint(0.0, 0.0), RoutePoint(91.0, 0.0)))).forEach { lines ->
            assertEquals(CLEAR_ROUTE_ALTERNATIVES_SCRIPT, setRouteAlternativesScript(lines, color = MUTED))
        }
    }

    @Test fun `the overview goes out as its four shares at the shortest decimal and its zoom steps`() {
        assertEquals(
            "window.setRouteOverview && window.setRouteOverview(0.1,0.428,0.2,0,0)",
            setRouteOverviewScript(RouteOverviewRequest(top = 0.1f, right = 0.428f, bottom = 0.2f, left = 0f)),
        )
    }

    @Test fun `the overview's shares are cut at the thousandth, not rounded, and stay within the map`() {
        assertEquals(
            "window.setRouteOverview && window.setRouteOverview(0.333,1,0.666,0.05,-3)",
            setRouteOverviewScript(
                RouteOverviewRequest(top = 1f / 3f, right = 1.2f, bottom = 2f / 3f, left = 0.0504f, zoomSteps = -3),
            ),
        )
    }

    @Test fun `a share just under a thousandth goes out as the one below, a tiny one as 0 with no exponent`() {
        assertEquals(
            "window.setRouteOverview && window.setRouteOverview(0.428,0.999,0,0,0)",
            setRouteOverviewScript(
                RouteOverviewRequest(top = 0.4289f, right = 0.9999f, bottom = 0.0009f, left = 0.00001f),
            ),
        )
    }

    // An inset sent larger than measured shrinks the free rectangle, and the page
    // refuses one that falls under its minimum (camera.ts overviewFit).
    @Test fun `no share goes out above itself or a thousandth or more under`() {
        val shares = (0..SHARE_SAMPLES).map { it / SHARE_SAMPLES.toFloat() }
        val off = shares.filter { share -> sentShare(share).let { it > share || share - it >= 0.001f } }
        assertEquals(emptyList(), off)
    }

    // The float nearest a thousandth may lie just under it (0.06f does); the cut
    // must not take that for 0.059.
    @Test fun `every thousandth goes out as itself`() {
        val off = (0..1000).filter { sentShare(it / 1000f) != it / 1000f }
        assertEquals(emptyList(), off)
    }

    @Test fun `the device locale never changes the overview's numbers`() {
        val request = RouteOverviewRequest(top = 0.125f, right = 0.4f, bottom = 0.06f, left = 0f, zoomSteps = 2)
        val original = Locale.getDefault()
        try {
            listOf(Locale.GERMANY, Locale.forLanguageTag("ar-EG")).forEach { locale ->
                Locale.setDefault(locale)
                assertEquals(
                    "window.setRouteOverview && window.setRouteOverview(0.125,0.4,0.06,0,2)",
                    setRouteOverviewScript(request),
                    "$locale",
                )
            }
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test fun `the overview clears with the page's own call`() {
        assertEquals("window.clearRouteOverview && window.clearRouteOverview()", CLEAR_ROUTE_OVERVIEW_SCRIPT)
    }

    // The top share of the call for [share], as the float the host would have had to hold to send it.
    private fun sentShare(share: Float): Float =
        setRouteOverviewScript(RouteOverviewRequest(top = share, right = 0f, bottom = 0f, left = 0f))
            .substringAfter("setRouteOverview(")
            .substringBefore(',')
            .toFloat()
}

// A prime, so the samples fall on no thousandth but 0 and 1.
private const val SHARE_SAMPLES = 7919

private const val LINE = "#3367D6"
private const val CASING = "#FFFFFF"
private const val MUTED = "#79747E"
