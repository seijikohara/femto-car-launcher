package io.github.seijikohara.femto.ui.common

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/**
 * Run [action] when the caller leaves composition because it was dismissed, and
 * not when the activity is recreated with the caller still shown.
 *
 * A recreation (a rotation) disposes the caller too, but the caller comes
 * straight back on the same activity-scoped view model, which still holds and
 * shows what the user was doing; only a real dismissal may drop it.
 */
@Composable
internal fun OnDismissal(action: () -> Unit) {
    val activity = LocalActivity.current
    val currentAction by rememberUpdatedState(action)
    DisposableEffect(Unit) {
        onDispose {
            if (activity?.isChangingConfigurations != true) currentAction()
        }
    }
}
