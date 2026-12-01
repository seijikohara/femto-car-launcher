package io.github.seijikohara.femto.ui.destination

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Lucide
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.location.VehicleMotion
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.data.voice.VoiceState
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.MaximizePanel
import io.github.seijikohara.femto.ui.common.PanelIconButton
import io.github.seijikohara.femto.ui.destination.components.DestinationEntry
import io.github.seijikohara.femto.ui.destination.components.PickedPointEntry
import io.github.seijikohara.femto.ui.destination.components.RouteConditionChips
import io.github.seijikohara.femto.ui.destination.components.RouteStatus
import io.github.seijikohara.femto.ui.destination.components.SavedPlaces
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.theme.PreviewTextStress

internal const val DESTINATION_QUERY_TEST_TAG = "destination-query"
internal const val DESTINATION_RENAME_TEST_TAG = "destination-rename"

/**
 * The destination panel (issue #389 phase 1), opened by the dock's Navigation
 * button: one glass maximize panel in the calendar / weather family. The
 * header link opens the maps app exactly as the Navigation button used to
 * ([onOpenMaps]); the body sets a destination and hands it to whichever app
 * handles `geo:` ([onNavigate]).
 *
 * Text entry, saving, renaming and deleting are off while moving ([DestinationUiState.typingAllowed]):
 * while moving the field disables, the save, rename and delete controls go, an open rename field closes
 * without saving, and a line says typing waits for a stop. The mic and the saved places work in every motion state,
 * so a driver can still set a destination without typing.
 *
 * With no app to take a destination ([DestinationUiState.handOffAvailable]),
 * Open in maps app, the keyboard's Go key and the saved places hand off
 * nothing, and the same line says why; typing and saving still work for later.
 * Open in maps app carries the external-link icon of the header's link, since
 * it too leaves the launcher.
 *
 * Where routing is available ([DestinationUiState.routeAvailable]), a Show
 * route action sits under Open in maps app and on each saved place that can
 * be routed to ([DestinationUiState.canRoute]); it works in every motion
 * state, like a tap on a saved place. Two chips under it pick the roads the
 * next route avoids ([RouteConditionChips]). A route starts from [lastFix],
 * which the ViewModel checks for age; Save current location keeps its point
 * as it is. While a route is
 * under way or has failed, [RouteStatus] takes the panel's body over. Closing
 * the panel stops the route under way; a configuration change, after which
 * the panel comes straight back, does not. [visible] says whether the host
 * still wants the panel shown: it turns false as the panel starts to close,
 * while the exit animation still draws it.
 *
 * A landscape panel puts the entry beside the saved places; a portrait panel
 * stacks them, the entry above, matching how [io.github.seijikohara.femto.ui.home.components.CalendarPanel]
 * reflows. Pure UI: [DestinationRoute] owns the ViewModel.
 */
@Composable
internal fun DestinationPanel(
    uiState: DestinationUiState,
    lastFix: LastFix?,
    currentAddress: String,
    visible: Boolean,
    onAction: (DestinationAction) -> Unit,
    onMicTap: () -> Unit,
    onNavigate: (target: PlaceTarget, label: String) -> Unit,
    onOpenMaps: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
) = MaximizePanel(
    title = stringResource(R.string.destination_title),
    onClose = onClose,
    actions = {
        PanelIconButton(
            icon = Lucide.ExternalLink,
            description = stringResource(R.string.destination_open_maps),
            onClick = onOpenMaps,
        )
    },
    modifier = modifier,
    hazeState = hazeState,
    glassConfig = glassConfig,
) {
    // Closing the panel (or the panel leaving composition any other way)
    // cancels a mic still listening: nothing on screen would show the
    // microphone open, and a late result must not refill the next open.
    // A route under way stops only when the panel closes: nothing would show it
    // running, and its result would land after the driver gave up on it. A
    // configuration change (a rotation) disposes the panel too, but the panel
    // comes straight back on the same ViewModel, which keeps the download or
    // the search running and shows it again; stopping it there would drop the
    // driver back at the entry with no word of why.
    //
    // The effect lives only while the host wants the panel shown, so it ends
    // as the panel starts to close, not when the exit animation lets go of it:
    // a rotation during that animation disposes the panel as a configuration
    // change would, though the panel, already closed, does not come back, and
    // the route would run on unseen and close the next open on its result.
    val activity = LocalActivity.current
    val currentOnAction by rememberUpdatedState(onAction)
    val currentRoute by rememberUpdatedState(uiState.route)
    val currentPickedPoint by rememberUpdatedState(uiState.pickedPoint)
    val currentRenaming by rememberUpdatedState(uiState.renaming)
    val currentReceivedUnreadable by rememberUpdatedState(uiState.receivedUnreadable)
    //
    // A point picked on the map goes with the panel too, so the next open from
    // the dock starts on the search, and so does a name half typed: the next open
    // shows no field the driver forgot. The line that a received place could not
    // be read goes as well: it speaks of that share alone.
    if (visible) {
        DisposableEffect(Unit) {
            onDispose {
                currentOnAction(DestinationAction.CancelListening)
                val closing = activity?.isChangingConfigurations != true
                if (closing && currentRoute != RouteStep.Idle) currentOnAction(DestinationAction.DismissRoute)
                if (closing && currentPickedPoint != null) currentOnAction(DestinationAction.ClearPickedPoint)
                if (closing && currentRenaming != null) currentOnAction(DestinationAction.CancelRename)
                if (closing && currentReceivedUnreadable) currentOnAction(DestinationAction.ClearReceivedUnreadable)
            }
        }
    }
    // Every hand-off cancels recognition first: the launch can pause the
    // activity before the panel's exit animation disposes it.
    val handOff: (PlaceTarget, String) -> Unit = { target, label ->
        onAction(DestinationAction.CancelListening)
        onNavigate(target, label)
    }
    val route: (PlaceTarget) -> Unit = { target ->
        onAction(DestinationAction.CancelListening)
        onAction(DestinationAction.RouteTo(target, lastFix))
    }
    // Read off the BoxWithConstraints receiver here: inside the layouts below
    // the outer receiver is out of reach (see CalendarPanel).
    val portrait = maxHeight > maxWidth
    val entry: @Composable (Modifier) -> Unit = { entryModifier ->
        uiState.pickedPoint?.let { point ->
            PickedPointEntry(
                point = point,
                uiState = uiState,
                onAction = onAction,
                onNavigate = handOff,
                onRoute = route,
                modifier = entryModifier,
            )
        } ?: DestinationEntry(
            uiState = uiState,
            lastFix = lastFix,
            currentAddress = currentAddress,
            onAction = onAction,
            onMicTap = onMicTap,
            onNavigate = handOff,
            onRoute = route,
            modifier = entryModifier,
        )
    }
    val places: @Composable (Modifier) -> Unit = { placesModifier ->
        SavedPlaces(
            places = uiState.places,
            renaming = uiState.renaming,
            typingAllowed = uiState.typingAllowed,
            handOffAvailable = uiState.handOffAvailable,
            canRoute = uiState::canRoute,
            onNavigate = handOff,
            onRoute = route,
            onAction = onAction,
            modifier = placesModifier,
        )
    }
    // On Done the host closes the panel, and the entry comes back for the exit
    // fade rather than a status with nothing left to say.
    if (uiState.route != RouteStep.Idle && uiState.route != RouteStep.Done) {
        RouteStatus(step = uiState.route, minHeight = maxHeight, onAction = onAction, modifier = Modifier.fillMaxSize())
    } else if (portrait) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(FemtoDimens.ScreenPadding),
        ) {
            entry(Modifier.fillMaxWidth())
            places(Modifier.fillMaxWidth().weight(1f))
        }
    } else {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(FemtoDimens.ScreenPadding),
        ) {
            // The entry scrolls on its own: a short landscape panel (800x480)
            // cannot fit the field, the hint and both button rows at once.
            entry(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()))
            places(Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@PreviewLightDark
@PreviewTextStress
@Composable
private fun DestinationPanelStoppedPreview() {
    FemtoTheme {
        DestinationPanel(
            uiState = PreviewState.copy(motion = VehicleMotion.PARKED, query = "Central Station"),
            lastFix = PreviewFix,
            currentAddress = "1-9-1 Marunouchi",
            visible = true,
            onAction = {},
            onMicTap = {},
            onNavigate = { _, _ -> },
            onOpenMaps = {},
            onClose = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@PreviewLightDark
@Composable
private fun DestinationPanelNoHandlerPreview() {
    FemtoTheme {
        DestinationPanel(
            uiState = PreviewState.copy(
                motion = VehicleMotion.PARKED,
                query = "Central Station",
                handOffAvailable = false,
            ),
            lastFix = PreviewFix,
            currentAddress = "1-9-1 Marunouchi",
            visible = true,
            onAction = {},
            onMicTap = {},
            onNavigate = { _, _ -> },
            onOpenMaps = {},
            onClose = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@PreviewLightDark
@Composable
private fun DestinationPanelMovingPreview() {
    FemtoTheme {
        DestinationPanel(
            uiState = PreviewState,
            lastFix = PreviewFix,
            currentAddress = "1-9-1 Marunouchi",
            visible = true,
            onAction = {},
            onMicTap = {},
            onNavigate = { _, _ -> },
            onOpenMaps = {},
            onClose = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@PreviewLightDark
@Composable
private fun DestinationPanelRoutePreview() {
    FemtoTheme {
        DestinationPanel(
            uiState =
                PreviewState.copy(
                    motion = VehicleMotion.PARKED,
                    query = "Central Station",
                    routeAvailable = true,
                    geocoderAvailable = true,
                ),
            lastFix = PreviewFix,
            currentAddress = "1-9-1 Marunouchi",
            visible = true,
            onAction = {},
            onMicTap = {},
            onNavigate = { _, _ -> },
            onOpenMaps = {},
            onClose = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@PreviewLightDark
@PreviewTextStress
@Composable
private fun DestinationPanelNamedPlacesPreview() {
    FemtoTheme {
        DestinationPanel(
            uiState =
                PreviewState.copy(
                    motion = VehicleMotion.PARKED,
                    routeAvailable = true,
                    places =
                        listOf(
                            SavedPlace(
                                1L,
                                "1st & Pike, Seattle",
                                PlaceTarget.Query("1st & Pike, Seattle"),
                                name = "Work",
                            ),
                            SavedPlace(2L, "Home", PlaceTarget.Point(35.681236, 139.767125)),
                        ),
                ),
            lastFix = PreviewFix,
            currentAddress = "1-9-1 Marunouchi",
            visible = true,
            onAction = {},
            onMicTap = {},
            onNavigate = { _, _ -> },
            onOpenMaps = {},
            onClose = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@PreviewLightDark
@PreviewTextStress
@Composable
private fun DestinationPanelRenamePreview() {
    FemtoTheme {
        DestinationPanel(
            uiState =
                PreviewState.copy(
                    motion = VehicleMotion.PARKED,
                    routeAvailable = true,
                    renaming = RenameDraft(id = 1L, text = "Office"),
                ),
            lastFix = PreviewFix,
            currentAddress = "1-9-1 Marunouchi",
            visible = true,
            onAction = {},
            onMicTap = {},
            onNavigate = { _, _ -> },
            onOpenMaps = {},
            onClose = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@PreviewLightDark
@PreviewTextStress
@Composable
private fun DestinationPanelPickedPointPreview() {
    FemtoTheme {
        DestinationPanel(
            uiState =
                PreviewState.copy(
                    motion = VehicleMotion.PARKED,
                    routeAvailable = true,
                    pickedPoint = PlaceTarget.Point(35.658581, 139.745433),
                ),
            lastFix = PreviewFix,
            currentAddress = "1-9-1 Marunouchi",
            visible = true,
            onAction = {},
            onMicTap = {},
            onNavigate = { _, _ -> },
            onOpenMaps = {},
            onClose = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@PreviewLightDark
@PreviewTextStress
@Composable
private fun DestinationPanelRouteDownloadPreview() {
    FemtoTheme {
        DestinationPanel(
            uiState = PreviewState.copy(routeAvailable = true, route = RouteStep.ConfirmDownload(bytes = 48_200_000L)),
            lastFix = PreviewFix,
            currentAddress = "1-9-1 Marunouchi",
            visible = true,
            onAction = {},
            onMicTap = {},
            onNavigate = { _, _ -> },
            onOpenMaps = {},
            onClose = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private val PreviewState =
    DestinationUiState(
        query = "",
        voice = VoiceState.Idle,
        places =
            listOf(
                SavedPlace(1L, "Office", PlaceTarget.Query("1st & Pike, Seattle")),
                SavedPlace(2L, "Home", PlaceTarget.Point(35.681236, 139.767125)),
            ),
        motion = VehicleMotion.MOVING,
    )

private val PreviewFix = LastFix(PlaceTarget.Point(35.681236, 139.767125), elapsedRealtimeNanos = 0L)
