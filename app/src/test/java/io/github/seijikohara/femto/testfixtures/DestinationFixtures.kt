package io.github.seijikohara.femto.testfixtures

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.seijikohara.femto.data.location.VehicleMotion
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.data.routing.RouteConditions
import io.github.seijikohara.femto.data.voice.VoiceState
import io.github.seijikohara.femto.ui.destination.DestinationAction
import io.github.seijikohara.femto.ui.destination.DestinationPanel
import io.github.seijikohara.femto.ui.destination.DestinationUiState
import io.github.seijikohara.femto.ui.destination.LastFix
import io.github.seijikohara.femto.ui.destination.RenameDraft
import io.github.seijikohara.femto.ui.destination.RouteStep

private val Initial = DestinationUiState.Initial

/**
 * Build the panel's state from [DestinationUiState.Initial], which carries every default but the motion verdict: a
 * test is parked unless it says otherwise.
 */
internal fun destinationState(
    motion: VehicleMotion = VehicleMotion.PARKED,
    query: String = Initial.query,
    voice: VoiceState = Initial.voice,
    places: List<SavedPlace> = Initial.places,
    handOffAvailable: Boolean = Initial.handOffAvailable,
    routeAvailable: Boolean = Initial.routeAvailable,
    geocoderAvailable: Boolean = Initial.geocoderAvailable,
    route: RouteStep = Initial.route,
    pickedPoint: PlaceTarget.Point? = Initial.pickedPoint,
    pickedLabel: String = Initial.pickedLabel,
    receivedUnreadable: Boolean = Initial.receivedUnreadable,
    conditions: RouteConditions = Initial.conditions,
    renaming: RenameDraft? = Initial.renaming,
): DestinationUiState =
    Initial.copy(
        query = query,
        voice = voice,
        places = places,
        motion = motion,
        handOffAvailable = handOffAvailable,
        routeAvailable = routeAvailable,
        geocoderAvailable = geocoderAvailable,
        route = route,
        pickedPoint = pickedPoint,
        pickedLabel = pickedLabel,
        receivedUnreadable = receivedUnreadable,
        conditions = conditions,
        renaming = renaming,
    )

/** Compose the destination panel with every callback a test does not watch left as a no-op; the caller sets the theme. */
@Composable
internal fun DestinationPanelUnderTest(
    uiState: DestinationUiState,
    modifier: Modifier = Modifier.fillMaxSize(),
    lastFix: LastFix? = null,
    currentAddress: String = "",
    visible: Boolean = true,
    onAction: (DestinationAction) -> Unit = {},
    onMicTap: () -> Unit = {},
    onNavigate: (PlaceTarget, String) -> Unit = { _, _ -> },
    onOpenMaps: () -> Unit = {},
    onClose: () -> Unit = {},
) = DestinationPanel(
    uiState = uiState,
    lastFix = lastFix,
    currentAddress = currentAddress,
    visible = visible,
    onAction = onAction,
    onMicTap = onMicTap,
    onNavigate = onNavigate,
    onOpenMaps = onOpenMaps,
    onClose = onClose,
    modifier = modifier,
)
