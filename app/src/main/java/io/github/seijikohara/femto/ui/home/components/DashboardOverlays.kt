package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.data.places.ReceivedPlace
import io.github.seijikohara.femto.data.routing.RerouteStatus
import io.github.seijikohara.femto.data.routing.RouteRowTime
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.home.HomeUiState
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.Motion
import io.github.seijikohara.femto.ui.video.VideoAction
import io.github.seijikohara.femto.ui.video.VideoUiState
import kotlinx.coroutines.flow.StateFlow
import java.time.Clock

// The dashboard's glass overlay tree that floats over the map — map controls, the
// clock and speed overlays, and the floating info cards; the seven maximize
// panels are hosted beside it (DashboardPanelHosts). The caller keeps the map
// (the blur source), the dock, and every
// panel's expanded state composed one level up, outside this tree, and supplies
// the dock-edge inset through [modifier] so the overlays never sit under the
// dock's nav buttons while the map shows through behind it.
@Composable
internal fun DashboardOverlays(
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
    // DashboardScaffold), which the band reports back through
    // onWrappedBandHeightChange while it wraps its cards.
    bottomCardBand: Dp,
    bottomCardExtent: Dp,
    onWrappedBandHeightChange: (Int) -> Unit,
    // The middle of the map in this box's frame, and how far above its centre the chevron
    // draws (see DashboardScaffold).
    markerMiddle: Dp,
    chevronReach: Dp,
    floatingCardWidth: Dp,
    hazeState: HazeState,
    // The live map's camera (held by DashboardScaffold): the control column
    // reads whether it follows and bumps its recentre nonce, the compass reads
    // its bearing.
    camera: MapCameraBridge,
    // Which side the info-dense dashboard anchors to: RIGHT (default) keeps today's
    // layout; LEFT mirrors every alignment/padding site (start <-> end) so the cards,
    // clock, map controls, and speed reserve all flip to the driver's side.
    driverSide: DriverSide,
    // The zoom buttons' press, +1 or −1: the persisted zoom, or the route
    // overview's own steps while it shows (see DashboardScaffold).
    onZoom: (Int) -> Unit,
    // Where each overlay reports its bounds while a route choice is open; null
    // otherwise (see DashboardScaffold).
    overviewBounds: RouteOverviewBounds?,
    // Whether the info cards are aside for the route overview (see
    // DashboardScaffold).
    infoCardsAside: Boolean,
    // The speed readout's measured height, held by DashboardScaffold, which the
    // readout reports through onSpeedHeightChange: the route choice card stops
    // above it (routeCardPlacement).
    speedHeightPx: Int,
    onSpeedHeightChange: (Int) -> Unit,
    onAction: (HomeAction) -> Unit,
    // Every panel's expanded state is owned by the parent (see DashboardScaffold:
    // the hoist lets one dismiss definition drive catchers on both sides of the
    // dock inset); this tree renders the panels, opens and closes them, and
    // hands the destination panel the point a long press on the map picked.
    panelsState: DashboardPanelsState,
    video: VideoUiState,
    videoPictureVisible: Boolean,
    onVideoAction: (VideoAction) -> Unit,
    videoSurface: @Composable (Modifier) -> Unit,
    fullscreen: Boolean,
    // A place another app sent, for the destination panel to take.
    receivedPlace: ReceivedPlace?,
    modifier: Modifier = Modifier,
    spectrum: StateFlow<FloatArray?>? = null,
    calendarDateOnly: Boolean = false,
    musicShowAlbum: Boolean = true,
    musicShowArt: Boolean = true,
    clock: Clock = Clock.systemDefaultZone(),
) {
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
            modifier =
                Modifier
                    .align(if (mirror) Alignment.TopEnd else Alignment.TopStart)
                    .padding(outerPad)
                    .routeOverviewPart(overviewBounds.takeIf { mapShown }, RouteOverviewPart.COMPASS),
        ) {
            MapCompass(
                // Bearing flows down as a deferred read (a lambda), not a Float: it updates
                // at up to ~6.7 Hz while turning in heading-up mode, and reading it here
                // would recompose this whole overlay body and re-run the layout math on
                // every event. MapCompass invokes it inside its graphicsLayer instead,
                // confining the churn to the layer phase.
                bearingDeg = { camera.bearingDeg },
                onTap = { onAction(HomeAction.ToggleMapNorthUp) },
                hazeState = hazeState,
                glassConfig = glassConfig,
                modifier = Modifier.testTag(DashboardTags.COMPASS),
            )
        }
        Motion.Presence(
            visible = mapShown,
            modifier =
                Modifier
                    .align(if (mirror) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(if (mirror) PaddingValues(end = outerPad) else PaddingValues(start = outerPad))
                    .routeOverviewPart(overviewBounds.takeIf { mapShown }, RouteOverviewPart.MAP_CONTROLS),
        ) {
            MapControlColumn(
                showLocate = true,
                following = camera.following,
                onLocate = { camera.recenterNonce++ },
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
                onExpand = { panelsState.open(DashboardPanel.TRIP) },
                route = uiState.activeRoute?.progress,
                reroute = uiState.activeRoute?.reroute ?: RerouteStatus.NONE,
                onClearRoute = { onAction(HomeAction.ClearRoute) },
                clock = clock,
                routeTime = uiState.activeRoute?.rowTime ?: RouteRowTime.ARRIVAL,
                modifier =
                    Modifier
                        .onSizeChanged { onSpeedHeightChange(it.height) }
                        .routeOverviewPart(overviewBounds, RouteOverviewPart.SPEED)
                        .testTag(DashboardTags.SPEED),
            )
        }

        // The info cards step aside for the route overview (infoCardsAside)
        // through Presence, which takes away their drawing and, once they have
        // faded, their nodes, so they take no touch while they are away. Nothing
        // placed relative to them moves: the clock, the speed readout, the route
        // cards and the map's safe area all read landscapeCards, bottomCards and
        // the sizes DashboardScaffold computes, never whether the cards are
        // composed. The one size the cards report back, the wrapping portrait
        // band's height, keeps its last value, because the node that reports
        // it leaves with them instead of measuring empty.
        if (landscapeCards || bottomCards) {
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
                    onExpandNowPlaying = { panelsState.open(DashboardPanel.NOW_PLAYING) },
                    onExpandCalendar = { panelsState.open(DashboardPanel.CALENDAR) },
                    onExpandWeather = { panelsState.open(DashboardPanel.WEATHER) },
                    spectrum = spectrum,
                    calendarDateOnly = calendarDateOnly,
                    musicShowAlbum = musicShowAlbum,
                    musicShowArt = musicShowArt,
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
            if (video.windowEnabled && !panelsState.isOpen(DashboardPanel.VIDEO)) {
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
                    onExpand = { panelsState.open(DashboardPanel.VIDEO) },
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
        // outside this Box is covered by the outer catcher in DashboardScaffold,
        // driven by the same first open panel ([DashboardPanelsState.firstOpen]).
        val firstOpenPanel = panelsState.firstOpen
        if (firstOpenPanel != null) {
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .pointerInput(firstOpenPanel) {
                            detectTapGestures { panelsState.close(firstOpenPanel) }
                        },
            )
        }

        DashboardPanelHosts(
            uiState = uiState,
            is24Hour = is24Hour,
            speedUnit = speedUnit,
            temperatureUnit = temperatureUnit,
            glassConfig = glassConfig,
            outerPad = outerPad,
            hazeState = hazeState,
            onAction = onAction,
            nowPlayingExpanded = panelsState.isOpen(DashboardPanel.NOW_PLAYING),
            onCloseNowPlaying = { panelsState.close(DashboardPanel.NOW_PLAYING) },
            calendarExpanded = panelsState.isOpen(DashboardPanel.CALENDAR),
            onCloseCalendar = { panelsState.close(DashboardPanel.CALENDAR) },
            weatherExpanded = panelsState.isOpen(DashboardPanel.WEATHER),
            onCloseWeather = { panelsState.close(DashboardPanel.WEATHER) },
            tripExpanded = panelsState.isOpen(DashboardPanel.TRIP),
            onCloseTrip = { panelsState.close(DashboardPanel.TRIP) },
            video = video,
            lastVideo = lastVideo,
            videoPictureVisible = videoPictureVisible,
            onVideoAction = onVideoAction,
            videoSurface = videoSurface,
            fullscreen = fullscreen,
            videoExpanded = panelsState.isOpen(DashboardPanel.VIDEO),
            onCloseVideo = { panelsState.close(DashboardPanel.VIDEO) },
            appsExpanded = panelsState.isOpen(DashboardPanel.APPS),
            onCloseApps = { panelsState.close(DashboardPanel.APPS) },
            destinationExpanded = panelsState.isOpen(DashboardPanel.DESTINATION),
            onCloseDestination = { panelsState.close(DashboardPanel.DESTINATION) },
            mapPick = panelsState.mapPick,
            onConsumeMapPick = { panelsState.mapPick = null },
            receivedPlace = receivedPlace,
            spectrum = spectrum,
            musicShowAlbum = musicShowAlbum,
            musicShowArt = musicShowArt,
        )
    }
}

// The info cards' report to the route overview, on the node Presence fades: its
// settled place, outside the fade's scale. Not while the cards are aside: cards
// that leave cover nothing, from the frame their exit starts, so nothing a
// fading node measures reaches the rectangle.
private fun Modifier.infoCardsOverviewPart(
    overviewBounds: RouteOverviewBounds?,
    infoCardsAside: Boolean,
): Modifier = routeOverviewPart(overviewBounds.takeIf { !infoCardsAside }, RouteOverviewPart.INFO_CARDS)
