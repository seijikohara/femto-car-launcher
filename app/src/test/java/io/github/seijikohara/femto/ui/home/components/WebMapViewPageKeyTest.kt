package io.github.seijikohara.femto.ui.home.components

import android.location.Location
import android.os.Looper
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import io.github.seijikohara.femto.data.display.GoogleMapsRendering
import io.github.seijikohara.femto.data.display.MapBackend
import io.github.seijikohara.femto.data.display.MapColorScheme
import io.github.seijikohara.femto.data.display.MapStyleSetting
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
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * [WebMapView]'s page key, field by field: a change of any [LiveMapPageKey] field builds a new page, and a push the host
 * makes after it waits until that page has loaded, then reaches it, and never the page it replaced. A state that gates
 * the pushes on a narrower key than the WebView's keeps the old page's readiness across such a rebuild, so the push goes
 * to a page whose script has not run yet, where it does nothing, and no golden shows it. A new custom style URL is the
 * one change the live page takes in place: no rebuild, and its style push reaches the page on screen. The page is the
 * real WebMapView over a Robolectric WebView, played as WebMapViewOverviewTest plays it.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(shadows = [ScriptRecordingWebView::class])
internal class WebMapViewPageKeyTest(
    private val change: LivePageChange,
) {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val mapConfig = mutableStateOf(change.before)
    private val location = mutableStateOf(Location("test"))

    @After fun endIdle() = rule.endIdle()

    @Test fun `the page is rebuilt exactly when its key changes`() {
        showMap()
        val old = page()
        mapConfig.value = change.after
        settle()
        assertEquals(change.rebuilds, page() !== old)
    }

    @Test fun `a push after the change waits for the page on screen to load, and never reaches the old page`() {
        showMap()
        val old = page()
        val oldScripts = old.evaluatedScripts.size
        mapConfig.value = change.after
        location.value = movedFix()
        // The frames that compose the change first, as a device runs them, then past the style-push debounce.
        settle()
        advancePastDebounce()
        val current = page()
        val beforeLoad = pushes(current)
        current.reportPageLoaded()
        advancePastDebounce()
        val afterLoad = pushes(current)
        val toOld = if (old === current) emptyList() else old.evaluatedScripts.drop(oldScripts)
        assertEquals(
            Triple(if (change.rebuilds) 0 else 1, 1, emptyList()),
            Triple(beforeLoad.size, afterLoad.size, toOld),
        )
    }

    private fun showMap() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FemtoTheme {
                WebMapView(
                    location = location.value,
                    mapConfig = mapConfig.value,
                    onTap = {},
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

    // The distinct pushes of the row's page function that carry what the change or the move sends.
    private fun pushes(page: WebView): List<String> =
        page.evaluatedScripts
            .filter { it.startsWith("window.${change.push} &&") && change.carries in it }
            .distinct()

    // Past WebMapView's style-push debounce, which the style push waits out.
    private fun advancePastDebounce() {
        rule.mainClock.advanceTimeBy(DEBOUNCE_PASSED_MS)
        settle()
    }

    // Runs the bridge's main-thread posts and a few frames, as WebMapViewReloadTest does.
    private fun settle() {
        repeat(SETTLE_FRAMES) {
            shadowOf(Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeByFrame()
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    companion object {
        private const val SETTLE_FRAMES = 3

        // Longer than WebMapView's style-push debounce.
        private const val DEBOUNCE_PASSED_MS = 500L

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun changes(): List<Array<Any>> =
            listOf(
                // A live page's backend never changes alone: the Google page loads only with a key, which the OSM
                // page's key leaves blank, so the switch changes googleKey too, and that field alone would rebuild.
                cameraChange("backend", OsmMap.copy(googleMapsApiKey = GOOGLE_KEY)) {
                    it.copy(backend = MapBackend.GOOGLEMAPS)
                },
                cameraChange("googleKey", GoogleMap) { it.copy(googleMapsApiKey = "$GOOGLE_KEY-corrected") },
                cameraChange("googleMapId", GoogleMap) { it.copy(googleMapsMapId = "test-map-id") },
                cameraChange("googleRendering", GoogleMap) {
                    it.copy(googleMapsRendering = GoogleMapsRendering.VECTOR)
                },
                cameraChange("googleDark", GoogleMap) { it.copy(style = MapStyleSetting.DARK) },
                cameraChange("tileHostOverride", OsmMap) { it.copy(tileHostOverride = OVERRIDE_TILE_HOST) },
                LivePageChange(
                    name = "customStyleUrl",
                    before = customStyleConfig(FIRST_STYLE_URL),
                    after = customStyleConfig(SECOND_STYLE_URL),
                    rebuilds = false,
                    push = "setStyleUrl",
                    carries = SECOND_STYLE_URL.toJsStringLiteral(),
                ),
            ).map { arrayOf<Any>(it) }
    }
}

/**
 * One row: the map before and after a change of one field, whether the change rebuilds the page, and the push that must
 * reach the page on screen: the page function it calls and a part only that push carries.
 */
internal data class LivePageChange(
    val name: String,
    val before: MapConfig,
    val after: MapConfig,
    val rebuilds: Boolean,
    val push: String,
    val carries: String,
) {
    override fun toString(): String = name
}

// A change of one page-key field, then a camera push to the moved fix.
private fun cameraChange(
    name: String,
    before: MapConfig,
    change: (MapConfig) -> MapConfig,
) = LivePageChange(
    name = name,
    before = before,
    after = change(before),
    rebuilds = true,
    push = "updateCamera",
    carries = "$MOVED_LATITUDE, $MOVED_LONGITUDE,",
)

private fun movedFix() =
    Location("test").apply {
        latitude = MOVED_LATITUDE
        longitude = MOVED_LONGITUDE
    }

private const val MOVED_LATITUDE = 35.6895
private const val MOVED_LONGITUDE = 139.6917
private const val GOOGLE_KEY = "test-key"
private const val OVERRIDE_TILE_HOST = "https://tiles.example.test"
private const val FIRST_STYLE_URL = "https://styles.example.test/first/style.json"
private const val SECOND_STYLE_URL = "https://styles.example.test/second/style.json"

// The light context throughout, so only the googleDark row flips the Google page's colour scheme.
private val OsmMap = MapConfig(style = MapStyleSetting.LIGHT)
private val GoogleMap = OsmMap.copy(backend = MapBackend.GOOGLEMAPS, googleMapsApiKey = GOOGLE_KEY)

// Both schemes on the user's hosted style, in the light context.
private fun customStyleConfig(url: String) =
    OsmMap.copy(schemeLight = MapColorScheme.CUSTOM, schemeDark = MapColorScheme.CUSTOM, customStyleUrl = url)
