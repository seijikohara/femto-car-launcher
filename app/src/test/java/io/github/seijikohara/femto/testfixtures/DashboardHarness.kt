package io.github.seijikohara.femto.testfixtures

import android.location.Location
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.data.display.UiScale
import io.github.seijikohara.femto.data.places.ReceivedPlace
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.home.HomeUiState
import io.github.seijikohara.femto.ui.home.components.DashboardScaffold
import io.github.seijikohara.femto.ui.home.components.GlassConfig
import io.github.seijikohara.femto.ui.home.components.MapConfig
import io.github.seijikohara.femto.ui.home.components.PanelVisibility
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.video.VideoAction
import io.github.seijikohara.femto.ui.video.VideoHost
import io.github.seijikohara.femto.ui.video.VideoUiState
import java.time.Clock

/**
 * Compose [DashboardScaffold] with the inputs the JVM tests share, so a test passes only what it varies. The wrappers
 * around it (theme, size box, font scale) stay at each call site, because they differ per test.
 *
 * A parameter [DashboardScaffold] requires defaults to the value every test passes; a parameter it defaults keeps
 * the production default. [clock] is the system clock unless a test holds [DashboardFixtures.fixedClock], and a null
 * [mapSurface] runs the real WebMapView, which some tests depend on.
 */
@Composable
internal fun TestDashboard(
    modifier: Modifier = Modifier.fillMaxSize(),
    uiState: HomeUiState = DashboardFixtures.state,
    is24Hour: Boolean = true,
    speedUnit: SpeedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
    mapConfig: MapConfig = MapConfig(),
    panels: PanelVisibility = PanelVisibility(),
    onAction: (HomeAction) -> Unit = {},
    dockPosition: DockPosition = DockPosition.BOTTOM,
    driverSide: DriverSide = DriverSide.RIGHT,
    calendarDateOnly: Boolean = false,
    musicShowAlbum: Boolean = true,
    musicShowArt: Boolean = true,
    clock: Clock = Clock.systemDefaultZone(),
    mapSurface: (@Composable (Location, MapConfig) -> Unit)? = null,
    video: VideoUiState = VideoUiState.Off,
    videoPictureVisible: Boolean = false,
    onVideoAction: (VideoAction) -> Unit = {},
    videoSurface: @Composable (Modifier) -> Unit = {},
    receivedPlace: ReceivedPlace? = null,
) = DashboardScaffold(
    uiState = uiState,
    is24Hour = is24Hour,
    showClockSeconds = true,
    speedUnit = speedUnit,
    temperatureUnit = TemperatureUnit.CELSIUS,
    mapConfig = mapConfig,
    panels = panels,
    glassConfig = GlassConfig(),
    onAction = onAction,
    modifier = modifier,
    dockPosition = dockPosition,
    driverSide = driverSide,
    calendarDateOnly = calendarDateOnly,
    musicShowAlbum = musicShowAlbum,
    musicShowArt = musicShowArt,
    clock = clock,
    mapSurface = mapSurface,
    video =
        VideoHost(
            state = video,
            pictureVisible = videoPictureVisible,
            onAction = onVideoAction,
            surface = videoSurface,
        ),
    receivedPlace = receivedPlace,
)

/**
 * Render the dashboard as the goldens and the screenshot catalog capture it: one render input for both, so the
 * website catalog cannot drift from the regression images.
 */
@Composable
internal fun DashboardForCapture(
    uiScale: UiScale,
    darkTheme: Boolean,
    driverSide: DriverSide,
    uiState: HomeUiState = DashboardFixtures.state,
    dockPosition: DockPosition = DockPosition.BOTTOM,
) = RobolectricHaze {
    FemtoTheme(uiScale = uiScale, darkTheme = darkTheme) {
        TestDashboard(
            uiState = uiState,
            dockPosition = dockPosition,
            driverSide = driverSide,
            clock = DashboardFixtures.fixedClock,
            mapSurface = { _, config -> MapBackdrop(darkTheme = darkTheme, mapConfig = config) },
        )
    }
}
