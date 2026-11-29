package io.github.seijikohara.femto.testfixtures

import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebView
import io.github.seijikohara.femto.ui.home.components.LiveMapWebViewClient
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowWebView

/**
 * The map page's side of the bridge for Robolectric tests of the host: Robolectric's WebView runs no script, so a
 * test plays the page. It sends the page's events through the `femtoBridge` the host registered, reports the page
 * loaded, and reads what the host evaluated, which [ScriptRecordingWebView] keeps in order (Robolectric's own shadow
 * keeps only the last script).
 */
@Implements(WebView::class)
class ScriptRecordingWebView : ShadowWebView() {
    val scripts = mutableListOf<String>()

    @Implementation
    public override fun evaluateJavascript(
        script: String?,
        callback: ValueCallback<String>?,
    ) {
        script?.let(scripts::add)
        super.evaluateJavascript(script, callback)
    }
}

/** Every script the host evaluated on this page, in order; the test class must install [ScriptRecordingWebView]. */
internal val WebView.evaluatedScripts: List<String>
    get() = (shadowOf(this) as ScriptRecordingWebView).scripts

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
