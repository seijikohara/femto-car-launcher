package io.github.seijikohara.femto.ui.home.components

import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import dev.chrisbanes.haze.HazeState
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.ReceivedPlace
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.destination.DestinationRoute
import io.github.seijikohara.femto.ui.destination.LastFix
import io.github.seijikohara.femto.ui.drawer.AppsPanelRoute
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.home.HomeUiState
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.Motion
import io.github.seijikohara.femto.ui.video.VideoHost
import io.github.seijikohara.femto.ui.video.VideoUiState
import kotlinx.coroutines.flow.StateFlow

// The dashboard's eight maximize panels, each filling the overlay box inside
// outerPad. DashboardOverlays calls this after its inner outside-tap catcher,
// so the panels draw over the catcher and every other overlay.
@Composable
internal fun DashboardPanelHosts(
    uiState: HomeUiState,
    is24Hour: Boolean,
    speedUnit: SpeedUnit,
    temperatureUnit: TemperatureUnit,
    glassConfig: GlassConfig,
    outerPad: Dp,
    hazeState: HazeState,
    onAction: (HomeAction) -> Unit,
    nowPlayingExpanded: Boolean,
    onCloseNowPlaying: () -> Unit,
    calendarExpanded: Boolean,
    onCloseCalendar: () -> Unit,
    weatherExpanded: Boolean,
    onCloseWeather: () -> Unit,
    infoExpanded: Boolean,
    onCloseInfo: () -> Unit,
    tripExpanded: Boolean,
    onCloseTrip: () -> Unit,
    video: VideoHost,
    // The video window's last state while it was on (see DashboardOverlays,
    // which the window shares it with).
    lastVideo: VideoUiState,
    fullscreen: Boolean,
    videoExpanded: Boolean,
    onCloseVideo: () -> Unit,
    appsExpanded: Boolean,
    onCloseApps: () -> Unit,
    destinationExpanded: Boolean,
    onCloseDestination: () -> Unit,
    mapPick: PlaceTarget.Point?,
    onConsumeMapPick: () -> Unit,
    receivedPlace: ReceivedPlace?,
    spectrum: StateFlow<FloatArray?>?,
    musicShowAlbum: Boolean,
    musicShowArt: Boolean,
) {
    // Render-caches for the exit animations, derived from uiState (which panel
    // is open lives in DashboardScaffold). Hold the last live value so
    // the collapse still renders content when the backing data goes null the
    // same frame the panel starts fading out, rather than flashing empty
    // mid-exit.
    val expandedNowPlaying = (uiState.musicState as? MusicCardState.Playing)?.nowPlaying
    val panelNowPlaying = Motion.rememberLastNonNull(expandedNowPlaying)
    val expandedCalendar = uiState.calendar?.takeIf { it.hasAgenda }
    val panelCalendar = Motion.rememberLastNonNull(expandedCalendar)
    val expandedWeather = uiState.weather
    val panelWeather = Motion.rememberLastNonNull(expandedWeather)

    // Drawn after (over) the cards but before the dock, which is a later
    // sibling of this Box — so the panel reaches exactly to the dock edge,
    // the map blurs through the glass, and the dock stays operable. The
    // maximize/minimize fades with a subtle scale so the panel grows into
    // place rather than popping; the exit renders panelNowPlaying so a
    // session ending mid-collapse still fades its last frame.
    Motion.Presence(
        visible = nowPlayingExpanded && expandedNowPlaying != null,
        modifier = Modifier.fillMaxSize().padding(outerPad),
    ) {
        panelNowPlaying?.let { nowPlaying ->
            NowPlayingPanel(
                nowPlaying = nowPlaying,
                onCommand = { command -> onAction(HomeAction.Music(command)) },
                onLaunchSource = { packageName -> onAction(HomeAction.LaunchMusicSource(packageName)) },
                onClose = onCloseNowPlaying,
                hazeState = hazeState,
                glassConfig = glassConfig,
                spectrum = spectrum,
                showAlbum = musicShowAlbum,
                showArt = musicShowArt,
                modifier = Modifier.fillMaxSize(),
                // Same motion gate as the card below it: the panel's lines
                // scroll while parked and rest as an ellipsis once moving.
                stationary = uiState.tripState.stationary,
            )
        }
    }

    Motion.Presence(
        visible = calendarExpanded && expandedCalendar != null,
        modifier = Modifier.fillMaxSize().padding(outerPad),
    ) {
        panelCalendar?.let { snapshot ->
            CalendarPanel(
                snapshot = snapshot,
                is24Hour = is24Hour,
                onOpenExternal = { onAction(HomeAction.OpenCalendar) },
                onClose = onCloseCalendar,
                hazeState = hazeState,
                glassConfig = glassConfig,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    Motion.Presence(
        visible = weatherExpanded && expandedWeather != null,
        modifier = Modifier.fillMaxSize().padding(outerPad),
    ) {
        panelWeather?.let { snapshot ->
            WeatherPanel(
                snapshot = snapshot,
                temperatureUnit = temperatureUnit,
                speedUnit = speedUnit,
                is24Hour = is24Hour,
                onOpenExternal = { onAction(HomeAction.OpenWeather) },
                onClose = onCloseWeather,
                onOpenLicenses = { onAction(HomeAction.OpenLicenses) },
                hazeState = hazeState,
                glassConfig = glassConfig,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    // Like the apps panel it needs no "has data" gate: with nothing sent, the
    // panel shows the card's empty state.
    Motion.Presence(
        visible = infoExpanded,
        modifier = Modifier.fillMaxSize().padding(outerPad),
    ) {
        InfoPanel(
            snapshot = uiState.info,
            onClose = onCloseInfo,
            hazeState = hazeState,
            glassConfig = glassConfig,
            modifier = Modifier.fillMaxSize(),
        )
    }

    Motion.Presence(
        visible = tripExpanded,
        modifier = Modifier.fillMaxSize().padding(outerPad),
    ) {
        // The trip flyover's native path is a media-overlay SurfaceView that
        // the window fade/scale can't touch, so it would pop out at the end of
        // the collapse. Gate the Vulkan surface on the transition being fully
        // settled; while entering/exiting, TripPanel shows the in-window 2D
        // fallback, which fades and scales like the other panels.
        val settled =
            transition.currentState == EnterExitState.Visible &&
                transition.targetState == EnterExitState.Visible
        TripPanelRoute(
            onClose = onCloseTrip,
            speedUnit = speedUnit,
            settled = settled,
            modifier = Modifier.fillMaxSize(),
        )
    }

    Motion.Presence(
        visible = videoExpanded && video.state.windowEnabled,
        modifier = Modifier.fillMaxSize().padding(outerPad),
    ) {
        VideoPanel(
            state = lastVideo,
            pictureVisible = video.pictureVisible,
            onAction = video.onAction,
            onCollapse = onCloseVideo,
            surface = video.surface,
            hazeState = hazeState,
            glassConfig = glassConfig,
            modifier = Modifier.fillMaxSize().testTag(DashboardTags.VIDEO_PANEL),
        )
    }

    // The app launcher, opened by the dock's APPS button (see the parent's
    // OpenAppDrawer interception). Unlike the data-backed panels it needs no
    // "has data" gate: an empty app list renders its own "No apps" state.
    Motion.Presence(
        visible = appsExpanded,
        modifier = Modifier.fillMaxSize().padding(outerPad),
    ) {
        AppsPanelRoute(
            onClose = onCloseApps,
            hazeState = hazeState,
            glassConfig = glassConfig,
            fullscreen = fullscreen,
            modifier = Modifier.fillMaxSize(),
        )
    }

    // The destination panel, opened by the dock's NAVIGATION button (see
    // the parent's OpenDestinations interception). Like the apps panel it
    // needs no "has data" gate: with no fix it still takes a query, and
    // only "Save current location" waits for one. The panel takes the
    // flag too, since the exit animation keeps it composed after the flag
    // has turned: what the close ends must end as the flag turns.
    Motion.Presence(
        visible = destinationExpanded,
        modifier = Modifier.fillMaxSize().padding(outerPad),
    ) {
        DestinationRoute(
            lastFix =
                uiState.location?.let {
                    LastFix(
                        PlaceTarget.Point(it.latitude, it.longitude),
                        elapsedRealtimeNanos = it.elapsedRealtimeNanos,
                    )
                },
            currentAddress = uiState.address?.displayString().orEmpty(),
            visible = destinationExpanded,
            onNavigate = { target, label -> onAction(HomeAction.Navigate(target, label)) },
            onOpenMaps = { onAction(HomeAction.OpenMaps) },
            onClose = onCloseDestination,
            pickedPoint = mapPick,
            onConsumePickedPoint = onConsumeMapPick,
            receivedPlace = receivedPlace,
            onConsumeReceivedPlace = { onAction(HomeAction.ReceivedPlaceHandled(it)) },
            hazeState = hazeState,
            glassConfig = glassConfig,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
