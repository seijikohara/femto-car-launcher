package io.github.seijikohara.femto.testfixtures

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.ComposeTestRule
import io.github.seijikohara.femto.data.display.MapBackend
import io.github.seijikohara.femto.ui.home.components.LiveMapWebViewClient
import io.github.seijikohara.femto.ui.home.components.MapConfig
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowWebView

/**
 * The map page's side of the bridge for Robolectric tests of the host: Robolectric's WebView runs no script, so a
 * test plays the page. It sends the page's events through the `femtoBridge` the host registered, reports the page
 * loaded, and reads what the host evaluated, which [ScriptRecordingWebView] keeps in order (Robolectric's own shadow
 * keeps only the last script).
 *
 * A script the host evaluates with a result callback gets its result as a real page gives it: posted to the main
 * thread, so behind every event already sent. A test that plays a page still busy with a script sets [holdResults] and
 * sends the events that script causes before it calls [deliverResults].
 */
@Implements(WebView::class)
class ScriptRecordingWebView : ShadowWebView() {
    val scripts = mutableListOf<String>()

    /** Keep the scripts' results back until [deliverResults]: the page has not finished them yet. */
    var holdResults = false
    private val heldResults = mutableListOf<ValueCallback<String>>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Implementation
    public override fun evaluateJavascript(
        script: String?,
        callback: ValueCallback<String>?,
    ) {
        script?.let(scripts::add)
        super.evaluateJavascript(script, callback)
        callback?.let { if (holdResults) heldResults += it else post(it) }
    }

    /** The page finished every script whose result was held: post the results, in order. */
    fun deliverResults() {
        heldResults.forEach(::post)
        heldResults.clear()
    }

    // The host's scripts are calls it reads no value from: JavaScript's `undefined`, which arrives as "null".
    private fun post(callback: ValueCallback<String>) {
        mainHandler.post { callback.onReceiveValue("null") }
    }
}

/** This page's recording shadow; the test class must install [ScriptRecordingWebView]. */
internal val WebView.recording: ScriptRecordingWebView
    get() = shadowOf(this) as ScriptRecordingWebView

/** Every script the host evaluated on this page, in order; the test class must install [ScriptRecordingWebView]. */
internal val WebView.evaluatedScripts: List<String>
    get() = recording.scripts

/** Every WebView under this view. */
internal fun View.webViews(): List<WebView> =
    when (this) {
        is WebView -> listOf(this)
        is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).webViews() }
        else -> emptyList()
    }

/** An event as the page sends it, through the bridge object the host registered on this page. */
internal fun WebView.sendMapEvent(
    kind: String,
    detail: String,
) {
    val bridge = shadowOf(this).getJavascriptInterface("femtoBridge")
    bridge.javaClass
        .getMethod("onMapEvent", String::class.java, String::class.java)
        .invoke(bridge, kind, detail)
}

/** The page script has run (onPageFinished), which Robolectric's WebView never reports by itself. */
internal fun WebView.reportPageLoaded() =
    (shadowOf(this).webViewClient as LiveMapWebViewClient).onPageFinished(this, shadowOf(this).lastLoadedUrl)

/** Every map page on screen in this activity: one, or none while a notice stands in its place. */
internal fun ComponentActivity.mapPages(): List<WebView> = window.decorView.webViews()

/**
 * The frames [settleMapPage] runs: one to recompose on the new state, one for the effects that recomposition starts,
 * and one for the state those effects write.
 */
internal const val MAP_PAGE_SETTLE_FRAMES = 3

/** Run the bridge's main-thread posts and [frames] frames of the test clock, as the map page needs after an event. */
internal fun ComposeTestRule.settleMapPage(frames: Int = MAP_PAGE_SETTLE_FRAMES) {
    repeat(frames) {
        shadowOf(Looper.getMainLooper()).idle()
        mainClock.advanceTimeByFrame()
    }
    shadowOf(Looper.getMainLooper()).idle()
}

/** The route overview calls among everything the host evaluated on this page: requests and clears, in order. */
internal val WebView.overviewScripts: List<String>
    get() = evaluatedScripts.filter { "RouteOverview" in it }

/** A Google Maps backend config with a placeholder key, for tests that need the Google page. */
internal val GoogleMapsTestConfig = MapConfig(backend = MapBackend.GOOGLEMAPS, googleMapsApiKey = "test-key")
