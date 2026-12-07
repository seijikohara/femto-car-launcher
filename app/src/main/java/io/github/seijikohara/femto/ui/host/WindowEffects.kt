package io.github.seijikohara.femto.ui.host

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import io.github.seijikohara.femto.data.display.FullscreenSetting
import io.github.seijikohara.femto.data.display.OrientationSetting
import io.github.seijikohara.femto.ui.common.FullscreenHost
import io.github.seijikohara.femto.ui.common.applyFullscreen

/**
 * Apply the persisted orientation choice to the launcher's Activity. A null
 * [orientation] (not loaded yet) applies nothing, so the Activity keeps the
 * requestedOrientation it already has.
 */
@Composable
internal fun SystemOrientationEffect(orientation: OrientationSetting?) {
    val activity = LocalActivity.current ?: return
    LaunchedEffect(orientation) {
        orientation?.let { activity.applyOrientation(it) }
    }
}

/**
 * Drive the launcher Activity's window from the display settings: the system
 * bars from [fullscreen], the screen-on flag from [keepScreenOn] and the bar
 * icon contrast from [darkTheme].
 */
@Composable
internal fun SystemWindowEffects(
    fullscreen: FullscreenSetting,
    keepScreenOn: Boolean,
    darkTheme: Boolean,
) {
    val activity = LocalActivity.current ?: return
    // Drive the system bars from the persisted fullscreen choice. This
    // fires only on a setting change; the focus listener below handles the
    // focus-regain case.
    LaunchedEffect(fullscreen) {
        activity.applyFullscreen(fullscreen)
    }
    LaunchedEffect(keepScreenOn) {
        activity.applyKeepScreenOn(keepScreenOn)
    }
    LaunchedEffect(darkTheme) {
        activity.applyBarIconContrast(darkTheme)
    }
    // Returning from another Activity (e.g. an external app) restores the
    // system bars even when fullscreen is on. Re-hide them once focus returns.
    val currentFullscreen by rememberUpdatedState(fullscreen)
    val view = LocalView.current
    DisposableEffect(view) {
        val listener =
            ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
                if (hasFocus && currentFullscreen == FullscreenSetting.ON) {
                    activity.applyFullscreen(FullscreenSetting.ON)
                }
            }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        // Read the observer from the view again instead of keeping a
        // reference: removing from an observer that is no longer alive throws,
        // and the view always answers with a live one.
        onDispose { view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
    }
}

// Hide or show both the status and navigation bars per the fullscreen choice.
// ON uses the transient-swipe behaviour so the bars reappear on a swipe and
// auto-hide again, matching an immersive-sticky launcher experience. The
// applied choice is also recorded on the host, which the dialogs it hosts
// follow (DialogFullscreenEffect), so the applied value has this one home.
private fun Activity.applyFullscreen(setting: FullscreenSetting) {
    val on = setting == FullscreenSetting.ON
    WindowCompat.getInsetsController(window, window.decorView).applyFullscreen(on)
    (this as? FullscreenHost)?.fullscreen = on
}

// Dark or light icons in the status / navigation bars, driven from the theme
// the app actually composed.
//
// enableEdgeToEdge() resolves this once, at Activity creation, from the system
// configuration — which is wrong twice over. It ignores a user ThemeMode
// override (forcing DARK on a light system left dark icons on a dark bar), and
// since uiMode is now handled without a relaunch (see AndroidManifest), a
// system flip would otherwise leave the icons on the theme they started with.
private fun Activity.applyBarIconContrast(darkTheme: Boolean) {
    WindowCompat.getInsetsController(window, window.decorView).apply {
        isAppearanceLightStatusBars = !darkTheme
        isAppearanceLightNavigationBars = !darkTheme
    }
}

// Keep the panel lit while the launcher is foreground. Unlike the system bars
// this survives focus changes, so it needs no re-apply on a focus regain.
private fun Activity.applyKeepScreenOn(enabled: Boolean) {
    if (enabled) {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } else {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

// SENSOR_* variants (not the plain LANDSCAPE/PORTRAIT) so a forced axis still
// follows 180-degree flips — some head units are mounted inverted.
private fun Activity.applyOrientation(setting: OrientationSetting) {
    requestedOrientation =
        when (setting) {
            OrientationSetting.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            OrientationSetting.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationSetting.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
}
