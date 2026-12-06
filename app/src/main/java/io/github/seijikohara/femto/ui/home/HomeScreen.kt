package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.seijikohara.femto.data.places.ReceivedPlace
import io.github.seijikohara.femto.data.update.UpdateManifest
import io.github.seijikohara.femto.ui.home.components.DashboardScaffold
import io.github.seijikohara.femto.ui.home.components.PreviewDashboardSettings
import io.github.seijikohara.femto.ui.home.components.UpdatePromptDialog
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.video.VideoHost
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun HomeScreen(
    uiState: HomeUiState,
    settings: DashboardSettings,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier = Modifier,
    spectrum: StateFlow<FloatArray?>? = null,
    // The live map's connectivity reading (HomeViewModel.online).
    online: Boolean = true,
    // The build the update prompt asks about (HomeViewModel.updatePrompt), or null.
    updatePrompt: UpdateManifest? = null,
    // Whether one of the host's sheets covers the dashboard (Settings, the
    // assistant, ...).
    sheetOpen: Boolean = false,
    // The video window (VideoViewModel's state), its events, and the player's
    // surface; see DashboardScaffold.
    video: VideoHost = VideoHost(),
    // A place another app sent, waiting for the destination panel (HomeViewModel.receivedPlace).
    receivedPlace: ReceivedPlace? = null,
) = Surface(
    modifier = modifier.fillMaxSize(),
    color = MaterialTheme.colorScheme.background,
) {
    DashboardScaffold(
        uiState = uiState,
        settings = settings,
        onAction = onAction,
        modifier = Modifier.fillMaxSize(),
        spectrum = spectrum,
        online = online,
        video = video,
        receivedPlace = receivedPlace,
    )
    // The update prompt waits while a sheet covers the dashboard. Over Settings
    // it could ask about the very offer the Updates section shows (and records
    // as seen) right then; over any sheet it would cut into what the user is
    // doing there. It shows only while the dashboard is resumed, too (see
    // UpdatePromptDialog on the task snapshot).
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    updatePrompt?.takeIf { lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && !sheetOpen }?.let { update ->
        UpdatePromptDialog(update = update, onAction = onAction, fullscreen = settings.fullscreen)
    }
}

@PreviewLightDark
@Composable
private fun HomeScreenPreview() =
    FemtoTheme {
        HomeScreen(
            uiState = HomeUiState.Initial,
            settings = PreviewDashboardSettings,
            onAction = {},
        )
    }
