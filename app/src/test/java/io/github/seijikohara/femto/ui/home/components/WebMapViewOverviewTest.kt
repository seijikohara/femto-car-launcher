package io.github.seijikohara.femto.ui.home.components

import android.location.Location
import android.os.Looper
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import io.github.seijikohara.femto.data.display.MapBackend
import io.github.seijikohara.femto.testfixtures.ScriptRecordingWebView
import io.github.seijikohara.femto.testfixtures.evaluatedScripts
import io.github.seijikohara.femto.testfixtures.reportPageLoaded
import io.github.seijikohara.femto.testfixtures.sendMapEvent
import io.github.seijikohara.femto.testfixtures.webViews
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * [WebMapView]'s side of the route overview: the request goes to a ready OSM page and again on each change, the clear
 * when the request goes away, the backend switches or a new choice starts, and the page's `overview` event reaches
 * the callback. The page is the real WebMapView over a Robolectric WebView, played as WebMapViewReloadTest plays it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], shadows = [ScriptRecordingWebView::class])
class WebMapViewOverviewTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val request = mutableStateOf<RouteOverviewRequest?>(REQUEST)
    private val mapConfig = mutableStateOf(MapConfig())
    private val shown = mutableListOf<Boolean>()

    @Test fun `a ready page gets the request, and a changed request again`() {
        showMap()
        assertEquals(listOf(setRouteOverviewScript(REQUEST)), overviewScripts())
        request.value = REQUEST.copy(zoomSteps = 1)
        settle()
        assertEquals(listOf(REQUEST, REQUEST.copy(zoomSteps = 1)).map(::setRouteOverviewScript), overviewScripts())
    }

    @Test fun `nothing goes to a page that is not ready yet`() {
        showMap(loaded = false)
        assertEquals(emptyList(), overviewScripts())
        page().reportPageLoaded()
        settle()
        assertEquals(listOf(setRouteOverviewScript(REQUEST)), overviewScripts())
    }

    @Test fun `the request going away clears the overview`() {
        showMap()
        request.value = null
        settle()
        assertEquals(CLEAR_ROUTE_OVERVIEW_SCRIPT, overviewScripts().last())
    }

    @Test fun `a new choice clears the old overview before the new one is set`() {
        showMap()
        request.value = REQUEST.copy(session = 2L)
        settle()
        assertEquals(
            listOf(setRouteOverviewScript(REQUEST), CLEAR_ROUTE_OVERVIEW_SCRIPT, setRouteOverviewScript(REQUEST)),
            overviewScripts(),
        )
    }

    @Test fun `a switch to the Google page clears the overview on the OSM page`() {
        showMap()
        val osm = page()
        mapConfig.value = MapConfig(backend = MapBackend.GOOGLEMAPS, googleMapsApiKey = "test-key")
        settle()
        assertEquals(CLEAR_ROUTE_OVERVIEW_SCRIPT, overviewScripts(osm).last())
    }

    @Test fun `the page's overview event reaches the callback`() {
        showMap()
        // A fresh page shows no overview before it reports one.
        assertEquals(listOf(false), shown.distinct())
        shown.clear()
        page().sendMapEvent(OVERVIEW_EVENT_KIND, "true")
        settle()
        page().sendMapEvent(OVERVIEW_EVENT_KIND, "false")
        settle()
        assertEquals(listOf(true, false), shown)
    }

    private fun showMap(loaded: Boolean = true) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FemtoTheme {
                WebMapView(
                    location = Location("test"),
                    mapConfig = mapConfig.value,
                    onTap = {},
                    routeOverview = request.value,
                    onOverviewChange = { shown += it },
                )
            }
        }
        settle()
        if (loaded) {
            page().reportPageLoaded()
            settle()
        }
    }

    private fun page(): WebView =
        rule.activity.window.decorView
            .webViews()
            .single()

    // The overview calls among everything the host evaluated on [page].
    private fun overviewScripts(page: WebView = page()): List<String> =
        page.evaluatedScripts.filter { "RouteOverview" in it }

    // Runs the bridge's main-thread posts and a few frames, as WebMapViewReloadTest does.
    private fun settle() {
        repeat(SETTLE_FRAMES) {
            shadowOf(Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeByFrame()
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private companion object {
        val REQUEST = RouteOverviewRequest(top = 0.1f, right = 0.428f, bottom = 0.2f, left = 0f, session = 1L)
        const val SETTLE_FRAMES = 3
    }
}
