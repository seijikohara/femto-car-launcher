@file:OptIn(ExperimentalCoroutinesApi::class) // flatMapLatest in activeRoute.

package io.github.seijikohara.femto.ui.home

import android.location.Location
import io.github.seijikohara.femto.data.common.catchAsDefault
import io.github.seijikohara.femto.data.location.TripState
import io.github.seijikohara.femto.data.location.VehicleMotion
import io.github.seijikohara.femto.data.location.isGpsFix
import io.github.seijikohara.femto.data.routing.ActiveRoute
import io.github.seijikohara.femto.data.routing.FollowEvent
import io.github.seijikohara.femto.data.routing.NavigationSettings
import io.github.seijikohara.femto.data.routing.RerouteStatus
import io.github.seijikohara.femto.data.routing.Route
import io.github.seijikohara.femto.data.routing.RouteFix
import io.github.seijikohara.femto.data.routing.RoutePoint
import io.github.seijikohara.femto.data.routing.UpcomingTurn
import io.github.seijikohara.femto.data.routing.followFlow
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest

/**
 * The dashboard's route follow: the active route followed along each fix, the route choice card's auto-close, and
 * what shapes the route on the dashboard, as one [frames] flow. Built once per [HomeViewModel], so a follow keeps its
 * number across collection restarts; every flow stays cold and runs only while the dashboard collects
 * [HomeViewModel.uiState]. The parameters come from the view model's [RoutePort] and [TurnVoicePort.speedUnit],
 * beside its own location, trip state, motion and route dispatcher.
 */
internal class DashboardRouteFollow(
    locationFlow: Flow<Location?>,
    tripStateFlow: Flow<TripState>,
    activeRouteFlow: Flow<ActiveRoute?>,
    routingAvailable: Flow<Boolean>,
    onLeftRoute: (session: Long, fix: RouteFix) -> Unit,
    onBackOnRoute: (session: Long) -> Unit,
    closeRouteChoice: (session: Long) -> Unit,
    routeDispatcher: CoroutineDispatcher,
    navigationSettingsFlow: Flow<NavigationSettings>,
    voiceUnavailableFlow: Flow<Boolean>,
    speedUnitFlow: Flow<SpeedUnit>,
    vehicleMotion: Flow<VehicleMotion>,
) {
    // The follows started so far; read and written only where flatMapLatest starts one, one after another.
    private var followCount = 0
    private var followKey: Pair<Long, Route>? = null

    // The active route while routing is offered here, else none: a switch to
    // the Google backend hides it, and a switch back shows it again. Its
    // progress follows each fix along the line (Route.followFlow), a pass
    // over the route's points, so it runs here on the route and the fixes
    // alone, off the main thread, rather than in the dashboard's combine
    // (HomeViewModel.uiState), which every card's update re-runs. With no
    // route it reads no fix and does no work. Seeded with none, like the
    // update badge, so the dashboard never waits on the settings store.
    //
    // Each fix as the route follow reads it. Cheap GPS receivers leave the
    // speed unset while moving, so a GPS fix without one takes the trip's
    // position-derived speed, read as the fix arrives; a trip update alone
    // is no new fix. A network fix stays without a speed, so the off-route
    // watch leaves it out.
    private val routeFixes: Flow<RouteFix?> =
        combine(
            locationFlow.catchAsDefault(HOME_VIEW_MODEL_TAG, "route location", null),
            tripStateFlow.catchAsDefault(HOME_VIEW_MODEL_TAG, "route trip speed", HomeUiState.Initial.tripState),
        ) { location, trip -> location to trip.currentSpeedMs }
            .distinctUntilChanged { old, new -> old.first === new.first }
            .map { (location, tripSpeedMs) -> location?.toRouteFix(tripSpeedMs) }

    // The follow also watches for the vehicle leaving the route and reports it
    // with the route's session. It restarts on a new session or a new route (a
    // reroute's), never on a reroute status alone: a restart would put the
    // progress back to the start of the line and the off-route watch back to
    // unarmed. The status and the choice card join in beside it: selecting a
    // candidate changes the route, which restarts the follow on the new line.
    // The turns ahead and the off-route verdict ride along for the turn card,
    // which the settings shape below.
    private val activeRoute: Flow<FollowedRoute?> =
        combine(activeRouteFlow, routingAvailable) { active, available -> active?.takeIf { available } }
            .distinctUntilChangedBy { it?.session to it?.route }
            .flatMapLatest { active ->
                active?.let { shown ->
                    // Numbers the follows, so the prompt planner tells a turn of this one from the same point of
                    // another (a reroute's line, a new route): a point index alone repeats between them. The same
                    // route keeps its number when the collection restarts (the dashboard left for longer than the
                    // grace and reopened): the turns it already announced stay announced.
                    val followId =
                        (shown.session to shown.route).let { key ->
                            if (key == followKey) {
                                followCount
                            } else {
                                followKey = key
                                ++followCount
                            }
                        }
                    combine(
                        shown.route
                            .followFlow(routeFixes)
                            .onEach { follow ->
                                when (val event = follow.event) {
                                    is FollowEvent.LeftRoute -> onLeftRoute(shown.session, event.fix)
                                    FollowEvent.BackOnRoute -> onBackOnRoute(shown.session)
                                    null -> Unit
                                }
                            },
                        activeRouteFlow.map { it.sessionView(shown.session) }.distinctUntilChanged(),
                    ) { follow, view ->
                        FollowedRoute(
                            state =
                                ActiveRouteState(
                                    line = shown.route.points,
                                    progress = follow.progress,
                                    reroute = view.reroute,
                                    choice = view.choice,
                                    alternativeLines = view.alternativeLines,
                                    vehicleOnLine = follow.onLine,
                                ),
                            upcomingTurns = follow.upcomingTurns,
                            offRoute = follow.offRoute,
                            fixPlaced = follow.fixPlaced,
                            followId = followId,
                            speedMetersPerSecond = follow.speedMetersPerSecond,
                        )
                    }
                } ?: flowOf(null)
            }.flowOn(routeDispatcher)
            .onStart { emit(null) }
            .distinctUntilChanged()
            .catchAsDefault(HOME_VIEW_MODEL_TAG, "route", null)

    // The choice card closes by itself once the vehicle has read MOVING for
    // ROUTE_CHOICE_DRIVING_CLOSE_MS without a break: by then the route being
    // followed is the one chosen, and the card would only sit on the map. Any
    // other verdict starts the count over; selecting a candidate does not, as
    // the count is keyed on the session alone. The motion is read only while a
    // card is open, and the count runs while the dashboard collects uiState.
    // Its one emission lets the combine below start without waiting on it.
    private val routeChoiceAutoClose: Flow<Unit> =
        activeRouteFlow
            .map { active -> active?.takeIf { it.choosing }?.session }
            .distinctUntilChanged()
            .flatMapLatest { session ->
                session?.let { open ->
                    vehicleMotion
                        .map { it == VehicleMotion.MOVING }
                        .distinctUntilChanged()
                        .transformLatest { driving ->
                            if (driving) {
                                delay(ROUTE_CHOICE_DRIVING_CLOSE_MS)
                                closeRouteChoice(open)
                            }
                            emit(Unit)
                        }
                } ?: flowOf(Unit)
            }.onStart { emit(Unit) }
            .distinctUntilChanged()
            .catchAsDefault(HOME_VIEW_MODEL_TAG, "route choice auto-close", Unit)

    // Seeded off like the route, so the dashboard never waits on the settings store.
    private val routingOffered: Flow<Boolean> =
        routingAvailable
            .onStart { emit(false) }
            .distinctUntilChanged()
            .catchAsDefault(HOME_VIEW_MODEL_TAG, "routing available", false)

    // Seeded with null, "not read yet", for the same reason; the dashboard
    // takes the stored settings as soon as they are read (withSettings).
    // Applied to the route below, after the follow and outside its restart
    // keys: switching a setting never restarts the follow, which would put
    // the progress back to the start of the line. A store that fails reads as
    // the defaults.
    private val navigationSettings: Flow<NavigationInput?> =
        combine(
            navigationSettingsFlow,
            voiceUnavailableFlow.onStart { emit(false) }.distinctUntilChanged(),
            ::NavigationInput,
        ).map<NavigationInput, NavigationInput?> { it }
            .onStart { emit(null) }
            .distinctUntilChanged()
            .catchAsDefault(
                HOME_VIEW_MODEL_TAG,
                "navigation settings",
                NavigationInput(NavigationSettings.Default, false),
            )

    // Seeded with null, "not read yet", like the settings: a prompt never speaks in a unit that was a guess.
    private val speedUnit: Flow<SpeedUnit?> =
        speedUnitFlow
            .map<SpeedUnit, SpeedUnit?> { it }
            .onStart { emit(null) }
            .distinctUntilChanged()
            .catchAsDefault(HOME_VIEW_MODEL_TAG, "speed unit", SpeedUnit.KILOMETERS_PER_HOUR)

    // The route follow with what shapes it, one frame per emission of the five flows above; the dashboard applies the
    // settings to the route (withSettings) and steps the voice from each frame.
    val frames: Flow<RouteFrame> =
        combine(
            activeRoute,
            routingOffered,
            routeChoiceAutoClose,
            navigationSettings,
            speedUnit,
        ) { route, offered, _, input, unit -> RouteFrame(route, offered, input, unit) }
}

// One emission of the route follow: the route before the settings shape it, whether routing is offered here, the
// stored Navigation settings (null until read), and the speed unit the prompts are spoken in (null until read).
internal data class RouteFrame(
    val route: FollowedRoute?,
    val offered: Boolean,
    val input: NavigationInput?,
    val unit: SpeedUnit?,
)

// Each reading only when the fix carries it: a missing speed must read as unknown, not as standing still. A GPS fix
// without one takes [tripSpeedMs], the trip's speed from the positions; a network fix's position is too coarse for it.
private fun Location.toRouteFix(tripSpeedMs: Double): RouteFix =
    RouteFix(
        point = RoutePoint(latitude = latitude, longitude = longitude),
        accuracyMeters = accuracy.takeIf { hasAccuracy() },
        speedMetersPerSecond = speed.takeIf { hasSpeed() } ?: tripSpeedMs.toFloat().takeIf { isGpsFix() },
        bearingDegrees = bearing.takeIf { hasBearing() },
        elapsedMs = elapsedRealtimeNanos / NANOS_PER_MILLI,
    )

private const val NANOS_PER_MILLI = 1_000_000L

// What the dashboard shows of route session [session] beside its line: where a
// reroute of it stands and, while the driver may still choose, the choice card
// and the routes not selected. Another session, or none, shows nothing.
private data class SessionView(
    val reroute: RerouteStatus = RerouteStatus.NONE,
    val choice: RouteChoiceState? = null,
    val alternativeLines: List<List<RoutePoint>> = emptyList(),
)

// The route as the follow and the session view give it, before the settings
// shape it: the dashboard's state, and the turns ahead and the off-route
// verdict the turn card is worked out from.
internal data class FollowedRoute(
    val state: ActiveRouteState,
    val upcomingTurns: List<UpcomingTurn>?,
    val offRoute: Boolean,
    val fixPlaced: Boolean,
    // Which follow of the view model's this route is, and how fast the fix it was worked out from moved: what the
    // spoken prompts read.
    val followId: Int,
    val speedMetersPerSecond: Double?,
)

// The stored Navigation settings with whether the speaker is out: what shapes the route's card, joined in one
// value so the route's typed combine stays at five flows.
internal data class NavigationInput(
    val settings: NavigationSettings,
    val voiceUnavailable: Boolean,
)

// The route row's time, the vehicle on the line only with its setting on, and
// the turn card as its three settings shape it, which hides while the choice
// card is open. Until the [input] (the stored settings) is read the row and the
// line take the defaults, and the card stays hidden, so a driver who switched
// it off never sees it flash. The card's spoken-prompts control follows the
// setting, and is absent where the speaker cannot speak.
internal fun FollowedRoute.withSettings(input: NavigationInput?): ActiveRouteState =
    (input?.settings ?: NavigationSettings.Default).let { settings ->
        state.copy(
            rowTime = settings.routeRowTime,
            vehicleOnLine = state.vehicleOnLine?.takeIf { settings.vehicleOnRouteLine },
            turnCard =
                turnCardStateOrNull(
                    upcomingTurns = upcomingTurns,
                    remainingMeters = state.progress.remainingMeters,
                    fixPlaced = fixPlaced,
                    offRoute = offRoute,
                    reroute = state.reroute,
                    choosing = state.choice != null,
                    settings =
                        TurnCardSettings(
                            show = input != null && settings.turnCard,
                            showNextAfter = settings.turnCardNextAfter,
                            showStraight = settings.turnCardStraight,
                            spoken = settings.spokenPrompts.takeUnless { input?.voiceUnavailable == true },
                        ),
                ),
        )
    }

private fun ActiveRoute?.sessionView(session: Long): SessionView =
    this
        ?.takeIf { it.session == session }
        ?.let { active ->
            SessionView(
                reroute = active.reroute,
                choice =
                    active.takeIf { it.choosing }?.let {
                        RouteChoiceState(
                            session = session,
                            candidates =
                                it.candidates.map { candidate ->
                                    CandidateSummary(
                                        distanceMeters = candidate.route.distanceMeters,
                                        durationSeconds = candidate.route.durationSeconds,
                                    )
                                },
                            selected = it.selected,
                            finding = it.finding,
                            searchCompleted = it.searchCompleted,
                        )
                    },
                alternativeLines =
                    active.candidates
                        .takeIf { active.choosing }
                        .orEmpty()
                        .filterIndexed { index, _ -> index != active.selected }
                        .map { it.route.points },
            )
        } ?: SessionView()

/**
 * How long the vehicle must read MOVING without a break before the route
 * choice card closes by itself, keeping the route chosen. Internal so tests
 * probe both sides of it.
 */
internal const val ROUTE_CHOICE_DRIVING_CLOSE_MS = 30_000L
