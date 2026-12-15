package io.github.seijikohara.femto.ui.host

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.seijikohara.femto.data.common.holdsHomeRole

/**
 * Take the system back that nothing on the dashboard takes, while this app is
 * the default home app. Left to the platform, that back leaves the home screen:
 * Android 13 moves the launcher behind the app used before it, and Android 14
 * and later finish the activity and start it again, which rebuilds the map.
 *
 * As a regular app the launcher leaves back to the platform, so the user can
 * return to their own home app.
 *
 * Compose it before everything else that handles back: the handler composed last
 * goes first, so an open panel still closes.
 */
@Composable
internal fun StayHomeOnBack() {
    val context = LocalContext.current
    // Read at each start: choosing another home app takes the user to Android's settings and back.
    var isHome by remember { mutableStateOf(false) }
    LifecycleStartEffect(context) {
        isHome = context.holdsHomeRole()
        onStopOrDispose { }
    }
    BackHandler(enabled = isHome) { }
}
