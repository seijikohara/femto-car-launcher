package io.github.seijikohara.femto.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * Run [action] once each time the caller enters composition, and not again when
 * the activity is recreated with the caller still shown.
 *
 * A sheet's view model outlives the sheet, so a sheet that must open fresh sends
 * its reset from here. A plain `LaunchedEffect(Unit)` would also fire after a
 * rotation and throw away what the user was doing on the still-open sheet; the
 * saved flag survives the recreation and holds the action back, while a new
 * opening starts with no saved state and runs it again.
 */
@Composable
internal fun OncePerOpening(action: () -> Unit) {
    var done by rememberSaveable { mutableStateOf(false) }
    val currentAction by rememberUpdatedState(action)
    LaunchedEffect(Unit) {
        if (!done) {
            done = true
            currentAction()
        }
    }
}
