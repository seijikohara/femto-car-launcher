package io.github.seijikohara.femto.ui.home

import android.os.Looper
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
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
import io.github.seijikohara.femto.ui.home.components.RouteOverviewMinSide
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
 * The dashboard's side of the route overview at the 853 × 512 head unit: what it asks the OSM page to show the route
 * in while the choice card is open, and how the zoom buttons step the overview. The map is the real WebMapView over a
 * Robolectric WebView (the page played as in WebMapViewReloadTest), so the request is read as the page receives it.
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
        panels = PanelVisibility(calendar = false, weather = false, music = false)
        showDashboard()
        val rect = requestedRect()
        val covered = OVERLAYS.filter { rect.overlaps(bounds(it)) }.map { "$it ${bounds(it)}" }
        assertEquals(emptyList(), covered, "the overview $rect")
        assertTrue(minOf(rect.right - rect.left, rect.bottom - rect.top) >= RouteOverviewMinSide - TOLERANCE, "$rect")
    }

    @Test fun `with the info cards shown the route runs under the floating cards, bounded by the docked overlays`() {
        showDashboard()
        val compass = bounds(DashboardTags.COMPASS)
        val controls = bounds(DashboardTags.MAP_CONTROLS)
        // The cards' tag carries the column's outer margins; on the default right-hand side none is on its left.
        val cards = bounds(DashboardTags.CARDS)
        val dock = bounds(DashboardTags.DOCK)
        assertRectEquals(
            DpRect(left = maxOf(compass.right, controls.right), top = 0.dp, right = cards.left, bottom = dock.top),
            requestedRect(),
        )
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

    private fun showDashboard() {
        rule.setContent {
            FemtoTheme {
                Box(modifier = Modifier.size(WIDTH, HEIGHT)) {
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

    // The latest overview request's five arguments: top, right, bottom, left, zoom steps.
    private fun requestedArguments(): List<Float> =
        page()
            .evaluatedScripts
            .mapNotNull { REQUEST.find(it) }
            .last()
            .groupValues[1]
            .split(',')
            .map(String::toFloat)

    // The rectangle the latest request leaves free, in dp of the dashboard (the map fills it).
    private fun requestedRect(): DpRect =
        requestedArguments().let { (top, right, bottom, left) ->
            DpRect(left = WIDTH * left, top = HEIGHT * top, right = WIDTH * (1 - right), bottom = HEIGHT * (1 - bottom))
        }

    private fun requestedZoomSteps(): Int = requestedArguments()[4].toInt()

    private fun bounds(tag: String): DpRect = rule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

    // The shares go out to the thousandth: under a dp of slack at this size.
    private fun DpRect.overlaps(other: DpRect): Boolean =
        left < other.right - TOLERANCE &&
            other.left < right - TOLERANCE &&
            top < other.bottom - TOLERANCE &&
            other.top < bottom - TOLERANCE

    private fun assertRectEquals(
        expected: DpRect,
        actual: DpRect,
    ) = assertTrue(
        listOf(
            expected.left - actual.left,
            expected.top - actual.top,
            expected.right - actual.right,
            expected.bottom - actual.bottom,
        ).all { abs(it.value) <= TOLERANCE.value },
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
        val WIDTH = 853.dp
        val HEIGHT = 512.dp
        val TOLERANCE = 1.dp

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
