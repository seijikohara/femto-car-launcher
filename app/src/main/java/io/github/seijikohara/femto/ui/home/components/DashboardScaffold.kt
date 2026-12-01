package io.github.seijikohara.femto.ui.home.components

import android.location.Location
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DockWidth
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.data.display.MapBackend
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.ReceivedPlace
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.home.HomeUiState
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.video.VideoAction
import io.github.seijikohara.femto.ui.video.VideoUiState
import kotlinx.coroutines.flow.StateFlow
import java.time.Clock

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
    val overviewHost =
        rememberRouteOverviewHost(
            choiceSession = choiceSession,
            osmMap = mapConfig.backend == MapBackend.OSM,
            hasFix = uiState.location != null,
            onAdjustZoom = { onAction(HomeAction.AdjustMapZoom(it)) },
        )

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
                .routeOverviewPart(overviewHost.partBounds, RouteOverviewPart.MAP),
        recenterNonce = recenterNonce,
        online = online,
        onFollowChange = { following = it },
        onBearingChange = { bearingDeg = it },
        onOpenLicenses = { onAction(HomeAction.OpenLicenses) },
        mapSurface = mapSurface,
        attributionBottomInset = attributionBottomInset,
        route =
            MapRouteLayer(
                line = uiState.activeRoute?.line,
                alternatives = uiState.activeRoute?.alternativeLines.orEmpty(),
                vehicle = uiState.activeRoute?.vehicleOnLine,
                overview = overviewHost.request,
            ),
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
        onOverviewChange = overviewHost.onOverviewChange,
        onTakesOverviewChange = overviewHost.onTakesOverviewChange,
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
        driverSide = driverSide,
        onRecenter = { recenterNonce++ },
        onZoom = overviewHost.onZoom,
        overviewBounds = overviewHost.partBounds,
        infoCardsAside = overviewHost.infoCardsAside,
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
            }.routeOverviewPart(overviewHost.partBounds, RouteOverviewPart.DOCK)
                .testTag(DashboardTags.DOCK),
    )
}
