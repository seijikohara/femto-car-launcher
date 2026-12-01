package io.github.seijikohara.femto.ui.video

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * What the dashboard's video window and its full panel take from their host
 * (issue #390): the window's [state] (VideoViewModel.uiState), the motion
 * gate's verdict for the picture ([pictureVisible],
 * VideoViewModel.pictureVisible), where they report their events
 * ([onAction]), and the player's [surface]. The defaults are the window off,
 * so a dashboard that does not show it lays out as before.
 */
internal data class VideoHost(
    val state: VideoUiState = VideoUiState.Off,
    val pictureVisible: Boolean = false,
    val onAction: (VideoAction) -> Unit = {},
    val surface: @Composable (Modifier) -> Unit = {},
)
