package io.github.seijikohara.femto.ui.home

import android.os.Looper
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.toSize
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.UiScale
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.MapPageOverviewRule
import io.github.seijikohara.femto.testfixtures.ScriptRecordingWebView
import io.github.seijikohara.femto.testfixtures.evaluatedScripts
import io.github.seijikohara.femto.testfixtures.reportPageLoaded
import io.github.seijikohara.femto.testfixtures.sendMapEvent
import io.github.seijikohara.femto.testfixtures.webViews
import io.github.seijikohara.femto.ui.home.components.DashboardScaffold
import io.github.seijikohara.femto.ui.home.components.DashboardTags
import io.github.seijikohara.femto.ui.home.components.GlassConfig
import io.github.seijikohara.femto.ui.home.components.MapConfig
import io.github.seijikohara.femto.ui.home.components.OVERVIEW_EVENT_KIND
import io.github.seijikohara.femto.ui.home.components.PanelVisibility
import io.github.seijikohara.femto.ui.home.components.ROUTE_OVERVIEW_MIN_SIDE_CSS_PX
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The dashboard's side of the route overview, at the 853 × 512 head unit unless a test names another display: what it
 * asks the OSM page to show the route in while the choice card is open, and how the zoom buttons step the overview.
 * The map is the real WebMapView over a Robolectric WebView (the page played as in WebMapViewReloadTest), so the
 * request is read as the page receives it.
 *
 * Every length here is in the page's CSS px, one dp of the window's own density: the unit the page judges the
 * rectangle in, and the same at every Display size, which scales the dashboard's dp but not the page's pixels.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = DashboardGeometries.HEAD_UNIT_853X512, shadows = [ScriptRecordingWebView::class])
class RouteOverviewDashboardTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var uiState by mutableStateOf(DashboardFixtures.routeChoiceState)
    private var panels by mutableStateOf(PanelVisibility())
    private val actions = mutableListOf<HomeAction>()

    @Test fun `no overview is asked for without a choice`() {
        uiState = DashboardFixtures.routeState
        showDashboard()
        assertEquals(emptyList(), page().evaluatedScripts.filter { "RouteOverview" in it })
    }

    @Test fun `with the info cards hidden the route is shown clear of every overlay`() {
        panels = NO_INFO_CARDS
        showDashboard()
        val rect = requestedRect()
        assertEquals(emptyList(), overlaysUnder(rect), "the overview $rect")
        assertTrue(minOf(rect.width, rect.height) >= ROUTE_OVERVIEW_MIN_SIDE_CSS_PX - TOLERANCE, "$rect")
    }

    @Test fun `with the info cards shown the route runs under the floating cards, bounded by the docked overlays`() {
        showDashboard()
        val compass = bounds(DashboardTags.COMPASS)
        val controls = bounds(DashboardTags.MAP_CONTROLS)
        // The cards' tag carries the column's outer margins; on the default right-hand side none is on its left.
        val cards = bounds(DashboardTags.CARDS)
        val dock = bounds(DashboardTags.DOCK)
        assertRectEquals(
            Rect(left = maxOf(compass.right, controls.right), top = 0f, right = cards.left, bottom = dock.top),
            requestedRect(),
        )
    }

    // The dashboard's dp shrink to two thirds at the Small size, and the phone in landscape then has a rectangle clear
    // of every overlay that is 137 CSS px tall: over a floor counted in the dashboard's dp, under the page's.
    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_LANDSCAPE_915X412)
    fun `at the Small display size the rectangle asked for is one the page accepts`() {
        showDashboard(UiScale.SMALL)
        assertTrue(pageAcceptsRequest(), "the overview ${requestedRect()} of the map ${mapSize()}")
    }

    // The dashboard's dp grow to four thirds at the Large size, and the head unit's clear rectangle is 184 CSS px
    // wide: over the page's floor, under one counted in the dashboard's dp, which sends the host to the fallback.
    @Test fun `at the Large display size the page accepts the clear rectangle, and the host asks for it`() {
        panels = NO_INFO_CARDS
        showDashboard(UiScale.LARGE)
        val rect = requestedRect()
        assertEquals(
            emptyList<String>() to true,
            overlaysUnder(rect) to pageAcceptsRequest(),
            "the overview $rect of the map ${mapSize()}",
        )
    }

    // The overlays report their bounds only while a choice is open, through a modifier that joins nodes already laid
    // out: each must still learn where its node is, or the rectangle is the whole map.
    @Test fun `a choice opened on a dashboard already shown gets a rectangle clear of every overlay`() {
        uiState = DashboardFixtures.routeState
        panels = NO_INFO_CARDS
        showDashboard()
        uiState = DashboardFixtures.routeChoiceState
        settle()
        val rect = requestedRect()
        assertEquals(emptyList(), overlaysUnder(rect), "the overview $rect")
    }

    @Test fun `the zoom buttons step the overview only while the page shows it`() {
        showDashboard()
        tap(R.string.map_zoom_in_desc)
        assertEquals(listOf<HomeAction>(HomeAction.AdjustMapZoom(1)), zoomActions(), "before the overview shows")
        reportOverviewShown()
        tap(R.string.map_zoom_in_desc)
        tap(R.string.map_zoom_in_desc)
        tap(R.string.map_zoom_out_desc)
        assertEquals(1, requestedZoomSteps())
        assertEquals(listOf<HomeAction>(HomeAction.AdjustMapZoom(1)), zoomActions(), "the persisted zoom is untouched")
    }

    @Test fun `the zoom steps start from 0 for a new choice`() {
        showDashboard()
        reportOverviewShown()
        tap(R.string.map_zoom_in_desc)
        tap(R.string.map_zoom_in_desc)
        assertEquals(2, requestedZoomSteps())
        uiState =
            uiState.copy(
                activeRoute = uiState.activeRoute?.copy(choice = uiState.activeRoute?.choice?.copy(session = 2L)),
            )
        settle()
        assertEquals(0, requestedZoomSteps())
    }

    // The dashboard over the whole window, which the test's qualifiers size.
    private fun showDashboard(uiScale: UiScale = UiScale.MEDIUM) {
        rule.setContent {
            FemtoTheme(uiScale = uiScale) {
                DashboardScaffold(
                    uiState = uiState,
                    is24Hour = true,
                    showClockSeconds = true,
                    speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                    temperatureUnit = TemperatureUnit.CELSIUS,
                    mapConfig = MapConfig(),
                    panels = panels,
                    glassConfig = GlassConfig(),
                    onAction = { actions += it },
                    modifier = Modifier.fillMaxSize(),
                    clock = DashboardFixtures.fixedClock,
                )
            }
        }
        settle()
        page().reportPageLoaded()
        settle()
    }

    private fun page(): WebView =
        rule.activity.window.decorView
            .webViews()
            .single()

    private fun reportOverviewShown() {
        page().sendMapEvent(OVERVIEW_EVENT_KIND, "true")
        settle()
    }

    private fun tap(description: Int) {
        rule.onNodeWithContentDescription(rule.activity.getString(description)).performClick()
        rule.waitForIdle()
    }

    private fun zoomActions(): List<HomeAction> = actions.filterIsInstance<HomeAction.AdjustMapZoom>()

    // The latest overview request's five arguments, as the page's numbers: top, right, bottom, left, zoom steps.
    private fun requestedArguments(): List<Double> =
        page().evaluatedScripts.let { scripts ->
            checkNotNull(scripts.mapNotNull { REQUEST.find(it) }.lastOrNull()) { "no overview request among $scripts" }
                .groupValues[1]
                .split(',')
                .map(String::toDouble)
        }

    // The map as the page measures it. The map fills the dashboard and the dashboard the composition's root, whose
    // size is read here: Robolectric never lays the WebView itself out.
    private fun mapSize(): Size =
        rule
            .onRoot()
            .fetchSemanticsNode()
            .size
            .toSize() / cssPx()

    // The rectangle the latest request leaves free (the map fills the dashboard from its top left corner).
    private fun requestedRect(): Rect =
        mapSize().let { map ->
            requestedArguments().map(Double::toFloat).let { (top, right, bottom, left) ->
                Rect(
                    left = map.width * left,
                    top = map.height * top,
                    right = map.width * (1 - right),
                    bottom = map.height * (1 - bottom),
                )
            }
        }

    private fun requestedZoomSteps(): Int = requestedArguments()[4].toInt()

    // The page's verdict on the latest request, by its own rule and never by the host's floor.
    private fun pageAcceptsRequest(): Boolean =
        mapSize().let { map ->
            requestedArguments().let { (top, right, bottom, left) ->
                MapPageOverviewRule.accepts(map.width.toDouble(), map.height.toDouble(), top, right, bottom, left)
            }
        }

    // The device pixels in a CSS px of the page: the window's density, without the Display size.
    private fun cssPx(): Float = rule.activity.resources.displayMetrics.density

    // The node's place in the dashboard, unclipped. Not the test API's dp bounds, which count in the dp of the
    // Display size the node is laid out at.
    private fun bounds(tag: String): Rect =
        rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().let { node ->
            Rect(node.positionInRoot / cssPx(), node.size.toSize() / cssPx())
        }

    private fun overlaysUnder(rect: Rect): List<String> =
        OVERLAYS.filter { rect.overlapsBeyondTolerance(bounds(it)) }.map { "$it ${bounds(it)}" }

    // The shares go out to the thousandth: under a pixel of slack at these sizes.
    private fun Rect.overlapsBeyondTolerance(other: Rect): Boolean =
        left < other.right - TOLERANCE &&
            other.left < right - TOLERANCE &&
            top < other.bottom - TOLERANCE &&
            other.top < bottom - TOLERANCE

    private fun assertRectEquals(
        expected: Rect,
        actual: Rect,
    ) = assertTrue(
        listOf(
            expected.left - actual.left,
            expected.top - actual.top,
            expected.right - actual.right,
            expected.bottom - actual.bottom,
        ).all { abs(it) <= TOLERANCE },
        "expected $expected, got $actual",
    )

    // Runs the bridge's main-thread posts, then lets the composition settle.
    private fun settle() {
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
    }

    private companion object {
        const val TOLERANCE = 1f

        val NO_INFO_CARDS = PanelVisibility(calendar = false, weather = false, music = false)

        // Every overlay a clear rectangle keeps off, at the head unit without the info cards or a video.
        val OVERLAYS =
            listOf(
                DashboardTags.COMPASS,
                DashboardTags.MAP_CONTROLS,
                DashboardTags.CLOCK,
                DashboardTags.SPEED,
                DashboardTags.ROUTE_CHOICE,
                DashboardTags.DOCK,
            )
        val REQUEST = Regex("""^window\.setRouteOverview && window\.setRouteOverview\(([^)]*)\)$""")
    }
}
