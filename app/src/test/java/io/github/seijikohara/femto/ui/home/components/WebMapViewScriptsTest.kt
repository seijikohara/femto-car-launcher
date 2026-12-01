package io.github.seijikohara.femto.ui.home.components

import android.location.Location
import android.os.Looper
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.seijikohara.femto.data.display.AccentColor
import io.github.seijikohara.femto.data.display.GoogleMapType
import io.github.seijikohara.femto.data.display.MapBackend
import io.github.seijikohara.femto.data.display.MapStyleSetting
import io.github.seijikohara.femto.testfixtures.FakeLifecycleOwner
import io.github.seijikohara.femto.testfixtures.ScriptRecordingWebView
import io.github.seijikohara.femto.testfixtures.endIdle
import io.github.seijikohara.femto.testfixtures.evaluatedScripts
import io.github.seijikohara.femto.testfixtures.reportPageLoaded
import io.github.seijikohara.femto.testfixtures.webViews
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * Byte-for-byte pins of the scripts [WebMapView] writes inline in its effects, as the page receives them: the camera,
 * the Google options, north-up, the recenter, the OSM features and the host's resume, plus the two route-overview
 * calls, whose builders spell the page function out on `window` twice where the others name it bare. A feature-detected
 * call with a wrong name or a swapped argument does nothing visible, so only a pin catches it. The page is the real
 * WebMapView over a Robolectric WebView, played as WebMapViewOverviewTest plays it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ScriptRecordingWebView::class])
class WebMapViewScriptsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val host = FakeLifecycleOwner()
    private val mapConfig = mutableStateOf(MapConfig(style = MapStyleSetting.LIGHT))
    private val recenterNonce = mutableIntStateOf(0)
    private val overview = mutableStateOf<RouteOverviewRequest?>(null)

    // A fix with a course, so the camera carries its own bearing.
    private val fix =
        Location("test").apply {
            latitude = 35.681236
            longitude = 139.767125
            bearing = 90.5f
        }

    @After fun endIdle() = rule.endIdle()

    @Test fun `the camera push carries the fix, the bearing and the camera settings in order`() {
        mapConfig.value =
            MapConfig(
                style = MapStyleSetting.LIGHT,
                zoom = 15,
                tiltDeg = 45,
                markerPos = 62,
                bottomSafeFraction = 0.25f,
                rightSafeFraction = 0.375f,
                leftSafeFraction = 0.125f,
            )
        showMap()
        assertEquals(
            listOf(
                "window.updateCamera && updateCamera(35.681236, 139.767125, 90.5, 15, 45, 62, 0.25, 0.375, 0.125, " +
                    "'#515D8C')",
            ),
            calls("updateCamera"),
        )
    }

    @Test fun `the Google page gets the map type by name and the traffic flag`() {
        mapConfig.value =
            MapConfig(
                style = MapStyleSetting.LIGHT,
                backend = MapBackend.GOOGLEMAPS,
                googleMapsApiKey = "test-key",
                googleMapsMapType = GoogleMapType.SATELLITE,
                googleMapsTraffic = true,
            )
        showMap()
        assertEquals(
            listOf("window.setGoogleMapsOptions && setGoogleMapsOptions('SATELLITE', true)"),
            calls("setGoogleMapsOptions"),
        )
    }

    @Test fun `north-up goes as a bare flag`() {
        mapConfig.value = MapConfig(style = MapStyleSetting.LIGHT, northUp = true)
        showMap()
        assertEquals(listOf("window.setNorthUp && setNorthUp(true)"), calls("setNorthUp"))
    }

    @Test fun `a recenter tap re-attaches the follow camera`() {
        showMap()
        recenterNonce.intValue = 1
        settle()
        assertEquals(listOf("window.setFollow && setFollow(true)"), calls("setFollow"))
    }

    @Test fun `the OSM features carry buildings, terrain and the building colour in order`() {
        mapConfig.value = MapConfig(style = MapStyleSetting.LIGHT, buildings3d = true, terrain = false)
        showMap()
        // Past the style-push debounce the features push waits out.
        rule.mainClock.advanceTimeBy(DEBOUNCE_PASSED_MS)
        settle()
        assertEquals(listOf("window.setFeatures && setFeatures(true, false, '#E2E1ED')"), calls("setFeatures"))
    }

    @Test fun `a return to the launcher nudges the page`() {
        showMap()
        host.moveTo(Lifecycle.State.CREATED)
        settle()
        host.moveTo(Lifecycle.State.RESUMED)
        settle()
        assertEquals(listOf("window.onHostResume && onHostResume()"), calls("onHostResume"))
    }

    @Test fun `the overview calls name the page function on window`() {
        overview.value = RouteOverviewRequest(top = 0.1f, right = 0.428f, bottom = 0.2f, left = 0f, session = 1L)
        showMap()
        overview.value = null
        settle()
        assertEquals(
            listOf(
                "window.setRouteOverview && window.setRouteOverview(0.1,0.428,0.2,0,0)",
                "window.clearRouteOverview && window.clearRouteOverview()",
            ),
            page().evaluatedScripts.filter { "RouteOverview" in it },
        )
    }

    private fun showMap() {
        host.moveTo(Lifecycle.State.RESUMED)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides host) {
                FemtoTheme(accent = AccentColor.BLUE, darkTheme = false) {
                    WebMapView(
                        location = fix,
                        mapConfig = mapConfig.value,
                        onTap = {},
                        recenterNonce = recenterNonce.intValue,
                        route = MapRouteLayer(overview = overview.value),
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

    // Every distinct script that calls the page function [name], in the order first evaluated: a push repeated with
    // the same state is the same pin.
    private fun calls(name: String): List<String> =
        page().evaluatedScripts.filter { it.startsWith("window.$name &&") }.distinct()

    // Runs the bridge's main-thread posts and a few frames, as WebMapViewReloadTest does.
    private fun settle() {
        repeat(SETTLE_FRAMES) {
            shadowOf(Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeByFrame()
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private companion object {
        const val SETTLE_FRAMES = 3

        // Longer than WebMapView's style-push debounce.
        const val DEBOUNCE_PASSED_MS = 500L
    }
}
