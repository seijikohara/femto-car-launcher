package io.github.seijikohara.femto.ui.common

import android.view.View
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Make the host [ModalBottomSheet][androidx.compose.material3.ModalBottomSheet]'s
 * or dialog's own window follow the launcher's [fullscreen] choice. A modal sheet
 * or dialog renders in a separate window that does not inherit the Activity's
 * immersive flags, so without this the launcher's fullscreen visibly drops — the
 * status / navigation bars reappear — for as long as it is open
 * (`SystemWindowEffects` only governs the Activity window). The window follows
 * the choice live: turning fullscreen off while the window is open (the Settings
 * sheet holds the switch) shows its bars at once instead of when it closes.
 *
 * Call from inside the sheet's or dialog's content so [LocalView] resolves to its
 * window. A no-op when no sheet/dialog window is found (e.g. a preview).
 */
@Composable
internal fun ImmersiveSheetEffect(fullscreen: Boolean) {
    val view = LocalView.current
    // Keyed on fullscreen so a toggle while the window is open re-applies.
    LaunchedEffect(view, fullscreen) {
        val window = view.dialogWindowOrNull() ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).applyFullscreen(fullscreen)
    }
}

/**
 * Hide the status and navigation bars with the transient-swipe behaviour (a swipe
 * reveals them briefly, then they auto-hide) when [fullscreen] is on, and show
 * them when it is off. The launcher's fullscreen SSOT, shared between the
 * Activity window ([MainActivity][io.github.seijikohara.femto.MainActivity])
 * and the modal-sheet and dialog windows ([ImmersiveSheetEffect]) so all stay in
 * step.
 */
internal fun WindowInsetsControllerCompat.applyFullscreen(fullscreen: Boolean) {
    if (fullscreen) {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    } else {
        show(WindowInsetsCompat.Type.systemBars())
    }
}

// Walk up to the modal-sheet / dialog window host, which exposes its Window
// through DialogWindowProvider.
private fun View.dialogWindowOrNull(): Window? {
    var ancestor = parent
    while (ancestor != null) {
        if (ancestor is DialogWindowProvider) return ancestor.window
        ancestor = ancestor.parent
    }
    return null
}
