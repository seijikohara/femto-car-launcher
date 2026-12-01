package io.github.seijikohara.femto.ui.destination

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.data.common.hasRecordAudioPermission
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.ReceivedPlace
import io.github.seijikohara.femto.data.voice.VoiceState
import io.github.seijikohara.femto.ui.home.components.GlassConfig

/**
 * Binds [DestinationViewModel] to [DestinationPanel] and owns the
 * RECORD_AUDIO request, the same way the assistant sheet does: the mic asks
 * for the permission on its first tap, never at startup, and a denial leaves
 * the typed and saved paths in place. A hand-off (recognition already
 * cancelled by the panel) clears the query and closes the panel, as the apps
 * panel closes on a launch. The route also asks the ViewModel to look for an
 * app that takes the hand-off, on opening and on every return to the launcher,
 * and closes the panel the same way once a route is found. [visible] is the
 * panel's ([DestinationPanel]): the flag that shows and hides this route.
 *
 * [pickedPoint] is a point a long press on the map has just picked: the route
 * hands it to the ViewModel, which keeps it from then on, and reports it consumed
 * through [onConsumePickedPoint], so the same pick is not handed over twice.
 *
 * [receivedPlace] is a place another app sent, still waiting in the inbox: the
 * route hands it to the ViewModel and, in the same step, reports it taken through
 * [onConsumeReceivedPlace], which empties the inbox. The ViewModel outlives a
 * rotation, so a place handed over is never lost to one, and an emptied inbox
 * opens nothing again after a recreation.
 */
@Composable
internal fun DestinationRoute(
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
