package io.github.seijikohara.femto.ui.home

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DockWidth
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.ui.home.components.DockConfig
import io.github.seijikohara.femto.ui.home.components.GlassConfig
import io.github.seijikohara.femto.ui.home.components.MapConfig
import io.github.seijikohara.femto.ui.home.components.PanelVisibility
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.video.VideoAction
import io.github.seijikohara.femto.ui.video.VideoHost
import io.github.seijikohara.femto.ui.video.VideoSurface
import io.github.seijikohara.femto.ui.video.VideoViewModel
import io.github.seijikohara.femto.ui.video.VideoViewModelFactory
import io.github.seijikohara.femto.ui.video.rememberVideoPicker

@Composable
internal fun HomeRoute(
    is24Hour: Boolean,
    showClockSeconds: Boolean,
    speedUnit: SpeedUnit,
    temperatureUnit: TemperatureUnit,
    mapConfig: MapConfig,
    panels: PanelVisibility,
    glassConfig: GlassConfig,
    onEvent: (HomeEvent) -> Unit,
    modifier: Modifier = Modifier,
    dockPosition: DockPosition = DockPosition.BOTTOM,
    dockWidth: DockWidth = DockWidth.COMPACT,
    dockConfig: DockConfig = DockConfig(),
    driverSide: DriverSide = DriverSide.RIGHT,
    calendarDateOnly: Boolean = false,
    musicShowAlbum: Boolean = true,
    musicShowArt: Boolean = true,
    sheetOpen: Boolean = false,
    fullscreen: Boolean = false,
    // Called once for each place another app sends, as the destination panel opens on it: the host's sheets are
    // windows above the dashboard and would hide the panel, so the host closes them here.
    onReceivePlace: () -> Unit = {},
) {
    val context = LocalContext.current
    val viewModel: HomeViewModel =
        viewModel(factory = HomeViewModelFactory(context.applicationContext as Application))
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by viewModel.online.collectAsStateWithLifecycle()
    val updatePrompt by viewModel.updatePrompt.collectAsStateWithLifecycle()
    val receivedPlace by viewModel.receivedPlace.collectAsStateWithLifecycle()
    val currentOnReceivePlace by rememberUpdatedState(onReceivePlace)
    // Keyed on the value the dashboard opens the panel on, so the sheets close as the panel opens; once the panel
    // holds the place the inbox is empty, and a recreated dashboard closes nothing.
    LaunchedEffect(receivedPlace) {
        if (receivedPlace != null) currentOnReceivePlace()
    }
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event -> currentOnEvent(event) }
    }
    // The video window's player lives in its own ViewModel, so playback
    // outlives the composition while the launcher is off screen. Building it
    // builds no player: ExoPlayer comes with the first file the window loads.
    val videoViewModel: VideoViewModel =
        viewModel(factory = VideoViewModelFactory(context.applicationContext as Application))
    val video by videoViewModel.uiState.collectAsStateWithLifecycle()
    val videoPictureVisible by videoViewModel.pictureVisible.collectAsStateWithLifecycle()
    val pickVideo = rememberVideoPicker { uri -> videoViewModel.onAction(VideoAction.FilePicked(uri)) }
    val onVideoAction: (VideoAction) -> Unit = { action ->
        if (action == VideoAction.PickFile) pickVideo() else videoViewModel.onAction(action)
    }
    val videoSurface: @Composable (Modifier) -> Unit =
        remember(videoViewModel) {
            { surfaceModifier -> VideoSurface(host = videoViewModel.surfaceHost, modifier = surfaceModifier) }
        }
    HomeScreen(
        uiState = uiState,
        is24Hour = is24Hour,
        showClockSeconds = showClockSeconds,
        speedUnit = speedUnit,
        temperatureUnit = temperatureUnit,
        mapConfig = mapConfig,
        panels = panels,
        glassConfig = glassConfig,
        onAction = viewModel::onAction,
        modifier = modifier,
        dockPosition = dockPosition,
        dockWidth = dockWidth,
        dockConfig = dockConfig,
        driverSide = driverSide,
        calendarDateOnly = calendarDateOnly,
        musicShowAlbum = musicShowAlbum,
        musicShowArt = musicShowArt,
        spectrum = viewModel.audioSpectrum,
        online = online,
        updatePrompt = updatePrompt,
        sheetOpen = sheetOpen,
        fullscreen = fullscreen,
        // Built each composition, not remembered: a data class of stable fields
        // compares by equals, so an unchanged host still lets the dashboard skip.
        video =
            VideoHost(
                state = video,
                pictureVisible = videoPictureVisible,
                onAction = onVideoAction,
                surface = videoSurface,
            ),
        receivedPlace = receivedPlace,
    )
}
