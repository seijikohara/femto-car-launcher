package io.github.seijikohara.femto.ui.common

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable

/**
 * The activity that hosts the launcher's dialogs, holding the fullscreen choice
 * it applied to its own window. [fullscreen] is snapshot state: the place that
 * applies the setting to the activity window writes it, and every open dialog
 * reads it, so a change reaches the dialogs while they are open.
 */
internal interface FullscreenHost {
    var fullscreen: Boolean
}

/**
 * Make the dialog this is called in follow the host activity's fullscreen
 * choice ([FullscreenHost]), through the same window effect the sheets use. A
 * dialog renders in a window of its own that does not inherit the activity's
 * immersive flags, so without this the navigation bar showed for as long as a
 * dialog was open. Call from inside the dialog's content. A no-op without a
 * host (a preview, a test without the launcher activity).
 */
@Composable
internal fun DialogFullscreenEffect() {
    val host = LocalActivity.current as? FullscreenHost ?: return
    ImmersiveSheetEffect(host.fullscreen)
}
