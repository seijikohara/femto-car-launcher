package io.github.seijikohara.femto.ui.destination

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.common.WhileUiSubscribed
import io.github.seijikohara.femto.data.display.DisplayPreferences
import io.github.seijikohara.femto.data.geocoding.PlaceLocator
import io.github.seijikohara.femto.data.geocoding.PlatformPlaceLocator
import io.github.seijikohara.femto.data.location.LocationGraph
import io.github.seijikohara.femto.data.location.PlatformCurrentFixSource
import io.github.seijikohara.femto.data.location.VehicleMotion
import io.github.seijikohara.femto.data.location.hasLocationPermission
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.ReceivedPlace
import io.github.seijikohara.femto.data.places.SavedPlacesPreferences
import io.github.seijikohara.femto.data.places.SavedPlacesStore
import io.github.seijikohara.femto.data.places.capPlaceName
import io.github.seijikohara.femto.data.places.hasDestinationHandler
import io.github.seijikohara.femto.data.routing.ActiveRouteStore
import io.github.seijikohara.femto.data.routing.CandidateFinder
import io.github.seijikohara.femto.data.routing.NavigationPreferences
import io.github.seijikohara.femto.data.routing.Rerouter
import io.github.seijikohara.femto.data.routing.RouteConditions
import io.github.seijikohara.femto.data.routing.RouteConditionsStore
import io.github.seijikohara.femto.data.routing.RoutePlanner
import io.github.seijikohara.femto.data.routing.RoutePreferences
import io.github.seijikohara.femto.data.routing.RoutingTileStore
import io.github.seijikohara.femto.data.routing.routingAvailableFlow
import io.github.seijikohara.femto.data.voice.SpeechInput
import io.github.seijikohara.femto.data.voice.VoiceRecognizer
import io.github.seijikohara.femto.data.voice.VoiceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Drives the destination panel: the query (typed, or dictated through
 * [speech]), the saved places in [placesStore], and the motion gate from
 * [motionFlow] (see [DestinationUiState.typingAllowed]).
 *
 * The gate lives here rather than only in the UI, so a stale tap or a
 * keyboard that stays up as the vehicle pulls away cannot type, save or
 * delete: every edit that involves typing is dropped while moving, and a rename
 * field open when the vehicle starts to move closes without saving. A voice
 * result fills the query in any motion state but never hands off by itself;
 * the user still taps Open in maps app. The hand-off is not an action here: the
 * panel raises it to the dashboard, whose ViewModel owns the launch events.
 * Whether any app can take the hand-off does live here: each
 * [DestinationAction.CheckHandOff] asks [hasHandOffTarget] again.
 *
 * A route on the launcher's own map (issue #389 phase 3) runs here too, while
 * [routingAvailable] says so, in the [DestinationRouteRun] that [routeRunFactory] builds
 * on this ViewModel's scope; [DestinationAction.DismissRoute] stops it. The
 * panel shares [placeLocator] (whether text can be routed) and
 * [conditionsStore] (the chips) with the run.
 *
 * A point picked on the map ([DestinationAction.PickPoint]) stays here until
 * the panel lets go of it; it is saved only on the driver's word. A place
 * another app sent ([DestinationAction.Receive]) lands in the same two slots a
 * driver fills: a point as the picked point, with the name it came with, and a
 * search text in the query.
 */
internal class DestinationViewModel(
    private val placesStore: SavedPlacesStore,
    motionFlow: Flow<VehicleMotion>,
    private val speech: SpeechInput,
    private val hasHandOffTarget: () -> Boolean,
    routingAvailable: Flow<Boolean>,
    private val placeLocator: PlaceLocator,
    private val conditionsStore: RouteConditionsStore,
    // A factory rather than the run itself: the run launches in viewModelScope, which exists only once this ViewModel
    // does.
    routeRunFactory: (CoroutineScope) -> DestinationRouteRun,
) : ViewModel() {
    private val query = MutableStateFlow("")

    // True until the first check: see DestinationUiState.handOffAvailable.
    private val handOffAvailable = MutableStateFlow(true)

    private val routeRun = routeRunFactory(viewModelScope)

    private val pickedPoint = MutableStateFlow<PickedPoint?>(null)

    // Whether the last received place held nothing readable; see DestinationUiState.receivedUnreadable.
    private val receivedUnreadable = MutableStateFlow(false)

    // The name being typed for one saved place. Kept here, not in the row, so the typing gate judges it and a
    // rotation does not lose it.
    private val renaming = MutableStateFlow<RenameDraft?>(null)

    private val entryState: Flow<DestinationUiState> =
        combine(
            query,
            speech.state,
            placesStore.places,
            // Seeded so the panel never waits on a location stack that has not
            // spoken; UNKNOWN fails open (see DestinationUiState.typingAllowed).
            motionFlow.onStart { emit(VehicleMotion.UNKNOWN) }.distinctUntilChanged(),
            handOffAvailable,
        ) {
            query,
            voice,
            places,
            motion,
            handOff,
            ->
            DestinationUiState(
                query = query,
                voice = voice,
                places = places,
                motion = motion,
                handOffAvailable = handOff,
            )
        }

    val uiState: StateFlow<DestinationUiState> =
        combine(
            entryState,
            // Seeded off, so the entry never waits on the settings store.
            routingAvailable.onStart { emit(false) }.distinctUntilChanged(),
            routeRun.step,
            pickedPoint,
            // Seeded with none for the same reason; the chips show only once routing is on.
            conditionsStore.conditions.onStart { emit(RouteConditions()) }.distinctUntilChanged(),
        ) { entry, available, step, picked, conditions ->
            entry.copy(
                routeAvailable = available,
                geocoderAvailable = placeLocator.available,
                route = step,
                pickedPoint = picked?.point,
                pickedLabel = picked?.label.orEmpty(),
                conditions = conditions,
            )
        }.combine(receivedUnreadable) { state, unreadable -> state.copy(receivedUnreadable = unreadable) }
            .combine(renaming) { state, draft -> state to draft }
            // The motion verdict reaches the VM only through this chain (collecting it elsewhere would keep the
            // location stack running with no panel open), so the rename that moving closes is closed here: the
            // draft is dropped for good, not only hidden until the next stop. The panel's own disposal clears it
            // when the panel closes while the chain is idle.
            .onEach { (state, draft) -> if (draft != null && !state.typingAllowed) renaming.value = null }
            .map { (state, draft) -> state.copy(renaming = draft.takeIf { state.typingAllowed }) }
            .stateIn(viewModelScope, WhileUiSubscribed, DestinationUiState.Initial)

    init {
        // A final transcript becomes the query, and the recognizer goes back to
        // Idle so the same result is not applied twice and the mic is ready
        // for another try. Partial transcripts only show in the voice line.
        viewModelScope.launch {
            speech.state.collect { state ->
                if (state is VoiceState.Result) {
                    query.value = state.text
                    receivedUnreadable.value = false
                    speech.reset()
                }
            }
        }
    }

    fun onAction(action: DestinationAction) {
        val state = uiState.value
        val typingAllowed = state.typingAllowed
        when (action) {
            is DestinationAction.QueryChanged -> {
                if (typingAllowed) {
                    query.value = action.text
                    receivedUnreadable.value = false
                }
            }

            DestinationAction.StartListening -> {
                // Some engines silently ignore the next start after an error
                // unless the recognizer is cancelled first (VoiceRecognizer.reset).
                if (speech.state.value is VoiceState.Failed) speech.reset()
                // The driver is entering a place now; the line about the last share no longer applies.
                receivedUnreadable.value = false
                speech.start()
            }

            DestinationAction.StopListening -> {
                speech.stop()
            }

            DestinationAction.CancelListening -> {
                // reset() cancels the engine; stop() would still deliver a
                // final result that could refill the query after a hand-off.
                speech.reset()
            }

            DestinationAction.SaveQuery -> {
                query.value
                    .trim()
                    .takeIf { typingAllowed && it.isNotEmpty() }
                    ?.let { text -> save(label = text, target = PlaceTarget.Query(text)) }
            }

            is DestinationAction.SaveCurrentLocation -> {
                if (typingAllowed) {
                    val label = action.address.trim().ifEmpty { action.point.coordinateLabel() }
                    save(label = label, target = action.point)
                }
            }

            is DestinationAction.DeletePlace -> {
                if (typingAllowed) {
                    if (renaming.value?.id == action.id) renaming.value = null
                    viewModelScope.launch { placesStore.delete(action.id) }
                }
            }

            is DestinationAction.StartRename -> {
                if (typingAllowed) {
                    state.places
                        .firstOrNull { it.id == action.id }
                        // Empty for an unnamed place, never its label: a label past the cap would be saved cut, as
                        // a name, by a Save with no edit. The panel's placeholder shows the label instead.
                        ?.let { place -> renaming.value = RenameDraft(place.id, place.name.orEmpty()) }
                }
            }

            is DestinationAction.RenameChanged -> {
                if (typingAllowed) renaming.update { draft -> draft?.copy(text = capPlaceName(action.text)) }
            }

            DestinationAction.SaveRename -> {
                // The store decides what is kept (trim, blank, equal to the label); a place deleted meanwhile stays
                // gone. viewModelScope outlives a panel collapsed right after the tap, so the write always lands.
                renaming.value
                    ?.takeIf { typingAllowed }
                    ?.let { draft -> viewModelScope.launch { placesStore.rename(draft.id, draft.text) } }
                renaming.value = null
            }

            DestinationAction.CancelRename -> {
                renaming.value = null
            }

            DestinationAction.ClearQuery -> {
                query.value = ""
            }

            DestinationAction.CheckHandOff -> {
                handOffAvailable.value = hasHandOffTarget()
            }

            is DestinationAction.RouteTo -> {
                if (state.canRoute(action.target)) routeRun.start(action.target, action.origin)
            }

            is DestinationAction.PickPoint -> {
                pickedPoint.value = PickedPoint(action.point)
                receivedUnreadable.value = false
            }

            DestinationAction.ClearPickedPoint -> {
                pickedPoint.value = null
            }

            DestinationAction.SavePickedPoint -> {
                pickedPoint.value
                    ?.takeIf { typingAllowed }
                    ?.let { picked ->
                        save(label = picked.label.ifEmpty { picked.point.coordinateLabel() }, target = picked.point)
                    }
            }

            is DestinationAction.Receive -> {
                receive(action.place)
            }

            DestinationAction.ClearReceivedUnreadable -> {
                receivedUnreadable.value = false
            }

            DestinationAction.UseStoredData -> {
                routeRun.useStoredData()
            }

            DestinationAction.ConfirmDownload -> {
                routeRun.confirmDownload()
            }

            DestinationAction.DownloadAgain -> {
                routeRun.downloadAgain()
            }

            DestinationAction.DismissRoute -> {
                routeRun.stop()
            }

            is DestinationAction.SetAvoidMotorways -> {
                updateConditions { it.copy(avoidMotorways = action.on) }
            }

            is DestinationAction.SetAvoidTolls -> {
                updateConditions { it.copy(avoidTolls = action.on) }
            }
        }
    }

    // Not gated on motion: the driver chose the place in the other app, and the query field it fills still takes no
    // typing while moving. Two things stop first. A route under way, whose status would hide the place behind a step
    // that names no destination (a download prompt), so a tap meant for the new place would route to the old one. And
    // recognition, so a late transcript cannot overwrite the place.
    private fun receive(place: ReceivedPlace) {
        routeRun.stop()
        speech.reset()
        when (place) {
            is ReceivedPlace.Found -> {
                receivedUnreadable.value = false
                when (val target = place.target) {
                    // Cut to the name cap: the label names the pin and, saved, the place's row.
                    is PlaceTarget.Point -> {
                        pickedPoint.value = PickedPoint(target, capPlaceName(place.label))
                    }

                    is PlaceTarget.Query -> {
                        pickedPoint.value = null
                        query.value = target.text
                    }
                }
            }

            // The text of an earlier search goes too: left under the line, with its actions live, it would read
            // as the place that just arrived.
            ReceivedPlace.Unreadable -> {
                pickedPoint.value = null
                query.value = ""
                receivedUnreadable.value = true
            }
        }
    }

    // viewModelScope outlives a panel collapsed right after the tap, so the
    // write always lands.
    private fun save(
        label: String,
        target: PlaceTarget,
    ) {
        viewModelScope.launch { placesStore.add(label, target) }
    }

    // Each chip changes its own condition on the stored value, not on what the
    // panel showed: a second tap before the first is written must not undo it.
    private fun updateConditions(transform: (RouteConditions) -> RouteConditions) {
        viewModelScope.launch { conditionsStore.update(transform) }
    }

    override fun onCleared() {
        speech.destroy()
    }
}

// The point the panel offers in place of the text entry, and the name it came with ("" for a long press).
private data class PickedPoint(
    val point: PlaceTarget.Point,
    val label: String = "",
)

/**
 * Wires the production store, the shared vehicle-motion verdict (the same
 * [LocationGraph] pipeline the dashboard and the updater read), the
 * platform recognizer, the package manager's view of `geo:` handlers, and
 * the routing stack: the build's `routing_enabled` flag with the map backend,
 * the platform geocoder, the shared planner and tile store, the one active
 * route the dashboard reads, the boot clock and location grant a route's start
 * is judged by, the platform's answer to where the device is now, the shared
 * rerouter a route run stops, the route conditions kept on the device, and
 * the "Suggest other routes" setting.
 */
internal val DestinationViewModelFactory =
    viewModelFactory {
        initializer {
            val application =
                checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
            // The panel and its route run share one geocoder and one conditions store.
            val placeLocator = PlatformPlaceLocator(application)
            val conditionsStore = RoutePreferences(application)
            DestinationViewModel(
                placesStore = SavedPlacesPreferences(application),
                motionFlow = LocationGraph.get(application).vehicleMotion(),
                speech = VoiceRecognizer(application),
                hasHandOffTarget = application::hasDestinationHandler,
                routingAvailable =
                    routingAvailableFlow(
                        enabled = application.resources.getBoolean(R.bool.routing_enabled),
                        settings = DisplayPreferences(application).settings,
                    ),
                placeLocator = placeLocator,
                conditionsStore = conditionsStore,
                routeRunFactory = { scope ->
                    DestinationRouteRun(
                        scope = scope,
                        placeLocator = placeLocator,
                        planner = RoutePlanner.get(application),
                        tiles = RoutingTileStore.get(application),
                        activeRoute = ActiveRouteStore.shared,
                        conditionsStore = conditionsStore,
                        nowElapsedRealtimeNanos = SystemClock::elapsedRealtimeNanos,
                        hasLocationPermission = application::hasLocationPermission,
                        currentFix = PlatformCurrentFixSource(application),
                        cancelReroute = Rerouter.get(application)::cancel,
                        startCandidates = CandidateFinder.get(application)::start,
                        cancelCandidates = CandidateFinder.get(application)::cancel,
                        suggestOtherRoutes = { NavigationPreferences(application).settings.first().suggestOtherRoutes },
                    )
                },
            )
        }
    }
