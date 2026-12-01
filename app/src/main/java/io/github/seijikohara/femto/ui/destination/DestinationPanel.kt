package io.github.seijikohara.femto.ui.destination

import android.Manifest
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.common.hasRecordAudioPermission
import io.github.seijikohara.femto.data.location.VehicleMotion
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.ReceivedPlace
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.data.voice.VoiceState
import io.github.seijikohara.femto.ui.destination.components.DestinationEntry
import io.github.seijikohara.femto.ui.destination.components.PickedPointEntry
import io.github.seijikohara.femto.ui.destination.components.RouteConditionChips
import io.github.seijikohara.femto.ui.destination.components.RouteStatus
import io.github.seijikohara.femto.ui.destination.components.SavedPlaces
import io.github.seijikohara.femto.ui.home.components.GlassConfig
import io.github.seijikohara.femto.ui.home.components.MaximizePanel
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
 * reflows. Pure UI: [DestinationPanelHost] owns the ViewModel.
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
    onOpenExternal = onOpenMaps,
    openExternalLabel = stringResource(R.string.destination_open_maps),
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

/**
 * Binds [DestinationViewModel] to [DestinationPanel] and owns the
 * RECORD_AUDIO request, the same way the assistant sheet does: the mic asks
 * for the permission on its first tap, never at startup, and a denial leaves
 * the typed and saved paths in place. A hand-off (recognition already
 * cancelled by the panel) clears the query and closes the panel, as the apps
 * panel closes on a launch. The host also asks the ViewModel to look for an
 * app that takes the hand-off, on opening and on every return to the launcher,
 * and closes the panel the same way once a route is found. [visible] is the
 * panel's ([DestinationPanel]): the flag that shows and hides this host.
 *
 * [pickedPoint] is a point a long press on the map has just picked: the host
 * hands it to the ViewModel, which keeps it from then on, and reports it consumed
 * through [onConsumePickedPoint], so the same pick is not handed over twice.
 *
 * [receivedPlace] is a place another app sent, still waiting in the inbox: the
 * host hands it to the ViewModel and, in the same step, reports it taken through
 * [onConsumeReceivedPlace], which empties the inbox. The ViewModel outlives a
 * rotation, so a place handed over is never lost to one, and an emptied inbox
 * opens nothing again after a recreation.
 */
@Composable
internal fun DestinationPanelHost(
    lastFix: LastFix?,
    currentAddress: String,
    visible: Boolean,
    onNavigate: (target: PlaceTarget, label: String) -> Unit,
    onOpenMaps: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    pickedPoint: PlaceTarget.Point? = null,
    onConsumePickedPoint: () -> Unit = {},
    receivedPlace: ReceivedPlace? = null,
    onConsumeReceivedPlace: (ReceivedPlace) -> Unit = {},
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
) {
    val context = LocalContext.current
    val viewModel: DestinationViewModel = viewModel(factory = DestinationViewModelFactory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) viewModel.onAction(DestinationAction.StartListening)
        }
    // An observer added while the activity is resumed receives ON_RESUME at
    // once, so this runs as the panel opens, and again whenever the user comes
    // back from another app, which is where a maps app gets installed.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onAction(DestinationAction.CheckHandOff) }
    // A found route is the dashboard's now: the panel steps back and closes,
    // clearing the query as a hand-off does.
    val currentOnClose by rememberUpdatedState(onClose)
    LaunchedEffect(uiState.route) {
        if (uiState.route == RouteStep.Done) {
            viewModel.onAction(DestinationAction.DismissRoute)
            viewModel.onAction(DestinationAction.ClearQuery)
            currentOnClose()
        }
    }
    val currentOnConsumePickedPoint by rememberUpdatedState(onConsumePickedPoint)
    LaunchedEffect(pickedPoint) {
        pickedPoint?.let { point ->
            viewModel.onAction(DestinationAction.PickPoint(point))
            currentOnConsumePickedPoint()
        }
    }
    val currentOnConsumeReceivedPlace by rememberUpdatedState(onConsumeReceivedPlace)
    LaunchedEffect(receivedPlace) {
        receivedPlace?.let { place ->
            viewModel.onAction(DestinationAction.Receive(place))
            currentOnConsumeReceivedPlace(place)
        }
    }
    DestinationPanel(
        uiState = uiState,
        lastFix = lastFix,
        currentAddress = currentAddress,
        visible = visible,
        onAction = viewModel::onAction,
        onMicTap = {
            when {
                uiState.voice is VoiceState.Listening -> viewModel.onAction(DestinationAction.StopListening)
                context.hasRecordAudioPermission() -> viewModel.onAction(DestinationAction.StartListening)
                else -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        onNavigate = { target, label ->
            onNavigate(target, label)
            viewModel.onAction(DestinationAction.ClearQuery)
            onClose()
        },
        onOpenMaps = onOpenMaps,
        onClose = onClose,
        modifier = modifier,
        hazeState = hazeState,
        glassConfig = glassConfig,
    )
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
