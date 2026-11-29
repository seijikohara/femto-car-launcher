package io.github.seijikohara.femto.ui.home.components

import android.location.Location
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DockWidth
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.data.display.MapBackend
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.ReceivedPlace
import io.github.seijikohara.femto.data.routing.RerouteStatus
import io.github.seijikohara.femto.data.routing.RouteRowTime
import io.github.seijikohara.femto.ui.common.platformDensity
import io.github.seijikohara.femto.ui.destination.DestinationPanelHost
import io.github.seijikohara.femto.ui.destination.LastFix
import io.github.seijikohara.femto.ui.drawer.AppDrawerPanelHost
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.home.HomeUiState
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.Motion
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.video.VideoAction
import io.github.seijikohara.femto.ui.video.VideoUiState
import kotlinx.coroutines.flow.StateFlow
import java.time.Clock
import kotlin.math.cos
import kotlin.math.sqrt

// Which info cards the dashboard renders. Each defaults to visible; hiding one
// lets the remaining cards reflow, and hiding all leaves the bare full-screen map.
// Sourced from DisplaySettings and threaded down like MapConfig.
internal data class PanelVisibility(
    val calendar: Boolean = true,
    val weather: Boolean = true,
    val music: Boolean = true,
) {
    // True while at least one info card is shown. When false the floating card
    // overlay is dropped entirely so the map shows uncovered.
    val anyInfoPanel: Boolean get() = calendar || weather || music
}

// The width a horizontal bar lays out in on a [viewportWidth] dashboard: the
// viewport less the start and end margins dockFloatPadding insets the floating
// bar by. Read off dockFloatPadding rather than restating the margin, so the two
// move together. The layout direction only decides which of the two margins is
// the start one; their sum — all this needs — is the same either way.
private fun horizontalDockWidth(
    viewportWidth: Dp,
    dockMargin: Dp,
): Dp {
    // BOTTOM stands in for either horizontal position: dockFloatPadding gives
    // BOTTOM and TOP the same start/end margins, and only their sum is read here.
    val floatPadding = dockFloatPadding(DockPosition.BOTTOM, dockMargin)
    return viewportWidth -
        floatPadding.calculateStartPadding(LayoutDirection.Ltr) -
        floatPadding.calculateEndPadding(LayoutDirection.Ltr)
}

// Whether the map's bottom-start attribution credit must be lifted clear of the
// dock instead of sitting flush in the corner as OSM/OpenFreeMap intend. Only a
// bottom-hosted dock reaches that corner, and only while the bar spans the width:
// a centred pill leaves the corner free.
//
// [viewportWidth] is the dashboard viewport, NOT the bar's own width, so this
// converts (horizontalDockWidth) before asking horizontalDockUsesPill. That
// conversion is the whole point of taking [dockMargin]: HorizontalDock answers
// the same question against the width it was actually given, and handing this
// one the raw viewport instead put the two answers a float margin apart —
// enough to disagree in real width bands and leave the credit under a
// full-width bar. Per-backend map attribution is an invariant here, so this
// stays a second evaluation of the SAME predicate on the SAME width; changing
// either side's inputs means changing both.
internal fun mapCreditClearsDock(
    dockPosition: DockPosition,
    dockWidth: DockWidth,
    viewportWidth: Dp,
    dockMargin: Dp,
    navCount: Int,
    statusCount: Int,
): Boolean {
    if (dockPosition != DockPosition.BOTTOM) return false
    val barWidth = horizontalDockWidth(viewportWidth, dockMargin)
    if (horizontalDockUsesPill(dockWidth, barWidth, navCount, statusCount)) return false
    // A bar wider than the content cap is clamped and centred (see
    // extendedDockMaxWidth), so it no longer reaches the bottom-start corner and
    // the credit belongs flush in it again.
    return barWidth <= extendedDockMaxWidth(dockShowsStatus(barWidth, navCount, statusCount))
}

/**
 * Top-level dashboard layout: the map is the full-screen background and
 * everything else — the info cards, the map controls, the clock / speed overlays,
 * and the dock itself — floats over it as glass. [dockPosition] picks the dock's
 * hosting edge (bottom/top as a horizontal bar, left/right as a vertical rail);
 * the overlays inset by the dock's extent so none sit under its nav buttons.
 *
 * ```
 * Landscape (wide)                    Portrait (tall)
 * +-------------------------------+   +-----------------------+
 * | clock     [calend][weather]   |   | clock                 |
 * | [marker]  map     [music   ]  |   | [marker]   map        |
 * |  speed [== dock ========== ]  |   |  speed                |
 * +-------------------------------+   | [calend][weather]     |
 *  (the dock is glass, over the map)  | [music            ]   |
 *                                     | [== dock ======== ]   |
 *                                     +-----------------------+
 * ```
 *
 * Landscape floats the cards in a right-hand column — the calendar and weather
 * share the top row side by side and grow to fill the column, the music card sits
 * below at its content height; portrait lays the same arrangement along the
 * bottom. The self-marker is offset to stay in the exposed map region — midway
 * between what covers the map from the left and the right edge (the cards, a side
 * dock: [MapConfig.leftSafeFraction], [MapConfig.rightSafeFraction]) and above the
 * bottom cards / speed overlay / dock ([MapConfig.bottomSafeFraction]) — rather
 * than pinned to screen centre; the speed overlay is centred on the same line. A
 * [BoxWithConstraints] reads the viewport to pick the orientation and tighten the
 * spacing on a compact panel, so the layout keys off geometry, never a device.
 * The whole arrangement above mirrors to the driver's side via [driverSide]
 * ([DriverSide.RIGHT] is the default and the layout drawn here).
 *
 * `enableEdgeToEdge()` lets the activity paint under the system bars; the scaffold
 * reserves them back with [windowInsetsPadding] so the dock never hides behind the
 * navigation bar.
 */
@Composable
internal fun DashboardScaffold(
    uiState: HomeUiState,
    is24Hour: Boolean,
    showClockSeconds: Boolean,
    speedUnit: SpeedUnit,
    temperatureUnit: TemperatureUnit,
    mapConfig: MapConfig,
    panels: PanelVisibility,
    glassConfig: GlassConfig,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier = Modifier,
    dockPosition: DockPosition = DockPosition.BOTTOM,
    dockWidth: DockWidth = DockWidth.COMPACT,
    dockConfig: DockConfig = DockConfig(),
    driverSide: DriverSide = DriverSide.RIGHT,
    spectrum: StateFlow<FloatArray?>? = null,
    calendarDateOnly: Boolean = false,
    musicShowAlbum: Boolean = true,
    musicShowArt: Boolean = true,
    motionTier: MotionTier = MotionTier.STANDARD,
    clock: Clock = Clock.systemDefaultZone(),
    // Forwarded to MapPanel; null means the real WebView map. Screenshot tests
    // pass a still capture that also needs the MapConfig placement inputs, to
    // draw the self-marker where the WebView would (see MapPanel.mapSurface).
    mapSurface: (@Composable (Location, MapConfig) -> Unit)? = null,
    // The live map's connectivity reading (HomeViewModel.online), forwarded to
    // MapPanel.
    online: Boolean = true,
    // The video window (issue #390): its state, its events, and the player's
    // surface. Off by default, so every caller that does not show it lays out
    // as before.
    video: VideoUiState = VideoUiState.Off,
    // The motion gate's verdict for the video picture (VideoViewModel.pictureVisible).
    videoPictureVisible: Boolean = false,
    onVideoAction: (VideoAction) -> Unit = {},
    videoSurface: @Composable (Modifier) -> Unit = {},
    // The fullscreen choice, for the app drawer's search view, which opens in a
    // window of its own.
    fullscreen: Boolean = false,
    // A place another app sent, waiting for the destination panel
    // (HomeViewModel.receivedPlace); it opens the panel on that place.
    receivedPlace: ReceivedPlace? = null,
) = DashboardContent(
    uiState = uiState,
    is24Hour = is24Hour,
    showClockSeconds = showClockSeconds,
    speedUnit = speedUnit,
    temperatureUnit = temperatureUnit,
    mapConfig = mapConfig,
    panels = panels,
    glassConfig = glassConfig,
    onAction = onAction,
    dockPosition = dockPosition,
    dockWidth = dockWidth,
    dockConfig = dockConfig,
    driverSide = driverSide,
    modifier =
        modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars),
    spectrum = spectrum,
    calendarDateOnly = calendarDateOnly,
    musicShowAlbum = musicShowAlbum,
    musicShowArt = musicShowArt,
    motionTier = motionTier,
    clock = clock,
    mapSurface = mapSurface,
    online = online,
    video = video,
    videoPictureVisible = videoPictureVisible,
    onVideoAction = onVideoAction,
    videoSurface = videoSurface,
    fullscreen = fullscreen,
    receivedPlace = receivedPlace,
)

// The full-screen dashboard body: the map fills the viewport as the background
// and every overlay — map controls, clock, speed, the floating cards, and the
// dock — layers over it. Reads the viewport itself so the orientation and spacing
// key off the available space, not the raw screen.
@Composable
private fun DashboardContent(
    uiState: HomeUiState,
    is24Hour: Boolean,
    showClockSeconds: Boolean,
    speedUnit: SpeedUnit,
    temperatureUnit: TemperatureUnit,
    mapConfig: MapConfig,
    panels: PanelVisibility,
    glassConfig: GlassConfig,
    onAction: (HomeAction) -> Unit,
    dockPosition: DockPosition,
    dockWidth: DockWidth,
    driverSide: DriverSide,
    modifier: Modifier = Modifier,
    dockConfig: DockConfig = DockConfig(),
    spectrum: StateFlow<FloatArray?>? = null,
    calendarDateOnly: Boolean = false,
    musicShowAlbum: Boolean = true,
    musicShowArt: Boolean = true,
    motionTier: MotionTier = MotionTier.STANDARD,
    clock: Clock = Clock.systemDefaultZone(),
    // Forwarded to MapPanel; null means the real WebView map. Screenshot tests
    // pass a still capture that also needs the MapConfig placement inputs, to
    // draw the self-marker where the WebView would (see MapPanel.mapSurface).
    mapSurface: (@Composable (Location, MapConfig) -> Unit)? = null,
    online: Boolean = true,
    video: VideoUiState = VideoUiState.Off,
    videoPictureVisible: Boolean = false,
    onVideoAction: (VideoAction) -> Unit = {},
    videoSurface: @Composable (Modifier) -> Unit = {},
    fullscreen: Boolean = false,
    receivedPlace: ReceivedPlace? = null,
) = BoxWithConstraints(modifier = modifier) {
    val compact = maxHeight < CompactHeightBreakpoint || maxWidth < CompactWidthBreakpoint
    val portrait = maxHeight > maxWidth
    val outerPad = if (compact) CompactScreenPadding else FemtoDimens.ScreenPadding
    // One spacing unit: the inter-card gap equals the outer margin, so every floating
    // panel carries uniform margins on all four sides (gap-to-neighbour == edge-margin).
    val cardGap = outerPad
    val hasCards = panels.anyInfoPanel
    // Landscape floats the cards as a right-hand column over the map; portrait drops
    // them to a bottom band. The column compresses to the available height on a short
    // landscape (a phone) and caps on a tall one, so the map keeps the left either way.
    val landscapeCards = hasCards && !portrait
    val bottomCards = hasCards && portrait

    // The landscape card column scales with the viewport (wider panels give the
    // side-by-side calendar + weather room) but is clamped so it neither shrinks
    // those cards to nothing on a 16:9 unit nor eats the map on an ultra-wide one.
    val floatingCardWidth = (maxWidth * FLOATING_CARD_WIDTH_FRACTION).coerceIn(
        FloatingCardWidthMin,
        FloatingCardWidthMax,
    )

    // Shared Haze state: the map registers as the blur source, every glass overlay
    // (chrome, the floating cards, and the dock) samples it. Each overlay redraws the
    // source, so the live map WebView draws through its own hardware layer (see
    // WebMapView) rather than once per overlay.
    val hazeState = rememberHazeState()
    var following by remember { mutableStateOf(true) }
    var bearingDeg by remember { mutableFloatStateOf(0f) }
    var recenterNonce by remember { mutableIntStateOf(0) }
    var overlayHeightPx by remember { mutableIntStateOf(0) }

    // Every maximize panel's expanded state lives HERE, one level above the
    // overlay tree, so one dismiss definition can drive catchers on both sides
    // of the dock inset: the inner catcher (inside DashboardOverlays) covers
    // the overlay box, the outer catcher below covers the dock-margin slivers
    // outside it. The apps and destination panels' triggers are dock buttons
    // (APPS, NAVIGATION) — siblings of the overlays — so their OpenAppDrawer /
    // OpenDestinations actions are intercepted here rather than routed to the
    // ViewModel. rememberSaveable keeps an open panel open across rotation.
    var appsExpanded by rememberSaveable { mutableStateOf(false) }
    var destinationExpanded by rememberSaveable { mutableStateOf(false) }
    // A point a long press on the map picked, until the destination panel's
    // ViewModel has taken it (DestinationPanelHost); the ViewModel keeps it
    // from then on, across a rotation too.
    var mapPick by remember { mutableStateOf<PlaceTarget.Point?>(null) }
    // A place another app sent opens the destination panel, in any motion
    // state: the driver chose it in that app. The panel's host hands the place
    // to its ViewModel and empties the inbox (see DestinationPanelHost).
    LaunchedEffect(receivedPlace) {
        if (receivedPlace != null) destinationExpanded = true
    }
    var nowPlayingExpanded by rememberSaveable { mutableStateOf(false) }
    var calendarExpanded by rememberSaveable { mutableStateOf(false) }
    var weatherExpanded by rememberSaveable { mutableStateOf(false) }
    var tripExpanded by rememberSaveable { mutableStateOf(false) }
    var videoExpanded by rememberSaveable { mutableStateOf(false) }
    // Auto-collapse when a panel's backing data disappears (session ended,
    // permission revoked mid-session, cold cache) so a dead panel never strands
    // over the map. The trip panel needs no gate: its ViewModel always has
    // state. The snapshot render-caches that keep exit animations fed stay in
    // DashboardOverlays.
    val hasNowPlaying = (uiState.musicState as? MusicCardState.Playing)?.nowPlaying != null
    LaunchedEffect(hasNowPlaying) {
        if (!hasNowPlaying) nowPlayingExpanded = false
    }
    val hasCalendar = uiState.calendar?.hasAgenda == true
    LaunchedEffect(hasCalendar) {
        if (!hasCalendar) calendarExpanded = false
    }
    val hasWeather = uiState.weather != null
    LaunchedEffect(hasWeather) {
        if (!hasWeather) weatherExpanded = false
    }
    // The video panel stands in for the window, so it goes when the window
    // does (turned off in Settings, or closed).
    LaunchedEffect(video.windowEnabled) {
        if (!video.windowEnabled) videoExpanded = false
    }
    // The dock-opened panels (apps, destination) are the only ones reachable
    // while another panel is open — the dock stays operable — so opening one
    // collapses whatever is underneath, mirroring how the old drawer sheet
    // covered everything.
    LaunchedEffect(appsExpanded) {
        if (appsExpanded) {
            nowPlayingExpanded = false
            calendarExpanded = false
            weatherExpanded = false
            tripExpanded = false
            videoExpanded = false
            destinationExpanded = false
        }
    }
    LaunchedEffect(destinationExpanded) {
        if (destinationExpanded) {
            nowPlayingExpanded = false
            calendarExpanded = false
            weatherExpanded = false
            tripExpanded = false
            videoExpanded = false
            appsExpanded = false
        }
    }
    // A tap outside an open panel's body dismisses it, matching the modal
    // sheets' scrim-tap behavior. One definition shared by both catchers.
    val dismissOpenPanel: (() -> Unit)? =
        when {
            nowPlayingExpanded -> ({ nowPlayingExpanded = false })
            calendarExpanded -> ({ calendarExpanded = false })
            weatherExpanded -> ({ weatherExpanded = false })
            tripExpanded -> ({ tripExpanded = false })
            videoExpanded -> ({ videoExpanded = false })
            appsExpanded -> ({ appsExpanded = false })
            destinationExpanded -> ({ destinationExpanded = false })
            else -> null
        }
    val overlayAction =
        remember(onAction) {
            { action: HomeAction ->
                when (action) {
                    HomeAction.OpenAppDrawer -> appsExpanded = true
                    HomeAction.OpenDestinations -> destinationExpanded = true
                    else -> onAction(action)
                }
            }
        }

    val density = LocalDensity.current
    // The dock floats over the map as a rounded panel, inset from its edge by
    // outerPad like the cards; the overlays inset by that whole footprint (the
    // margin + the thickness) so none sit under it.
    val dockExtent = FemtoDimens.DockThickness + outerPad

    val attributionBottomInset =
        if (mapCreditClearsDock(
                dockPosition = dockPosition,
                dockWidth = dockWidth,
                viewportWidth = maxWidth,
                dockMargin = outerPad,
                navCount = dockConfig.visibleNav.size,
                statusCount = dockConfig.visibleStatus.size,
            )
        ) {
            dockExtent
        } else {
            0.dp
        }

    // What covers the map from each side edge: the landscape card column on the
    // driver's side, and a dock on the left or the right edge. The marker sits at the
    // middle of what is left between the two, which is also where the speed overlay
    // is centred, so the two share one centre line in every arrangement. The bottom
    // (portrait) cards and the bottom dock extend the bottom safe band instead.
    val mirror = driverSide == DriverSide.LEFT
    val cardReserve = if (landscapeCards) floatingCardWidth + outerPad else 0.dp
    val rightReserve =
        (if (mirror) 0.dp else cardReserve) + (if (dockPosition == DockPosition.RIGHT) dockExtent else 0.dp)
    val leftReserve =
        (if (mirror) cardReserve else 0.dp) + (if (dockPosition == DockPosition.LEFT) dockExtent else 0.dp)
    val rightSafeFraction = sideSafeFraction(rightReserve, maxWidth)
    val leftSafeFraction = sideSafeFraction(leftReserve, maxWidth)
    // The band height as the cards actually get it: a fraction of the overlay box
    // (the viewport already inset by the dock), so the speed/marker reserve matches
    // the rendered band instead of over-reserving by the dock's extent.
    // Capped so the band keeps its designed height on tall portrait panels rather
    // than stretching the cards into sparse glass; the extra height goes to the map.
    val bottomCardBand =
        if (bottomCards) {
            ((maxHeight - dockExtent) * PORTRAIT_CARD_HEIGHT_FRACTION).coerceAtMost(CardClusterMaxHeight)
        } else {
            0.dp
        }
    // The height the portrait band actually takes. bottomCardBand except when the
    // date-only calendar wraps its head (calendarWrapsHead): the band then ends
    // where its cards do, below the cap, so the speed overlay and the marker
    // reserve follow the band's measured height down. Until the first measure
    // (and after the mode turns over, which resets it) the cap stands in.
    val bandWrapsCards = bottomCards && calendarWrapsHead(panels, calendarDateOnly)
    var wrappedBandHeightPx by remember(bandWrapsCards) { mutableIntStateOf(0) }
    val bottomCardExtent =
        if (bandWrapsCards && wrappedBandHeightPx > 0) {
            with(density) { wrappedBandHeightPx.toDp() }
        } else {
            bottomCardBand
        }
    // Not capped at the middle: where the bottom overlays reach past it, the map raises
    // the marker to their top edge, and the map page bounds how far it rises
    // (webmap/src/style.ts markerDrop), as it bounds the side shifts.
    val bottomSafeFraction =
        with(density) {
            val heightPx = maxHeight.roundToPx()
            if (heightPx > 0) {
                val dockBottom = if (dockPosition == DockPosition.BOTTOM) dockExtent else 0.dp
                val overlay = overlayHeightPx + (MarkerOverlayClearance + dockBottom).toPx()
                val below = speedOverlayBottomInset(bottomCards, cardGap, bottomCardExtent).toPx()
                ((overlay + below) / heightPx).coerceIn(0f, 1f)
            } else {
                0f
            }
        }
    // The middle of the map in the overlay box's own frame, which a top dock insets: the
    // highest the Marker position setting can put the marker (see DashboardOverlays).
    val markerMiddle = maxHeight / 2 - (if (dockPosition == DockPosition.TOP) dockExtent else 0.dp)

    // The route overview (RouteOverview.kt): while the choice card is open, the OSM
    // map shows the whole route in the part of the map no overlay covers, and the
    // info cards step aside where there is no such part with them. The overlays
    // report where they are only then (routeOverviewPart), so an ordinary drive
    // measures and recomposes nothing more. The zoom buttons step the overview
    // instead of the persisted zoom while the page reports it shown, counting
    // from 0 for each choice.
    val choiceSession = uiState.activeRoute?.choice?.session
    val overviewBounds = remember { RouteOverviewBounds() }
    // Whether the map on screen is a page that can be asked for an overview, as
    // it reports it (WebMapView.onTakesOverviewChange). Without one nothing is
    // measured or asked for and the cards keep their place: a map that shows a
    // notice instead of its page, or is still loading it, would take the cards
    // away for an overview that never comes, and with the vehicle at a
    // standstill nothing would bring them back before the choice ends.
    var mapTakesOverview by remember { mutableStateOf(false) }
    val measuringOverview =
        choiceSession != null && mapTakesOverview && mapConfig.backend == MapBackend.OSM && uiState.location != null
    val overviewPartBounds = overviewBounds.takeIf { measuringOverview }
    // The floor in the pixels the page judges by: its CSS px are dp of the
    // platform's density, not of LocalDensity, which the Display size scales.
    val context = LocalContext.current
    val overviewMinSidePx = remember(context) { ROUTE_OVERVIEW_MIN_SIDE_CSS_PX * platformDensity(context).density }
    // Derived, so a part that moves without moving the rectangle (the clock's
    // seconds, say) recomposes nothing.
    val measuredOverviewPlan by remember(overviewBounds, overviewMinSidePx) {
        derivedStateOf { routeOverviewPlanOrNull(overviewBounds.bounds, overviewMinSidePx) }
    }
    // The page left the overview it was showing for this choice while the host
    // still asked for it: the driver pressed locate to follow again. Nothing
    // more is asked for this choice, so the request goes, the cards come back,
    // and no later change of the layout takes the map out of the follow again.
    // Saved, because the choice outlives the activity (ActiveRouteStore keeps it
    // with its session): a rotation or a font-scale change must not ask again.
    var overviewDismissed by rememberSaveable(choiceSession) { mutableStateOf(false) }
    val overviewPlan = measuredOverviewPlan.takeIf { measuringOverview && !overviewDismissed }
    // Aside as soon as the plan says so, not once the page shows the overview:
    // the page can only fit the routes into room that is already free.
    val infoCardsAside = rememberInfoCardsAside(overviewPlan)
    var overviewZoomSteps by remember(choiceSession) { mutableIntStateOf(0) }
    val routeOverview =
        choiceSession?.let { session ->
            overviewPlan?.request?.copy(zoomSteps = overviewZoomSteps, session = session)
        }
    // What the page reports for the request it holds now. A request withdrawn
    // or replaced by a new choice's starts unshown, and so does one made again
    // once a reloaded page takes it. The map passes on nothing the page says of
    // an overview the host cleared (WebMapView's overview effect), so a `false`
    // that finds this true is the page leaving the overview by itself.
    var overviewShown by remember(routeOverview?.session) { mutableStateOf(false) }
    val steppingOverview = overviewShown && routeOverview != null
    val onZoom: (Int) -> Unit = { delta ->
        if (steppingOverview) {
            overviewZoomSteps = steppedOverviewZoom(overviewZoomSteps, delta)
        } else {
            onAction(HomeAction.AdjustMapZoom(delta))
        }
    }

    // The map fills the whole viewport, behind the dock and every overlay; it stays
    // composed as a single instance so the WebView is never torn down and rebuilt.
    // Its safe-area triple is the two side reserves and the bottom band computed
    // above: changing them pushes camera padding through MapPanel's LaunchedEffect
    // and never recreates the WebView.
    MapPanel(
        location = uiState.location,
        mapConfig =
            mapConfig.copy(
                bottomSafeFraction = bottomSafeFraction,
                rightSafeFraction = rightSafeFraction,
                leftSafeFraction = leftSafeFraction,
            ),
        onTap = { onAction(HomeAction.OpenMaps) },
        modifier =
            Modifier
                .fillMaxSize()
                .hazeSource(hazeState)
                .routeOverviewPart(overviewPartBounds, RouteOverviewPart.MAP),
        recenterNonce = recenterNonce,
        online = online,
        onFollowChange = { following = it },
        onBearingChange = { bearingDeg = it },
        onOpenLicenses = { onAction(HomeAction.OpenLicenses) },
        mapSurface = mapSurface,
        attributionBottomInset = attributionBottomInset,
        routeLine = uiState.activeRoute?.line,
        alternativeLines = uiState.activeRoute?.alternativeLines.orEmpty(),
        vehiclePosition = uiState.activeRoute?.vehicleOnLine,
        // Where routing is offered, a long press on the map opens the
        // destination panel on the pressed point.
        onLongPress =
            if (uiState.routingAvailable) {
                { point ->
                    mapPick = PlaceTarget.Point(point.latitude, point.longitude)
                    destinationExpanded = true
                }
            } else {
                null
            },
        routeOverview = routeOverview,
        onOverviewChange = { shown ->
            if (overviewShown && !shown) overviewDismissed = true
            overviewShown = shown
        },
        onTakesOverviewChange = { mapTakesOverview = it },
    )

    // While a panel is open, the sliver of viewport outside the overlay box —
    // the dock's float margins, over the map — also dismisses on tap, and the
    // map's own tap (OpenMaps) can no longer fire underneath an open panel.
    // Composed under DashboardOverlays so panel bodies and overlay content keep
    // winning hit-testing; the dock, a later sibling, stays operable above.
    if (dismissOpenPanel != null) {
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .pointerInput(dismissOpenPanel) {
                        detectTapGestures { dismissOpenPanel() }
                    },
        )
    }

    // The overlay tree insets by the dock footprint so its glass never sits under
    // the dock's nav buttons while the map shows through behind it.
    DashboardOverlays(
        uiState = uiState,
        is24Hour = is24Hour,
        showClockSeconds = showClockSeconds,
        speedUnit = speedUnit,
        temperatureUnit = temperatureUnit,
        panels = panels,
        glassConfig = glassConfig,
        outerPad = outerPad,
        cardGap = cardGap,
        landscapeCards = landscapeCards,
        bottomCards = bottomCards,
        bottomCardBand = bottomCardBand,
        bottomCardExtent = bottomCardExtent,
        onWrappedBandHeightChange = { wrappedBandHeightPx = it },
        markerMiddle = markerMiddle,
        chevronReach = chevronReach(mapConfig),
        floatingCardWidth = floatingCardWidth,
        hasCards = hasCards,
        hazeState = hazeState,
        following = following,
        // Bearing flows down as a deferred read (a lambda), not a Float: it updates
        // at up to ~6.7 Hz while turning in heading-up mode, and reading it here
        // would recompose this whole overlay body and re-run the layout math on
        // every event. MapCompass invokes it inside its graphicsLayer instead,
        // confining the churn to the layer phase.
        bearingDeg = { bearingDeg },
        motionTier = motionTier,
        driverSide = driverSide,
        onRecenter = { recenterNonce++ },
        onZoom = onZoom,
        overviewBounds = overviewPartBounds,
        infoCardsAside = infoCardsAside,
        onOverlayHeightChange = { overlayHeightPx = it },
        onAction = overlayAction,
        nowPlayingExpanded = nowPlayingExpanded,
        onExpandNowPlaying = { nowPlayingExpanded = true },
        onCloseNowPlaying = { nowPlayingExpanded = false },
        calendarExpanded = calendarExpanded,
        onExpandCalendar = { calendarExpanded = true },
        onCloseCalendar = { calendarExpanded = false },
        weatherExpanded = weatherExpanded,
        onExpandWeather = { weatherExpanded = true },
        onCloseWeather = { weatherExpanded = false },
        tripExpanded = tripExpanded,
        onExpandTrip = { tripExpanded = true },
        onCloseTrip = { tripExpanded = false },
        video = video,
        videoPictureVisible = videoPictureVisible,
        onVideoAction = onVideoAction,
        videoSurface = videoSurface,
        fullscreen = fullscreen,
        videoExpanded = videoExpanded,
        onExpandVideo = { videoExpanded = true },
        onCloseVideo = { videoExpanded = false },
        appsExpanded = appsExpanded,
        onCloseApps = { appsExpanded = false },
        destinationExpanded = destinationExpanded,
        onCloseDestination = { destinationExpanded = false },
        mapPick = mapPick,
        onConsumeMapPick = { mapPick = null },
        receivedPlace = receivedPlace,
        dismissOpenPanel = dismissOpenPanel,
        modifier = Modifier.fillMaxSize().padding(dockEdgePadding(dockPosition, dockExtent)),
        spectrum = spectrum,
        calendarDateOnly = calendarDateOnly,
        musicShowAlbum = musicShowAlbum,
        musicShowArt = musicShowArt,
        clock = clock,
    )

    // The dock as a glass bar / rail on its edge, drawn over the full-bleed map.
    DashboardDock(
        systemStatus = uiState.systemStatus,
        onAction = overlayAction,
        position = dockPosition,
        dockWidth = dockWidth,
        hazeState = hazeState,
        glassConfig = glassConfig,
        dockConfig = dockConfig,
        motionTier = motionTier,
        updateBadge = uiState.updateBadge,
        modifier =
            when (dockPosition) {
                DockPosition.BOTTOM, DockPosition.TOP -> {
                    // The bar floats off its edges by the shared margin (dockFloatPadding).
                    // HorizontalDock picks its own width from the available space: a
                    // wrap-content centred pill when the fixed-margin layout fits, else a
                    // width-filling weight-shared bar that shrinks the nav to fit. Centre
                    // alignment centres the pill; the fallback fills the inset band.
                    Modifier
                        .align(dockAlignment(dockPosition))
                        .padding(dockFloatPadding(dockPosition, outerPad))
                }

                DockPosition.LEFT, DockPosition.RIGHT -> {
                    Modifier
                        .align(dockAlignment(dockPosition))
                        .fillMaxHeight()
                        .padding(dockFloatPadding(dockPosition, outerPad))
                }
            }.routeOverviewPart(overviewPartBounds, RouteOverviewPart.DOCK)
                .testTag(DashboardTags.DOCK),
    )
}

// The dashboard's glass overlay tree that floats over the map — map controls, the
// clock and speed overlays, the floating info cards, and the six maximize
// panels. The caller keeps the map (the blur source), the dock, and every
// panel's expanded state composed one level up, outside this tree, and supplies
// the dock-edge inset through [modifier] so the overlays never sit under the
// dock's nav buttons while the map shows through behind it.
@Composable
private fun DashboardOverlays(
    uiState: HomeUiState,
    is24Hour: Boolean,
    showClockSeconds: Boolean,
    speedUnit: SpeedUnit,
    temperatureUnit: TemperatureUnit,
    panels: PanelVisibility,
    glassConfig: GlassConfig,
    outerPad: Dp,
    cardGap: Dp,
    landscapeCards: Boolean,
    bottomCards: Boolean,
    // The portrait band's cap, and the height it actually takes (see
    // DashboardContent), which the band reports back through
    // onWrappedBandHeightChange while it wraps its cards.
    bottomCardBand: Dp,
    bottomCardExtent: Dp,
    onWrappedBandHeightChange: (Int) -> Unit,
    // The middle of the map in this box's frame, and how far above its centre the chevron
    // draws (see DashboardContent).
    markerMiddle: Dp,
    chevronReach: Dp,
    floatingCardWidth: Dp,
    hasCards: Boolean,
    hazeState: HazeState,
    following: Boolean,
    // Deferred read forwarded straight to MapCompass (see the call site in the
    // parent for why it is a lambda, not a Float).
    bearingDeg: () -> Float,
    motionTier: MotionTier,
    // Which side the info-dense dashboard anchors to: RIGHT (default) keeps today's
    // layout; LEFT mirrors every alignment/padding site (start <-> end) so the cards,
    // clock, map controls, and speed reserve all flip to the driver's side.
    driverSide: DriverSide,
    onRecenter: () -> Unit,
    // The zoom buttons' press, +1 or −1: the persisted zoom, or the route
    // overview's own steps while it shows (see DashboardContent).
    onZoom: (Int) -> Unit,
    // Where each overlay reports its bounds while a route choice is open; null
    // otherwise (see DashboardContent).
    overviewBounds: RouteOverviewBounds?,
    // Whether the info cards are aside for the route overview (see
    // DashboardContent).
    infoCardsAside: Boolean,
    onOverlayHeightChange: (Int) -> Unit,
    onAction: (HomeAction) -> Unit,
    // Every panel's expanded state is owned by the parent (see DashboardContent:
    // the hoist lets one dismiss definition drive catchers on both sides of the
    // dock inset); this tree renders the panels and raises the expand/close
    // events.
    nowPlayingExpanded: Boolean,
    onExpandNowPlaying: () -> Unit,
    onCloseNowPlaying: () -> Unit,
    calendarExpanded: Boolean,
    onExpandCalendar: () -> Unit,
    onCloseCalendar: () -> Unit,
    weatherExpanded: Boolean,
    onExpandWeather: () -> Unit,
    onCloseWeather: () -> Unit,
    tripExpanded: Boolean,
    onExpandTrip: () -> Unit,
    onCloseTrip: () -> Unit,
    video: VideoUiState,
    videoPictureVisible: Boolean,
    onVideoAction: (VideoAction) -> Unit,
    videoSurface: @Composable (Modifier) -> Unit,
    fullscreen: Boolean,
    videoExpanded: Boolean,
    onExpandVideo: () -> Unit,
    onCloseVideo: () -> Unit,
    appsExpanded: Boolean,
    onCloseApps: () -> Unit,
    destinationExpanded: Boolean,
    onCloseDestination: () -> Unit,
    // A point a long press on the map picked, for the destination panel to take.
    mapPick: PlaceTarget.Point?,
    onConsumeMapPick: () -> Unit,
    // A place another app sent, for the destination panel to take.
    receivedPlace: ReceivedPlace?,
    // Non-null while any panel is open: the inner outside-tap catcher's action.
    dismissOpenPanel: (() -> Unit)?,
    modifier: Modifier = Modifier,
    spectrum: StateFlow<FloatArray?>? = null,
    calendarDateOnly: Boolean = false,
    musicShowAlbum: Boolean = true,
    musicShowArt: Boolean = true,
    clock: Clock = Clock.systemDefaultZone(),
) {
    // Render-caches for the exit animations, derived from uiState (the expanded
    // booleans themselves live in DashboardContent). Hold the last live value so
    // the collapse still renders content when the backing data goes null the
    // same frame the panel starts fading out, rather than flashing empty
    // mid-exit.
    val expandedNowPlaying = (uiState.musicState as? MusicCardState.Playing)?.nowPlaying
    val panelNowPlaying = Motion.rememberLastNonNull(expandedNowPlaying)
    val expandedCalendar = uiState.calendar?.takeIf { it.hasAgenda }
    val panelCalendar = Motion.rememberLastNonNull(expandedCalendar)
    val expandedWeather = uiState.weather
    val panelWeather = Motion.rememberLastNonNull(expandedWeather)
    // The video window's and panel's last state while the window was on:
    // closing turns the window off and empties the file in one step, and the
    // exit fade would otherwise show "Pick a video" in the surface the user
    // just closed.
    val lastVideo = Motion.rememberLastNonNull(video.takeIf { it.windowEnabled }) ?: video

    // LEFT driver side mirrors the dashboard start <-> end: the cards, clock, and speed
    // reserve move to the left; the map controls (opposite the cards) move to the
    // right. Each site below reduces to its current RIGHT expression when !mirror.
    val mirror = driverSide == DriverSide.LEFT
    // The clock's measured size: the video window sits beside it when the top
    // row has room, and below it otherwise (videoWindowPlacement).
    var clockSize by remember { mutableStateOf(IntSize.Zero) }
    // The speed readout's measured height: the route choice card stops above
    // it (routeCardPlacement).
    var speedHeightPx by remember { mutableIntStateOf(0) }

    BoxWithConstraints(modifier = modifier) {
        // Map controls render only when the map does (a fix exists). The compass pins
        // to the top corner opposite the cards; the control column to the mid edge
        // opposite the cards — both flip with the driver side. They fade in with
        // the first fix through Presence, and report to the route overview from
        // the node it fades, outside its scale, only while they show: controls
        // that leave cover nothing.
        val mapShown = uiState.location != null
        Motion.Presence(
            visible = mapShown,
            tier = motionTier,
            modifier =
                Modifier
                    .align(if (mirror) Alignment.TopEnd else Alignment.TopStart)
                    .padding(outerPad)
                    .routeOverviewPart(overviewBounds.takeIf { mapShown }, RouteOverviewPart.COMPASS),
        ) {
            MapCompass(
                bearingDeg = bearingDeg,
                onTap = { onAction(HomeAction.ToggleMapNorthUp) },
                hazeState = hazeState,
                glassConfig = glassConfig,
                modifier = Modifier.testTag(DashboardTags.COMPASS),
            )
        }
        Motion.Presence(
            visible = mapShown,
            tier = motionTier,
            modifier =
                Modifier
                    .align(if (mirror) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(if (mirror) PaddingValues(end = outerPad) else PaddingValues(start = outerPad))
                    .routeOverviewPart(overviewBounds.takeIf { mapShown }, RouteOverviewPart.MAP_CONTROLS),
        ) {
            MapControlColumn(
                showLocate = true,
                following = following,
                onLocate = onRecenter,
                onZoomIn = { onZoom(1) },
                onZoomOut = { onZoom(-1) },
                hazeState = hazeState,
                glassConfig = glassConfig,
                modifier = Modifier.testTag(DashboardTags.MAP_CONTROLS),
            )
        }

        // Clock beside the date: in landscape it sits just inside the card column's
        // outer edge (the top of that column), reading as a pair with the date; in
        // portrait the column is absent, so it sits in the top corner on the card
        // side, clear of the bottom cards. Both flip to the opposite corner/edge on a
        // LEFT driver side.
        ClockOverlay(
            is24Hour = is24Hour,
            showSeconds = showClockSeconds,
            hazeState = hazeState,
            glassConfig = glassConfig,
            motionTier = motionTier,
            clock = clock,
            modifier =
                Modifier
                    .align(if (mirror) Alignment.TopStart else Alignment.TopEnd)
                    .padding(
                        cardSideInset(
                            mirror = mirror,
                            // The card column's outer margin lives inside floatingCardWidth
                            // (its width is fixed before the padding applies), so the
                            // column's on-screen footprint is floatingCardWidth alone —
                            // adding outerPad on top double-counted the margin and doubled
                            // the clock <-> cards gap relative to every other panel gap.
                            horizontal = if (landscapeCards) floatingCardWidth + cardGap else outerPad,
                            top = outerPad,
                        ),
                    ).onSizeChanged { clockSize = it }
                    .routeOverviewPart(overviewBounds, RouteOverviewPart.CLOCK)
                    .testTag(DashboardTags.CLOCK),
        )

        // Speed overlay centred in the exposed map area above the dock, held clear of
        // the card column (landscape, on the driver's side) or the bottom card band
        // (portrait) by reserving their footprint so it centres in the visible map
        // strip. The horizontal reserve flips to the start edge on a LEFT driver side.
        val speedBottomInset = speedOverlayBottomInset(bottomCards, cardGap, bottomCardExtent)
        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(
                        if (bottomCards) {
                            // Portrait: the card band is a full-width bottom row inset
                            // by outerPad. Match that inset, so a speed/address as wide
                            // as the band ends on the band's edges.
                            PaddingValues(
                                start = outerPad,
                                end = outerPad,
                                bottom = speedBottomInset,
                            )
                        } else {
                            cardSideInset(
                                mirror = mirror,
                                // floatingCardWidth alone is the column's footprint — see
                                // the clock inset above for the double-count rationale.
                                horizontal = if (landscapeCards) floatingCardWidth + cardGap else 0.dp,
                                bottom = speedBottomInset,
                            )
                        },
                    ),
            // Centred in the exposed map strip in both orientations: the strip's middle
            // is where the marker sits (see the side reserves above), so the speed
            // reads under the vehicle.
            contentAlignment = Alignment.BottomCenter,
        ) {
            SpeedOverlay(
                location = uiState.location,
                address = uiState.address,
                tripState = uiState.tripState,
                speedUnit = speedUnit,
                is24Hour = is24Hour,
                onReset = { onAction(HomeAction.ResetTrip) },
                hazeState = hazeState,
                glassConfig = glassConfig,
                motionTier = motionTier,
                onExpand = onExpandTrip,
                route = uiState.activeRoute?.progress,
                reroute = uiState.activeRoute?.reroute ?: RerouteStatus.NONE,
                onClearRoute = { onAction(HomeAction.ClearRoute) },
                clock = clock,
                routeTime = uiState.activeRoute?.rowTime ?: RouteRowTime.ARRIVAL,
                modifier =
                    Modifier
                        .onSizeChanged {
                            speedHeightPx = it.height
                            onOverlayHeightChange(it.height)
                        }.routeOverviewPart(overviewBounds, RouteOverviewPart.SPEED)
                        .testTag(DashboardTags.SPEED),
            )
        }

        // The info cards step aside for the route overview (infoCardsAside)
        // through Presence, which takes away their drawing and, once they have
        // faded, their nodes, so they take no touch while they are away. Nothing
        // placed relative to them moves: the clock, the speed readout, the route
        // cards and the map's safe area all read hasCards and the sizes computed
        // above, never whether the cards are composed. The one size the cards
        // report back, the wrapping portrait band's height, keeps its last
        // value, because the node that reports it leaves with them instead of
        // measuring empty.
        if (hasCards) {
            Motion.Presence(
                visible = !infoCardsAside,
                modifier =
                    if (bottomCards) {
                        Modifier
                            .testTag(DashboardTags.CARDS)
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .then(
                                if (calendarWrapsHead(panels, calendarDateOnly)) {
                                    // The band wraps its cards (bottom-aligned, up to
                                    // the cap) and reports the height it takes.
                                    Modifier
                                        .heightIn(max = bottomCardBand)
                                        .onSizeChanged { onWrappedBandHeightChange(it.height) }
                                } else {
                                    Modifier.height(bottomCardBand)
                                },
                            ).padding(horizontal = outerPad, vertical = outerPad)
                            .infoCardsOverviewPart(overviewBounds, infoCardsAside)
                    } else {
                        // Cards in a column on the driver's side, top-anchored and
                        // height-capped so they pair with the clock and never stretch;
                        // the map keeps the opposite side. Mirrors to the start edge on
                        // a LEFT driver side.
                        Modifier
                            .testTag(DashboardTags.CARDS)
                            .align(if (mirror) Alignment.TopStart else Alignment.TopEnd)
                            .width(floatingCardWidth)
                            .heightIn(max = CardClusterMaxHeight)
                            .fillMaxHeight()
                            .padding(
                                cardSideInset(
                                    mirror = mirror,
                                    horizontal = outerPad,
                                    top = outerPad,
                                    bottom = outerPad,
                                ),
                            ).infoCardsOverviewPart(overviewBounds, infoCardsAside)
                    },
            ) {
                FloatingCardColumn(
                    uiState = uiState,
                    temperatureUnit = temperatureUnit,
                    speedUnit = speedUnit,
                    panels = panels,
                    cardGap = cardGap,
                    // Landscape only: portrait's bottom band has no clock adjacency
                    // to preserve, so it keeps the calendar-first reading order.
                    calendarTrailing = mirror && landscapeCards,
                    is24Hour = is24Hour,
                    hazeState = hazeState,
                    glassConfig = glassConfig,
                    onAction = onAction,
                    onExpandNowPlaying = onExpandNowPlaying,
                    onExpandCalendar = onExpandCalendar,
                    onExpandWeather = onExpandWeather,
                    spectrum = spectrum,
                    calendarDateOnly = calendarDateOnly,
                    musicShowAlbum = musicShowAlbum,
                    musicShowArt = musicShowArt,
                    motionTier = motionTier,
                )
            }
        }

        // Where a route card goes between [cardMinWidth] and [cardMaxWidth]
        // (routeCardPlacement), from the overlays it keeps clear of.
        val density = LocalDensity.current

        fun routeCardSlots(cardMaxWidth: Dp): RouteCardSlots =
            with(density) {
                routeCardSlots(
                    overlayWidth = maxWidth,
                    mapAreaWidth = if (landscapeCards) maxWidth - floatingCardWidth else maxWidth,
                    outerPad = outerPad,
                    gap = cardGap,
                    clockInset = if (landscapeCards) floatingCardWidth + cardGap else outerPad,
                    clockWidth = clockSize.width.toDp(),
                    clockHeight = clockSize.height.toDp(),
                    // The chevron's centre never sits above the higher of two lines: the
                    // bottom overlays' top edge, where the map raises the marker once they
                    // pass the middle, and the middle, below which Marker position drops
                    // it. So the cards end a gap above the readout, or at the highest the
                    // chevron's top can come where that is higher, whatever the setting:
                    // the chevron gets no gap of its own. Past the page's rise cap the
                    // marker stops lower, under the overlays, so there the bound is a
                    // little generous.
                    speedTop =
                        (maxHeight - speedBottomInset - speedHeightPx.toDp()).let { speedTop ->
                            val chevronTop = minOf(speedTop - MarkerOverlayClearance, markerMiddle) - chevronReach
                            minOf(speedTop, chevronTop + cardGap)
                        },
                    cardMaxWidth = cardMaxWidth,
                )
            }

        fun routeCardPlacementFor(
            cardMinWidth: Dp,
            cardMaxWidth: Dp,
        ): RouteCardPlacement = routeCardSlots(cardMaxWidth).placement(cardMinWidth)

        // The video window's place: on the map, on the side opposite the cards,
        // beside the compass and control column (which own the outer edge), at
        // the top. The open panel stands in for it, so one surface at a time
        // draws the picture.
        val videoPlacement =
            if (video.windowEnabled && !videoExpanded) {
                with(density) {
                    videoWindowPlacement(
                        overlayWidth = maxWidth,
                        mapAreaWidth = if (landscapeCards) maxWidth - floatingCardWidth else maxWidth,
                        outerPad = outerPad,
                        gap = cardGap,
                        clockInset = if (landscapeCards) floatingCardWidth + cardGap else outerPad,
                        clockWidth = clockSize.width.toDp(),
                        clockHeight = clockSize.height.toDp(),
                    )
                }
            } else {
                null
            }

        // The turn card (issue #389 phase 4), in the choice card's corner; the
        // two never show together (turnCardStateOrNull). It takes the first
        // slot and form that fit, measured (turnCardPlacementOrNull), clear of
        // the speed readout and the video window, or shows nothing. Where the
        // card and the window do not both fit, the card has priority: it takes
        // its place as if the window were not there, and the window is not
        // drawn while the card shows; the player keeps playing, only the
        // window goes. The card's sizes count the widest distance, not the
        // current digits, so the window does not come and go from fix to fix.
        // Not before the clock and the speed readout have been measured: in
        // the first frame after a rotation their sizes are still zero, and the
        // window waits with the card, so it never shows for that one frame.
        // turnCardAndWindow is the one place that decides; TurnCardLayoutTest
        // checks every geometry at every display size.
        val turn = uiState.activeRoute?.turnCard
        val turnSlots = routeCardSlots(TurnCardMaxWidth).takeIf { clockSize != IntSize.Zero && speedHeightPx > 0 }
        val turnLayout =
            turnCardAndWindow(
                sizes = turn?.let { rememberTurnCardSizes(it, speedUnit) },
                slots = turnSlots,
                // The window's top and bottom edges: its width sets its height.
                window = videoPlacement?.let { it.top to it.top + it.width / VIDEO_ASPECT_RATIO },
                gap = cardGap,
            )
        // Neither the turn card nor the window is composed while that first
        // measure is pending: Presence does not animate on first composition,
        // so a card or a window there from the start appears with the
        // dashboard instead of fading in one frame later.
        val turnLayoutDecided = turn == null || turnSlots != null

        // The route overlays come and go through Presence, each drawing its
        // last state in its last place while it leaves: what sends one away
        // empties its state or its place in the frame its exit starts. The
        // window fades out while the turn card that takes its room fades in.
        // A window the turn card has priority over leaves the composition once
        // its exit ends, so it is then out of the semantics tree and takes no
        // taps.
        val shownWindow = videoPlacement?.takeIf { turnLayout.windowShown }
        val lastWindow = Motion.rememberLastNonNull(shownWindow)
        if (turnLayoutDecided) {
            Motion.Presence(
                visible = shownWindow != null,
                modifier =
                    lastWindow?.let { placement ->
                        Modifier
                            .align(if (mirror) Alignment.TopEnd else Alignment.TopStart)
                            .padding(
                                if (mirror) {
                                    PaddingValues(end = placement.start, top = placement.top)
                                } else {
                                    PaddingValues(start = placement.start, top = placement.top)
                                },
                            ).width(placement.width)
                            // Outside the fade's scale, and only while the window
                            // shows: a leaving window covers nothing.
                            .routeOverviewPart(
                                overviewBounds.takeIf { shownWindow != null },
                                RouteOverviewPart.VIDEO_WINDOW,
                            )
                    } ?: Modifier,
            ) {
                VideoWindow(
                    state = lastVideo,
                    pictureVisible = videoPictureVisible,
                    onAction = onVideoAction,
                    onExpand = onExpandVideo,
                    surface = videoSurface,
                    hazeState = hazeState,
                    glassConfig = glassConfig,
                    modifier = Modifier.testTag(DashboardTags.VIDEO_WINDOW),
                )
            }
        }

        // The route choice card (issue #389 phase 3), in the video window's
        // corner of the map and drawn over it: the card is brief, and the
        // window has nowhere else to go. Below the maximize panels, which
        // cover it while open.
        val shownChoice =
            uiState.activeRoute?.choice?.let { choice ->
                choice to routeCardPlacementFor(RouteChoiceCardMinWidth, RouteChoiceCardMaxWidth)
            }
        val lastChoice = Motion.rememberLastNonNull(shownChoice)
        Motion.Presence(
            visible = shownChoice != null,
            modifier =
                lastChoice?.let { (_, placement) ->
                    Modifier
                        .align(if (mirror) Alignment.TopEnd else Alignment.TopStart)
                        .padding(placement.insets(mirror))
                        .width(placement.width)
                        .heightIn(max = placement.maxHeight)
                        // Outside the fade's scale, so the card's settled place.
                        .routeOverviewPart(
                            overviewBounds.takeIf { shownChoice != null },
                            RouteOverviewPart.ROUTE_CHOICE,
                        )
                } ?: Modifier,
        ) {
            lastChoice?.let { (choice, _) ->
                RouteChoiceCard(
                    choice = choice,
                    speedUnit = speedUnit,
                    onSelect = { index -> onAction(HomeAction.SelectRouteCandidate(index)) },
                    onClose = { onAction(HomeAction.CloseRouteChoice) },
                    hazeState = hazeState,
                    glassConfig = glassConfig,
                    modifier = Modifier.testTag(DashboardTags.ROUTE_CHOICE),
                )
            }
        }

        val shownTurn = turn?.let { state -> turnLayout.card?.let { place -> state to place } }
        val lastTurn = Motion.rememberLastNonNull(shownTurn)
        if (turnLayoutDecided) {
            Motion.Presence(
                visible = shownTurn != null,
                modifier =
                    lastTurn?.let { (_, place) ->
                        Modifier
                            .align(if (mirror) Alignment.TopEnd else Alignment.TopStart)
                            .padding(place.placement.insets(mirror))
                            .width(place.placement.width)
                    } ?: Modifier,
            ) {
                lastTurn?.let { (state, place) ->
                    TurnCard(
                        state = state,
                        speedUnit = speedUnit,
                        form = place.form,
                        hazeState = hazeState,
                        glassConfig = glassConfig,
                        onToggleVoice = { onAction(HomeAction.ToggleSpokenPrompts) },
                        modifier = Modifier.testTag(DashboardTags.TURN_CARD),
                    )
                }
            }
        }

        // A tap on the margin ring around an open maximize panel dismisses it,
        // matching the modal sheets' scrim-tap behavior. The catcher is drawn
        // under the panels (they are later siblings) and OVER the cards, clock,
        // and speed overlay, so their taps cannot fire behind an open panel;
        // the panel's Surface blocks touch propagation, so panel-body taps
        // never reach it; the dock is outside this Box and stays operable.
        // pointerInput only — no visual scrim (the glass design keeps the map
        // visible) and no semantics node (the back gesture and the collapse
        // button remain the accessible dismiss paths). The dock-margin sliver
        // outside this Box is covered by the outer catcher in DashboardContent,
        // driven by this same [dismissOpenPanel].
        if (dismissOpenPanel != null) {
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .pointerInput(dismissOpenPanel) {
                            detectTapGestures { dismissOpenPanel() }
                        },
            )
        }

        // Drawn after (over) the cards but before the dock, which is a later
        // sibling of this Box — so the panel reaches exactly to the dock edge,
        // the map blurs through the glass, and the dock stays operable. The
        // maximize/minimize fades with a subtle scale so the panel grows into
        // place rather than popping; the exit renders panelNowPlaying so a
        // session ending mid-collapse still fades its last frame.
        Motion.Presence(
            visible = nowPlayingExpanded && expandedNowPlaying != null,
            tier = motionTier,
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
                    motionTier = motionTier,
                    modifier = Modifier.fillMaxSize(),
                    // Same motion gate as the card below it: the panel's lines
                    // scroll while parked and rest as an ellipsis once moving.
                    stationary = uiState.tripState.stationary,
                )
            }
        }

        Motion.Presence(
            visible = calendarExpanded && expandedCalendar != null,
            tier = motionTier,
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
                    motionTier = motionTier,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Motion.Presence(
            visible = weatherExpanded && expandedWeather != null,
            tier = motionTier,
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
                    motionTier = motionTier,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Motion.Presence(
            visible = tripExpanded,
            tier = motionTier,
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
            TripPanel(
                onClose = onCloseTrip,
                speedUnit = speedUnit,
                settled = settled,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Motion.Presence(
            visible = videoExpanded && video.windowEnabled,
            tier = motionTier,
            modifier = Modifier.fillMaxSize().padding(outerPad),
        ) {
            VideoPanel(
                state = lastVideo,
                pictureVisible = videoPictureVisible,
                onAction = onVideoAction,
                onCollapse = onCloseVideo,
                surface = videoSurface,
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
            tier = motionTier,
            modifier = Modifier.fillMaxSize().padding(outerPad),
        ) {
            AppDrawerPanelHost(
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
            tier = motionTier,
            modifier = Modifier.fillMaxSize().padding(outerPad),
        ) {
            DestinationPanelHost(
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
}

// The share of the map's width that [reserve] covers from one side edge, as the map
// takes it (MapConfig.rightSafeFraction / leftSafeFraction). Not capped here: the map
// page bounds how far the marker moves (webmap/src/style.ts markerXFraction), and a
// cap of its own here (0.45, once) left the marker short of the middle of the exposed
// strip on a narrow screen with the dock on the cards' side.
private fun sideSafeFraction(
    reserve: Dp,
    width: Dp,
): Float = if (width > 0.dp) (reserve / width).coerceIn(0f, 1f) else 0f

// The info cards' report to the route overview, on the node Presence fades: its
// settled place, outside the fade's scale. Not while the cards are aside: cards
// that leave cover nothing, from the frame their exit starts, so nothing a
// fading node measures reaches the rectangle.
private fun Modifier.infoCardsOverviewPart(
    overviewBounds: RouteOverviewBounds?,
    infoCardsAside: Boolean,
): Modifier = routeOverviewPart(overviewBounds.takeIf { !infoCardsAside }, RouteOverviewPart.INFO_CARDS)

// How far above the overlay box's bottom edge the speed readout ends. In landscape one
// card gap, above the edge or the dock. In portrait the card band's extent and no more:
// the band pads its cards by the same gap at the top, so the readout sits one gap above
// the cards, like each card above its neighbour.
private fun speedOverlayBottomInset(
    bottomCards: Boolean,
    cardGap: Dp,
    bottomCardExtent: Dp,
): Dp = if (bottomCards) bottomCardExtent else cardGap

// The horizontal inset for a dashboard overlay that sits on the card side of the
// screen — [horizontal] rides the end edge for the default RIGHT driver and flips to
// the start edge when [mirror] anchors the dashboard to a LEFT driver. [top] / [bottom]
// carry the unchanged vertical insets. Overlays opposite the cards (the map controls)
// invert the alignment themselves; this helper only builds the card-side reserve.
private fun cardSideInset(
    mirror: Boolean,
    horizontal: Dp,
    top: Dp = 0.dp,
    bottom: Dp = 0.dp,
): PaddingValues =
    if (mirror) {
        PaddingValues(start = horizontal, top = top, bottom = bottom)
    } else {
        PaddingValues(end = horizontal, top = top, bottom = bottom)
    }

/**
 * Test tags on the dashboard's overlays, so layout tests can check that the
 * video window keeps clear of each of them.
 */
internal object DashboardTags {
    const val COMPASS = "dashboard-compass"
    const val MAP_CONTROLS = "dashboard-map-controls"
    const val CLOCK = "dashboard-clock"
    const val SPEED = "dashboard-speed"
    const val CARDS = "dashboard-cards"
    const val VIDEO_WINDOW = "dashboard-video-window"
    const val VIDEO_PANEL = "dashboard-video-panel"
    const val ROUTE_CHOICE = "dashboard-route-choice"
    const val TURN_CARD = "dashboard-turn-card"
    const val TURN_CARD_VOICE = "dashboard-turn-card-voice"
    const val DOCK = "dashboard-dock"
}

// Where the video window sits, as insets from the top corner on the side
// opposite the cards, and how wide it is.
private data class VideoWindowPlacement(
    val start: Dp,
    val top: Dp,
    val width: Dp,
)

// The window clears the outer column the compass and the map control column
// share, so neither is covered whatever the height. It is about a third of the
// map area's width (16:9 sets the height), between a floor that keeps its
// 16 sp line and 64 dp button legible and a ceiling that keeps it small on a
// wide panel, and never wider than the map area leaves beside that column. It
// sits in the top row when that row has room beside the clock, which sits in
// the top corner on the card side; otherwise it drops below the clock, which
// keeps it in the upper part of the map, clear of the speed readout at the
// bottom and of the self-marker, which the map places below centre or, where
// the bottom overlays pass the middle, just above the readout
// (VideoWindowLayoutTest checks it on every geometry).
private fun videoWindowPlacement(
    overlayWidth: Dp,
    mapAreaWidth: Dp,
    outerPad: Dp,
    gap: Dp,
    clockInset: Dp,
    clockWidth: Dp,
    clockHeight: Dp,
): VideoWindowPlacement {
    val start = mapControlsClearance(outerPad, gap)
    val width =
        (mapAreaWidth * VIDEO_WINDOW_WIDTH_FRACTION)
            .coerceIn(VideoWindowMinWidth, VideoWindowMaxWidth)
            .coerceAtMost(mapAreaWidth - start - outerPad)
    val topRowRoom = overlayWidth - clockInset - clockWidth - gap - start
    val top = if (width <= topRowRoom) outerPad else outerPad + maxOf(clockHeight, MapCompassSize) + gap
    return VideoWindowPlacement(start = start, top = top, width = width)
}

// The video window's width as a share of the map area, and its bounds.
private const val VIDEO_WINDOW_WIDTH_FRACTION = 1f / 3f
private val VideoWindowMinWidth: Dp = 240.dp
private val VideoWindowMaxWidth: Dp = 480.dp

// The inset from the edge opposite the cards that clears the column the
// compass and the map control column share, plus a gap: where the video window
// and the route choice card start.
private fun mapControlsClearance(
    outerPad: Dp,
    gap: Dp,
): Dp = outerPad + maxOf(MapCompassSize, MapControlsStripWidth) + gap

// Where a route card (the route choice card, the turn card) sits, as insets
// from the top corner on the side opposite the cards, how wide it is, and how
// tall it may grow.
internal data class RouteCardPlacement(
    val start: Dp,
    val top: Dp,
    val width: Dp,
    val maxHeight: Dp,
) {
    fun insets(mirror: Boolean): PaddingValues =
        if (mirror) PaddingValues(end = start, top = top) else PaddingValues(start = start, top = top)
}

// The two places a route card may take, both starting past the compass and
// control column, as the video window does: the top row beside the clock,
// where it has the most height, and below the clock, where it takes the map
// area's width. [topRowRoom] is the top row's width before the card's cap.
// Either way the compass, the control column, the clock and the cards stay
// uncovered, and [RouteCardPlacement.maxHeight] keeps the card above the speed
// readout's top edge and above the highest the vehicle's chevron can come (the
// caller's speedTop); RouteChoiceLayoutTest and TurnCardLayoutTest check both on
// every geometry.
internal data class RouteCardSlots(
    val topRow: RouteCardPlacement,
    val belowClock: RouteCardPlacement,
    val topRowRoom: Dp,
) {
    // The route choice card's place: the top row where it leaves room for
    // [cardMinWidth] (its three tiles), as on a phone in landscape, else
    // below the clock. Its tiles scroll inside it only where the speed
    // readout leaves less room than its own height.
    fun placement(cardMinWidth: Dp): RouteCardPlacement = if (topRowRoom >= cardMinWidth) topRow else belowClock
}

// [speedTop] is the speed readout's top edge, from the top of the overlay box;
// each slot is [cardMaxWidth] wide at most.
private fun routeCardSlots(
    overlayWidth: Dp,
    mapAreaWidth: Dp,
    outerPad: Dp,
    gap: Dp,
    clockInset: Dp,
    clockWidth: Dp,
    clockHeight: Dp,
    speedTop: Dp,
    cardMaxWidth: Dp,
): RouteCardSlots {
    val start = mapControlsClearance(outerPad, gap)
    val topRowRoom = overlayWidth - clockInset - clockWidth - gap - start

    fun slot(
        top: Dp,
        room: Dp,
    ) = RouteCardPlacement(
        start = start,
        top = top,
        width = room.coerceIn(0.dp, cardMaxWidth),
        maxHeight = (speedTop - gap - top).coerceAtLeast(0.dp),
    )
    return RouteCardSlots(
        topRow = slot(top = outerPad, room = topRowRoom),
        belowClock =
            slot(top = outerPad + maxOf(clockHeight, MapCompassSize) + gap, room = mapAreaWidth - start - outerPad),
        topRowRoom = topRowRoom,
    )
}

/** Where the turn card goes, and in which form: decided once, and drawn as decided. */
internal data class TurnCardPlace(
    val placement: RouteCardPlacement,
    val form: TurnCardForm,
)

/** What the dashboard draws of the turn card and the video window in a frame. */
internal data class TurnCardAndWindow(
    val card: TurnCardPlace?,
    /** Whether the video window, where it is on, may show. */
    val windowShown: Boolean,
)

/**
 * Return what the dashboard draws of the turn card and the video window: the one place that decides both. [sizes] is
 * null where the route has no turn card, [slots] null until the clock and the speed readout have been measured, and
 * [window] null where the video window is off, else its top and bottom edges.
 *
 * Where the card and the window fit side by side, both show. Where they do not, the card takes its place as if the
 * window were not there and the window does not show; where no card fits even then, the window shows as ever. While a
 * turn card waits for the first measure, the window waits with it, so it never shows for one frame and goes.
 */
internal fun turnCardAndWindow(
    sizes: TurnCardSizes?,
    slots: RouteCardSlots?,
    window: Pair<Dp, Dp>?,
    gap: Dp,
): TurnCardAndWindow =
    when {
        sizes == null -> {
            TurnCardAndWindow(card = null, windowShown = true)
        }

        slots == null -> {
            TurnCardAndWindow(card = null, windowShown = false)
        }

        else -> {
            turnCardPlaceOrNull(sizes, slots, window, gap)?.let { TurnCardAndWindow(it, windowShown = true) }
                ?: turnCardPlaceOrNull(sizes, slots, window = null, gap = gap)?.let {
                    TurnCardAndWindow(it, windowShown = window == null)
                }
                ?: TurnCardAndWindow(card = null, windowShown = true)
        }
    }

/**
 * Return where the turn card goes, or null for no card: the first of the full card in the top row, the full card
 * below the clock, the compact card below the clock and the compact card in the top row that [sizes] say fits. The
 * video [window], its top and bottom edges where it shows, starts where the card does, so a slot it reaches into, or
 * reaches within [gap] of, is not available, and a slot above it ends [gap] above it.
 */
private fun turnCardPlaceOrNull(
    sizes: TurnCardSizes,
    slots: RouteCardSlots,
    window: Pair<Dp, Dp>?,
    gap: Dp,
): TurnCardPlace? {
    val topRow = slots.topRow.clearOf(window, gap)
    val belowClock = slots.belowClock.clearOf(window, gap)
    return listOf(topRow to true, belowClock to true, belowClock to false, topRow to false)
        .firstNotNullOfOrNull { (slot, full) ->
            slot?.let { place ->
                sizes
                    .formOrNull(place.width, place.maxHeight)
                    ?.takeIf { form -> (form == TurnCardForm.FULL) == full }
                    ?.let { form -> TurnCardPlace(place, form) }
            }
        }
}

// This slot as it stays clear of the [video] window's top and bottom edges: unchanged where the window ended above
// it, ending [gap] above a window below it, and not available where the window reaches into it.
private fun RouteCardPlacement.clearOf(
    video: Pair<Dp, Dp>?,
    gap: Dp,
): RouteCardPlacement? =
    when {
        video == null -> this
        video.first > top -> copy(maxHeight = minOf(maxHeight, (video.first - gap - top).coerceAtLeast(0.dp)))
        top < video.second + gap -> null
        else -> this
    }

// Margins that float the dock off its free edges by [margin] (a vertical rail's
// inner edge faces the dashboard, where the overlay inset already opens the gap).
// A horizontal bar floats off its start / end / hosting edges — the fixed pill
// centres within that inset band and the weight-shared fallback fills it; a
// vertical rail floats off its top / bottom / hosting edges.
private fun dockFloatPadding(
    position: DockPosition,
    margin: Dp,
): PaddingValues =
    when (position) {
        DockPosition.BOTTOM -> PaddingValues(start = margin, end = margin, bottom = margin)
        DockPosition.TOP -> PaddingValues(start = margin, end = margin, top = margin)
        DockPosition.LEFT -> PaddingValues(top = margin, bottom = margin, start = margin)
        DockPosition.RIGHT -> PaddingValues(top = margin, bottom = margin, end = margin)
    }

// Padding that keeps the overlay region clear of the dock on its hosting edge.
private fun dockEdgePadding(
    position: DockPosition,
    extent: Dp,
): PaddingValues =
    when (position) {
        DockPosition.BOTTOM -> PaddingValues(bottom = extent)
        DockPosition.TOP -> PaddingValues(top = extent)
        DockPosition.LEFT -> PaddingValues(start = extent)
        DockPosition.RIGHT -> PaddingValues(end = extent)
    }

// Alignment that pins the dock to its hosting edge within the full-screen box.
private fun dockAlignment(position: DockPosition): Alignment =
    when (position) {
        DockPosition.BOTTOM -> Alignment.BottomCenter
        DockPosition.TOP -> Alignment.TopCenter
        DockPosition.LEFT -> Alignment.CenterStart
        DockPosition.RIGHT -> Alignment.CenterEnd
    }

// Whether the date-only calendar card wraps its head instead of taking the
// weighted calendar + weather row. Only without the weather card: beside it the
// calendar keeps the row's height, as the agenda card does, so the pair still
// reads as one row with both heads on the shared hero line.
private fun calendarWrapsHead(
    panels: PanelVisibility,
    calendarDateOnly: Boolean,
): Boolean = calendarDateOnly && panels.calendar && !panels.weather

// The floating info cards: the calendar+weather row stacked over the music card,
// hosted in the landscape right column or the portrait bottom band. Each card gets
// the shared glass treatment so the map shows through.
@Composable
private fun FloatingCardColumn(
    uiState: HomeUiState,
    temperatureUnit: TemperatureUnit,
    speedUnit: SpeedUnit,
    panels: PanelVisibility,
    cardGap: Dp,
    calendarTrailing: Boolean,
    is24Hour: Boolean,
    hazeState: HazeState,
    glassConfig: GlassConfig,
    onAction: (HomeAction) -> Unit,
    onExpandNowPlaying: () -> Unit,
    onExpandCalendar: () -> Unit,
    onExpandWeather: () -> Unit,
    motionTier: MotionTier,
    modifier: Modifier = Modifier,
    spectrum: StateFlow<FloatArray?>? = null,
    calendarDateOnly: Boolean = false,
    musicShowAlbum: Boolean = true,
    musicShowArt: Boolean = true,
) {
    val calendar: @Composable (Modifier) -> Unit = { cardModifier ->
        CalendarCard(
            snapshot = uiState.calendar,
            is24Hour = is24Hour,
            onExpand = onExpandCalendar,
            hazeState = hazeState,
            glassConfig = glassConfig,
            motionTier = motionTier,
            modifier = cardModifier,
            dateOnly = calendarDateOnly,
        )
    }
    val weather: @Composable (Modifier) -> Unit = { cardModifier ->
        WeatherCard(
            snapshot = uiState.weather,
            temperatureUnit = temperatureUnit,
            speedUnit = speedUnit,
            is24Hour = is24Hour,
            onExpand = onExpandWeather,
            hazeState = hazeState,
            glassConfig = glassConfig,
            motionTier = motionTier,
            modifier = cardModifier,
        )
    }
    val music: @Composable (Modifier) -> Unit = { cardModifier ->
        MusicCard(
            state = uiState.musicState,
            onCommand = { command -> onAction(HomeAction.Music(command)) },
            onConnect = { onAction(HomeAction.ConnectMusicPlayer) },
            onLaunchSource = { packageName -> onAction(HomeAction.LaunchMusicSource(packageName)) },
            onExpand = onExpandNowPlaying,
            onPlay = { onAction(HomeAction.PlayDefaultMusic) },
            onResume = { packageName -> onAction(HomeAction.ResumeLastPlayed(packageName)) },
            hazeState = hazeState,
            glassConfig = glassConfig,
            modifier = cardModifier,
            spectrum = spectrum,
            showAlbum = musicShowAlbum,
            showArt = musicShowArt,
            motionTier = motionTier,
            // Parked, long title / artist / album lines may scroll to full
            // length; moving, they stay a static ellipsis to keep the ambient
            // card glanceable while driving.
            stationary = uiState.tripState.stationary,
        )
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(cardGap)) {
        // Calendar + weather pair in a row so each keeps its designed height instead
        // of stacking three full cards into a column too short for them; a single
        // visible card takes the whole row. The row is the only weighted child, so it
        // grows to fill whatever height the content-height music card below leaves.
        // The one exception is a lone date-only calendar: nothing in it needs the
        // row's height, so it wraps its head and the map takes the rest.
        if (calendarWrapsHead(panels, calendarDateOnly)) {
            calendar(Modifier.fillMaxWidth())
        } else if (panels.calendar || panels.weather) {
            Row(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(cardGap),
            ) {
                // The pair reads calendar-first, but a mirrored (LEFT-driver)
                // landscape cluster trails the calendar instead so it rides the
                // clock-facing inner edge — the clock pairs with the calendar
                // on both driver sides.
                listOfNotNull(
                    calendar.takeIf { panels.calendar },
                    weather.takeIf { panels.weather },
                ).let { pair -> if (calendarTrailing) pair.reversed() else pair }
                    .forEach { card -> card(Modifier.weight(1f).fillMaxHeight()) }
            }
        }
        // The music card sizes to its own content height (no weight): the row above
        // takes all the remaining column height, so no space is left as an empty band
        // and the card never stretches past its content on a tall display.
        if (panels.music) music(Modifier.fillMaxWidth())
    }
}

// Below either breakpoint the dashboard switches to its compact spacing. The
// thresholds are deliberately coarse: they separate small / short head units from
// large in-dash panels without targeting any one resolution. The height threshold
// sits above the common ~512 dp 5:3 projection so those short landscapes take the
// tighter spacing, leaving more room for the floating cards.
private val CompactHeightBreakpoint: Dp = 560.dp
private val CompactWidthBreakpoint: Dp = 600.dp

// Compact outer spacing; the comfortable value is the FemtoDimens default used on
// large panels. The inter-card gap reuses this same value (cardGap = outerPad) so
// panel margins stay uniform.
private val CompactScreenPadding: Dp = 12.dp

// Extra room kept above the speed overlay so the self-marker chevron (and most of
// its ripple) clears it; together with the panel gap (cardGap) it forms the bottom
// band the marker drop must avoid (MapConfig.bottomSafeFraction).
private val MarkerOverlayClearance: Dp = 20.dp

/**
 * Half the vehicle chevron's box: webmap/index.html draws #self-marker's svg 34 px (dp in the WebView) square, its tip
 * at the top edge's middle.
 */
internal val ChevronHalfBox: Dp = 17.dp

/**
 * Return the vertical squash the map's [tiltDeg] puts on the chevron: the page lays it on the ground with
 * `perspective(600px) rotateX(tilt)` (webmap/src/chevron.ts), whose first-order effect is cos(tilt); the perspective
 * shrinks the receding top further.
 */
internal fun chevronSquash(tiltDeg: Int): Float = cos(Math.toRadians(tiltDeg.toDouble())).toFloat()

/**
 * Return an upper bound on how far above its centre the vehicle's chevron draws on the map [mapConfig] describes. On
 * the OpenStreetMap map it points up heading-up, so its tip reaches half the box; north-up turns it in plane, so a
 * corner of the box may come to the top; either is squashed by the tilt. On Google the page lays no perspective on a
 * raster map and turns the chevron there, and the launcher cannot tell raster from vector (Automatic leaves it to the
 * provider), so the corner counts unsquashed.
 */
internal fun chevronReach(mapConfig: MapConfig): Dp =
    with(mapConfig) {
        when (backend) {
            MapBackend.OSM -> ChevronHalfBox * (if (northUp) CornerPerHalfSide else 1f) * chevronSquash(tiltDeg)
            MapBackend.GOOGLEMAPS -> ChevronHalfBox * CornerPerHalfSide
        }
    }

// The box's corner distance from its centre, per half side.
private val CornerPerHalfSide = sqrt(2f)

// The landscape floating card column scales with the viewport so the side-by-side
// calendar + weather cards keep usable width, clamped at both ends. The fraction
// derives MapConfig.rightSafeFraction without a second layout pass; ~0.40 leaves
// the bulk of a 5:3 (853 dp) panel for the map, the min keeps a 16:9 unit's cards
// legible, and the max stops an ultra-wide panel from eating the map.
private const val FLOATING_CARD_WIDTH_FRACTION = 0.40f
private val FloatingCardWidthMin: Dp = 260.dp
private val FloatingCardWidthMax: Dp = 350.dp

// Cap on the floating card cluster's height (right column and portrait band) so the
// cards keep their designed proportions on tall displays (1080 dp+) instead of
// stretching — the music card especially — into sparse glass; the freed height goes
// to the full-bleed map. Sits above the 720 dp head-unit column, which still fills.
private val CardClusterMaxHeight: Dp = 680.dp

// The share of the height the portrait bottom card band takes (capped by
// CardClusterMaxHeight on tall panels).
private const val PORTRAIT_CARD_HEIGHT_FRACTION = 0.52f

// Responsive previews. HomeUiState.Initial renders the empty/loading states (no
// network/GL in a preview), which is enough to lock the responsive arrangement
// across head-unit geometries. These dimensions are test cases, not targets.
@PreviewLightDark
@Preview(name = "Dashboard - 16:9", widthDp = 640, heightDp = 360)
@Composable
private fun DashboardScaffoldLandscapePreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial,
            is24Hour = true,
            showClockSeconds = true,
            speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
            temperatureUnit = TemperatureUnit.CELSIUS,
            mapConfig = MapConfig(),
            panels = PanelVisibility(),
            glassConfig = GlassConfig(),
            onAction = {},
        )
    }
}

@PreviewLightDark
@Preview(name = "Dashboard - 8:3 ultra-wide", widthDp = 640, heightDp = 240)
@Composable
private fun DashboardScaffoldUltraWidePreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial,
            is24Hour = true,
            showClockSeconds = true,
            speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
            temperatureUnit = TemperatureUnit.CELSIUS,
            mapConfig = MapConfig(),
            panels = PanelVisibility(),
            glassConfig = GlassConfig(),
            onAction = {},
        )
    }
}

// The real Carlinkit-class projection: 800x480 px at 150 dpi = 853x512 dp (5:3).
// Wider and shorter in dp than the 16:9 case, so it is the binding geometry for
// the floating-card width reservation and the marker safe region.
@PreviewLightDark
@Preview(name = "Dashboard - 5:3 head unit", widthDp = 853, heightDp = 512)
@Composable
private fun DashboardScaffoldHeadUnitPreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial,
            is24Hour = true,
            showClockSeconds = true,
            speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
            temperatureUnit = TemperatureUnit.CELSIUS,
            mapConfig = MapConfig(),
            panels = PanelVisibility(),
            glassConfig = GlassConfig(),
            onAction = {},
        )
    }
}

@PreviewLightDark
@Preview(name = "Dashboard - portrait", widthDp = 360, heightDp = 640)
@Composable
private fun DashboardScaffoldPortraitPreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial,
            is24Hour = true,
            showClockSeconds = true,
            speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
            temperatureUnit = TemperatureUnit.CELSIUS,
            mapConfig = MapConfig(),
            panels = PanelVisibility(),
            glassConfig = GlassConfig(),
            onAction = {},
        )
    }
}

// Dock as a left rail on the 5:3 head unit: the map content reflows into the
// remaining width and the nav buttons share the rail height.
@PreviewLightDark
@Preview(name = "Dashboard - left rail dock", widthDp = 853, heightDp = 512)
@Composable
private fun DashboardScaffoldLeftRailPreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial,
            is24Hour = true,
            showClockSeconds = true,
            speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
            temperatureUnit = TemperatureUnit.CELSIUS,
            mapConfig = MapConfig(),
            panels = PanelVisibility(),
            glassConfig = GlassConfig(),
            onAction = {},
            dockPosition = DockPosition.LEFT,
        )
    }
}

// Calendar hidden: the weather + music cards reflow, exercising the
// partial-visibility path.
@PreviewLightDark
@Preview(name = "Dashboard - calendar hidden", widthDp = 853, heightDp = 512)
@Composable
private fun DashboardScaffoldHiddenPanelPreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial,
            is24Hour = true,
            showClockSeconds = true,
            speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
            temperatureUnit = TemperatureUnit.CELSIUS,
            mapConfig = MapConfig(),
            panels = PanelVisibility(calendar = false),
            glassConfig = GlassConfig(),
            onAction = {},
        )
    }
}

// Date-only calendar with the weather card hidden: the calendar wraps its head,
// so the landscape column ends below the music card and the map takes the rest.
// Unlike the previews above, these carry a calendar snapshot: without one the
// date-only card is an empty frame and shows nothing of the mode.
@PreviewLightDark
@Preview(name = "Dashboard - date-only calendar", widthDp = 853, heightDp = 512)
@Composable
private fun DashboardScaffoldDateOnlyPreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial.copy(calendar = PreviewCalendarSnapshot),
            is24Hour = true,
            showClockSeconds = true,
            speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
            temperatureUnit = TemperatureUnit.CELSIUS,
            mapConfig = MapConfig(),
            panels = PanelVisibility(weather = false),
            glassConfig = GlassConfig(),
            onAction = {},
            calendarDateOnly = true,
        )
    }
}

// The same in portrait: the bottom band shrinks to its cards and the speed
// overlay follows it down.
@PreviewLightDark
@Preview(name = "Dashboard - date-only calendar, portrait", widthDp = 360, heightDp = 640)
@Composable
private fun DashboardScaffoldDateOnlyPortraitPreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial.copy(calendar = PreviewCalendarSnapshot),
            is24Hour = true,
            showClockSeconds = true,
            speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
            temperatureUnit = TemperatureUnit.CELSIUS,
            mapConfig = MapConfig(),
            panels = PanelVisibility(weather = false),
            glassConfig = GlassConfig(),
            onAction = {},
            calendarDateOnly = true,
        )
    }
}
