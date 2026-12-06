@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.ui.home

import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import app.cash.turbine.test
import io.github.seijikohara.femto.data.location.MAX_GAP_SECONDS
import io.github.seijikohara.femto.data.location.MIN_MOVING_SPEED_MS
import io.github.seijikohara.femto.data.location.TripState
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.routing.ActiveRoute
import io.github.seijikohara.femto.data.routing.NavigationSettings
import io.github.seijikohara.femto.data.routing.OnLinePoint
import io.github.seijikohara.femto.data.routing.RerouteStatus
import io.github.seijikohara.femto.data.routing.Route
import io.github.seijikohara.femto.data.routing.RouteCandidate
import io.github.seijikohara.femto.data.routing.RouteFix
import io.github.seijikohara.femto.data.routing.RoutePoint
import io.github.seijikohara.femto.data.routing.RouteProgress
import io.github.seijikohara.femto.data.routing.RouteRowTime
import io.github.seijikohara.femto.data.routing.RouteTurn
import io.github.seijikohara.femto.data.routing.TurnKind
import io.github.seijikohara.femto.testfixtures.BADGE_NOW
import io.github.seijikohara.femto.testfixtures.EAST
import io.github.seijikohara.femto.testfixtures.FIX_ACCURACY_M
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.ROUTE_LONGITUDE
import io.github.seijikohara.femto.testfixtures.RecordedVoice
import io.github.seijikohara.femto.testfixtures.TEST_EPOCH_MS
import io.github.seijikohara.femto.testfixtures.TEST_PROVIDER
import io.github.seijikohara.femto.testfixtures.at
import io.github.seijikohara.femto.testfixtures.collectUiState
import io.github.seijikohara.femto.testfixtures.fakeAddress
import io.github.seijikohara.femto.testfixtures.fakeEquatorRoute
import io.github.seijikohara.femto.testfixtures.fakeLocation
import io.github.seijikohara.femto.testfixtures.fakeOutAndBackRoute
import io.github.seijikohara.femto.testfixtures.fakeParallelRoadsRoute
import io.github.seijikohara.femto.testfixtures.fakeRoute
import io.github.seijikohara.femto.testfixtures.fakeRouteFix
import io.github.seijikohara.femto.testfixtures.fakeTripState
import io.github.seijikohara.femto.testfixtures.homeViewModel
import io.github.seijikohara.femto.testfixtures.liveGpsFix
import io.github.seijikohara.femto.testfixtures.movingFix
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The active route on the dashboard, followed through [DashboardRouteFollow], with the turn card it shapes and the
 * spoken turn prompts [TurnVoice] steps from the same follow.
 */
@RunWith(RobolectricTestRunner::class)
class HomeViewModelRouteTest {
    @get:Rule
    val mainRule = MainDispatcherRule(UnconfinedTestDispatcher())

    // --- Active route (issue #389 phase 3) ------------------------------------

    @Test
    fun `an active route shows its line and what is left of it from the fix`() =
        runTest {
            val viewModel = routeViewModel(location = fakeLocation(latitude = 0.0, longitude = 0.1), available = true)
            collectUiState(viewModel)

            val route = assertNotNull(viewModel.uiState.value.activeRoute)
            assertEquals(EQUATOR_ROUTE.points, route.line)
            assertEquals(11_000.0, route.progress.remainingMeters, 1.0)
            assertEquals(600.0, route.progress.remainingSeconds, 0.1)
        }

    @Test
    fun `an active route counts from its start until a fix arrives`() =
        runTest {
            val viewModel = routeViewModel(location = null, available = true)
            collectUiState(viewModel)

            assertEquals(
                RouteProgress(22_000.0, 1_200.0),
                viewModel.uiState.value.activeRoute
                    ?.progress,
            )
        }

    @Test
    fun `no route shows where routing is not offered`() =
        runTest {
            // A stable build, or the Google backend: the route stays set but hidden.
            val viewModel = routeViewModel(location = fakeLocation(latitude = 0.0, longitude = 0.1), available = false)
            collectUiState(viewModel)

            assertEquals(fakeAddress(), viewModel.uiState.value.address, "the dashboard state has arrived")
            assertNull(viewModel.uiState.value.activeRoute)
        }

    @Test
    fun `the dashboard knows where routing is offered, so a long press can pick a destination`() =
        runTest {
            val viewModel = routeViewModel(available = true)
            collectUiState(viewModel)

            assertTrue(viewModel.uiState.value.routingAvailable)
        }

    @Test
    fun `where routing is not offered a long press picks nothing`() =
        runTest {
            val viewModel = routeViewModel(available = false)
            collectUiState(viewModel)

            assertEquals(fakeAddress(), viewModel.uiState.value.address, "the dashboard state has arrived")
            assertFalse(viewModel.uiState.value.routingAvailable)
        }

    @Test
    fun `the progress carries each fix to the next, so a pass back along the road is not taken for this one`() =
        runTest {
            // On the way out, a fix nearer the way back: judged alone it would
            // leave 3.3 km where 18.9 km are left.
            val location = MutableStateFlow<Location?>(fakeLocation(latitude = 0.0, longitude = 0.029))
            val viewModel =
                routeViewModel(locationFlow = location, available = true, route = fakeOutAndBackRoute())
            collectUiState(viewModel)

            location.value = fakeLocation(latitude = 0.00015, longitude = 0.03)

            assertEquals(
                18_925.0,
                assertNotNull(viewModel.uiState.value.activeRoute).progress.remainingMeters,
                1.0,
            )
        }

    @Test
    fun `onAction ClearRoute clears the active route and emits no event`() =
        runTest {
            var clears = 0
            val viewModel = routeViewModel(location = null, available = true, clearRoute = { clears++ })
            viewModel.events.test {
                viewModel.onAction(HomeAction.ClearRoute)
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(1, clears)
        }

    @Test
    fun `leaving the route reports the session and the fix`() =
        runTest {
            val location = MutableStateFlow<Location?>(null)
            val left = mutableListOf<Pair<Long, RouteFix>>()
            val viewModel =
                routeViewModel(
                    locationFlow = location,
                    available = true,
                    onLeftRoute = { session, fix -> left += session to fix },
                )
            collectUiState(viewModel)

            leaveTheRoute(location)

            assertEquals(
                listOf(
                    SESSION to
                        fakeRouteFix(
                            RoutePoint(OFF_ROUTE_LATITUDE, ROUTE_LONGITUDE),
                            elapsedMs = 6_000L,
                            accuracyMeters = FIX_ACCURACY_M,
                            bearingDegrees = EAST,
                        ),
                ),
                left,
            )
        }

    @Test
    fun `back on the route is reported`() =
        runTest {
            val location = MutableStateFlow<Location?>(null)
            val back = mutableListOf<Long>()
            val viewModel = routeViewModel(locationFlow = location, available = true, onBackOnRoute = { back += it })
            collectUiState(viewModel)
            leaveTheRoute(location)

            // On the line again for two seconds.
            (7..9).forEach { second -> location.value = movingFix(latitude = 0.0, second = second) }

            assertEquals(listOf(SESSION), back)
        }

    @Test
    fun `a status change keeps the progress and shows the status`() =
        runTest {
            // Fixes that are not replayed: a follow that started over would see none and count from the start again.
            val location = MutableSharedFlow<Location?>()
            val active = MutableStateFlow<ActiveRoute?>(activeRouteOf(EQUATOR_ROUTE))
            val viewModel = routeViewModel(locationFlow = location, available = true, activeRouteFlow = active)
            collectUiState(viewModel)
            location.emit(fakeLocation(latitude = 0.0, longitude = 0.1))

            active.value = active.value?.copy(reroute = RerouteStatus.REROUTING)

            val route = assertNotNull(viewModel.uiState.value.activeRoute)
            assertEquals(RerouteStatus.REROUTING, route.reroute)
            assertEquals(11_000.0, route.progress.remainingMeters, 1.0)
        }

    @Test
    fun `the route row shows the arrival time until the setting picks the time remaining`() =
        runTest {
            val settings = MutableStateFlow(NavigationSettings.Default)
            val viewModel = routeViewModel(available = true, navigationSettingsFlow = settings)
            collectUiState(viewModel)
            assertEquals(
                RouteRowTime.ARRIVAL,
                viewModel.uiState.value.activeRoute
                    ?.rowTime,
            )

            settings.value = settings.value.copy(routeRowTime = RouteRowTime.REMAINING)

            assertEquals(
                RouteRowTime.REMAINING,
                viewModel.uiState.value.activeRoute
                    ?.rowTime,
            )
        }

    // --- The vehicle on the line ------------------------------------------------

    @Test
    fun `the route carries the point of the line the map draws the vehicle at`() =
        runTest {
            val viewModel = routeViewModel(location = besideTheRoute(), available = true)
            collectUiState(viewModel)

            assertOnTheLineHalfway(assertNotNull(viewModel.uiState.value.activeRoute).vehicleOnLine)
        }

    @Test
    fun `with the setting off the route carries no point, so the map draws the fix`() =
        runTest {
            val viewModel =
                routeViewModel(
                    location = besideTheRoute(),
                    available = true,
                    navigationSettingsFlow = flowOf(NavigationSettings.Default.copy(vehicleOnRouteLine = false)),
                )
            collectUiState(viewModel)

            val route = assertNotNull(viewModel.uiState.value.activeRoute)
            assertEquals(11_000.0, route.progress.remainingMeters, 1.0, "the route follows the fix")
            assertNull(route.vehicleOnLine)
        }

    // A follow that started over would place no fix until the next one arrives: the progress back at the start, the
    // off-route watch unarmed, and no point on the line.
    @Test
    fun `switching the setting off and on again keeps the follow going`() =
        runTest {
            // Fixes that are not replayed: a follow that started over would see none.
            val location = MutableSharedFlow<Location?>()
            val settings = MutableStateFlow(NavigationSettings.Default)
            val viewModel = routeViewModel(locationFlow = location, available = true, navigationSettingsFlow = settings)
            collectUiState(viewModel)
            location.emit(besideTheRoute())

            settings.value = settings.value.copy(vehicleOnRouteLine = false)
            assertNull(assertNotNull(viewModel.uiState.value.activeRoute).vehicleOnLine)
            settings.value = settings.value.copy(vehicleOnRouteLine = true)

            assertOnTheLineHalfway(assertNotNull(viewModel.uiState.value.activeRoute).vehicleOnLine)
        }

    // Cheap GPS receivers leave the speed unset while moving.
    @Test
    fun `a GPS fix without speed moves at the trip's speed, so leaving the route is noticed`() =
        runTest {
            val location = MutableStateFlow<Location?>(null)
            val left = mutableListOf<Pair<Long, RouteFix>>()
            val viewModel =
                routeViewModel(
                    locationFlow = location,
                    available = true,
                    tripState = fakeTripState(currentSpeedMs = TRIP_SPEED_MS),
                    onLeftRoute = { session, fix -> left += session to fix },
                )
            collectUiState(viewModel)

            leaveTheRoute(location, hasSpeed = false)

            assertEquals(
                listOf(SESSION to TRIP_SPEED_MS.toFloat()),
                left.map { (session, fix) ->
                    session to
                        fix.speedMetersPerSecond
                },
            )
        }

    @Test
    fun `a network fix without speed is still left out of the watch`() =
        runTest {
            val location = MutableStateFlow<Location?>(null)
            val left = mutableListOf<Pair<Long, RouteFix>>()
            val viewModel =
                routeViewModel(
                    locationFlow = location,
                    available = true,
                    tripState = fakeTripState(currentSpeedMs = TRIP_SPEED_MS),
                    onLeftRoute = { session, fix -> left += session to fix },
                )
            collectUiState(viewModel)

            leaveTheRoute(location, hasSpeed = false, provider = LocationManager.NETWORK_PROVIDER)

            assertEquals(emptyList(), left)
        }

    // --- The turn card (issue #389 phase 4) ------------------------------------

    @Test
    fun `a route with turn data shows the next turn and its distance on the card`() =
        runTest {
            val viewModel =
                routeViewModel(
                    location = fakeLocation(latitude = 0.0, longitude = ROUTE_LONGITUDE),
                    available = true,
                    route = TURNING_ROUTE,
                )
            collectUiState(viewModel)

            val card = assertNotNull(assertNotNull(viewModel.uiState.value.activeRoute).turnCard)
            assertEquals(TurnManeuver.Turn(TurnKind.LEFT), card.maneuver)
            assertEquals(5_500.0, card.distanceMeters, 1.0)
        }

    // A route kept by a build before the turn data, or one the engine gave none for: no card, not a destination flag.
    @Test
    fun `a route without turn data shows no card at all`() =
        runTest {
            val viewModel =
                routeViewModel(
                    location = fakeLocation(latitude = 0.0, longitude = ROUTE_LONGITUDE),
                    available = true,
                    route = EQUATOR_ROUTE,
                )
            collectUiState(viewModel)

            val route = assertNotNull(viewModel.uiState.value.activeRoute)
            assertEquals(16_500.0, route.progress.remainingMeters, 1.0, "the route follows the fix")
            assertNull(route.turnCard)
        }

    // A route restored after a restart counts from the start of its line until the first fix, which can lie far
    // behind the vehicle: the card waits for the fix.
    @Test
    fun `a restored route shows no card until the first fix, and the card with it`() =
        runTest {
            // A receiver that has not fixed yet: the dashboard has no position.
            val location = MutableStateFlow<Location?>(null)
            val viewModel = routeViewModel(locationFlow = location, available = true, route = TURNING_ROUTE)
            collectUiState(viewModel)
            val beforeTheFix = assertNotNull(viewModel.uiState.value.activeRoute, "the route shows before the fix")

            location.value = beforeTheTurn()

            assertNull(beforeTheFix.turnCard)
            assertEquals(
                5_500.0,
                assertNotNull(
                    viewModel.uiState.value.activeRoute
                        ?.turnCard,
                ).distanceMeters,
                1.0,
            )
        }

    // A driver who switched the card off must not see it flash while the settings store is still being read. Like the
    // route itself, the route row's time is seeded, so a slow settings store never holds the dashboard back.
    @Test
    fun `the card stays hidden until the stored settings are read`() =
        runTest {
            val settings = MutableSharedFlow<NavigationSettings>()
            val viewModel =
                routeViewModel(
                    location = beforeTheTurn(),
                    available = true,
                    route = TURNING_ROUTE,
                    navigationSettingsFlow = settings,
                )
            collectUiState(viewModel)
            val notReadYet = assertNotNull(viewModel.uiState.value.activeRoute, "the route shows before the read")

            settings.emit(NavigationSettings.Default)

            assertNull(notReadYet.turnCard)
            assertEquals(RouteRowTime.ARRIVAL, notReadYet.rowTime)
            assertNotNull(
                viewModel.uiState.value.activeRoute
                    ?.turnCard,
            )
        }

    @Test
    fun `the card shows only once the choice card closes`() =
        runTest {
            val active = MutableStateFlow<ActiveRoute?>(choosingRoute().copy(route = TURNING_ROUTE))
            val viewModel = routeViewModel(location = beforeTheTurn(), available = true, activeRouteFlow = active)
            collectUiState(viewModel)
            val whileChoosing = viewModel.uiState.value.activeRoute

            active.value = active.value?.copy(choosing = false, finding = false)

            assertEquals(
                true to null,
                (whileChoosing?.choice != null) to whileChoosing?.turnCard,
                "the choice card shows alone",
            )
            assertEquals(
                TurnManeuver.Turn(TurnKind.LEFT),
                viewModel.uiState.value.activeRoute
                    ?.turnCard
                    ?.maneuver,
            )
        }

    // With "Reroute automatically" off nothing reroutes: the status stays NONE, and the follow alone hides the card.
    @Test
    fun `the card hides while the vehicle is off the route and comes back once it is on it again`() =
        runTest {
            val location = MutableStateFlow<Location?>(null)
            val viewModel = routeViewModel(locationFlow = location, available = true, route = TURNING_ROUTE)
            collectUiState(viewModel)
            leaveTheRoute(location)
            val offTheRoute = viewModel.uiState.value.activeRoute

            (7..9).forEach { second -> location.value = movingFix(latitude = 0.0, second = second) }

            assertEquals(
                RerouteStatus.NONE to null,
                offTheRoute?.reroute to offTheRoute?.turnCard,
                "off the route, with no reroute",
            )
            assertNotNull(
                viewModel.uiState.value.activeRoute
                    ?.turnCard,
            )
        }

    @Test
    fun `while a reroute's status shows the card hides`() =
        runTest {
            val active = MutableStateFlow<ActiveRoute?>(activeRouteOf(TURNING_ROUTE))
            val viewModel = routeViewModel(location = beforeTheTurn(), available = true, activeRouteFlow = active)
            collectUiState(viewModel)
            assertNotNull(
                viewModel.uiState.value.activeRoute
                    ?.turnCard,
                "the card shows before the reroute",
            )

            active.value = active.value?.copy(reroute = RerouteStatus.REROUTING)

            assertNull(
                viewModel.uiState.value.activeRoute
                    ?.turnCard,
            )
        }

    @Test
    fun `past the last turn the card shows the destination at the distance left, and 0 there`() =
        runTest {
            // A quarter of the way along the second leg, past the turn at its start.
            val location = MutableStateFlow<Location?>(fakeLocation(latitude = 0.0, longitude = 0.15))
            val viewModel = routeViewModel(locationFlow = location, available = true, route = TURNING_ROUTE)
            collectUiState(viewModel)
            val pastTheTurn = assertNotNull(
                viewModel.uiState.value.activeRoute
                    ?.turnCard,
            )

            location.value = fakeLocation(latitude = 0.0, longitude = 0.2)

            val atTheEnd = assertNotNull(
                viewModel.uiState.value.activeRoute
                    ?.turnCard,
            )
            assertEquals(TurnManeuver.Arrive to TurnManeuver.Arrive, pastTheTurn.maneuver to atTheEnd.maneuver)
            assertEquals(5_500.0, pastTheTurn.distanceMeters, 1.0)
            assertEquals(0.0, atTheEnd.distanceMeters, 1.0)
        }

    @Test
    fun `with the turn card setting off no card shows`() =
        runTest {
            val viewModel =
                routeViewModel(
                    location = beforeTheTurn(),
                    available = true,
                    route = TURNING_ROUTE,
                    navigationSettingsFlow = flowOf(NavigationSettings.Default.copy(turnCard = false)),
                )
            collectUiState(viewModel)

            assertEquals(
                true to null,
                (viewModel.uiState.value.activeRoute != null) to
                    viewModel.uiState.value.activeRoute
                        ?.turnCard,
            )
        }

    // "Continue straight" counts only with its switch on, and the turn after next shows only with its own.
    @Test
    fun `the turn card's two refinements reach the card`() =
        runTest {
            val settings = MutableStateFlow(NavigationSettings.Default)
            val viewModel =
                routeViewModel(
                    location = beforeTheTurn(),
                    available = true,
                    route = STRAIGHT_THEN_LEFT_ROUTE,
                    navigationSettingsFlow = settings,
                )
            collectUiState(viewModel)
            val shown =
                listOf(
                    NavigationSettings.Default,
                    NavigationSettings.Default.copy(turnCardStraight = true),
                    NavigationSettings.Default.copy(turnCardStraight = true, turnCardNextAfter = false),
                ).map { value ->
                    settings.value = value
                    viewModel.uiState.value.activeRoute
                        ?.turnCard
                        ?.let { it.maneuver to it.then }
                }

            assertEquals(
                listOf(
                    TurnManeuver.Turn(TurnKind.LEFT) to null,
                    TurnManeuver.Turn(TurnKind.STRAIGHT) to TurnManeuver.Turn(TurnKind.LEFT),
                    TurnManeuver.Turn(TurnKind.STRAIGHT) to null,
                ),
                shown,
            )
        }

    // A follow that started over would see no fix until the next one arrives and count the turn from the start of the
    // line again, 11 km away.
    @Test
    fun `switching the turn card off and on again keeps the follow going`() =
        runTest {
            // Fixes that are not replayed: a follow that started over would see none.
            val location = MutableSharedFlow<Location?>()
            val settings = MutableStateFlow(NavigationSettings.Default)
            val viewModel =
                routeViewModel(
                    locationFlow = location,
                    available = true,
                    route = TURNING_ROUTE,
                    navigationSettingsFlow = settings,
                )
            collectUiState(viewModel)
            location.emit(fakeLocation(latitude = 0.0, longitude = ROUTE_LONGITUDE))

            settings.value = settings.value.copy(turnCard = false)
            assertNull(
                viewModel.uiState.value.activeRoute
                    ?.turnCard,
            )
            settings.value = settings.value.copy(turnCard = true)

            assertEquals(
                5_500.0,
                assertNotNull(
                    viewModel.uiState.value.activeRoute
                        ?.turnCard,
                ).distanceMeters,
                1.0,
            )
        }

    // --- The spoken turn prompts -------------------------------------------------

    // The prompts lead by the fix's speed: at 10 m/s the final one is due within 60 m, and the left turn at the halfway
    // point of the route lies about 40 m ahead of this fix.
    // Settings that never complete, as the stored ones never do: a finished flow would end the dashboard's collection
    // and close the voice with it, which the tests below that watch the voice stay open would read as a close.
    private val stillOpenSettings = MutableStateFlow(NavigationSettings.Default)

    private fun insideTheFinalLead(): Location =
        fakeLocation(latitude = 0.0, longitude = NEAR_TURN_LONGITUDE, speedMps = 10f)

    @Test
    fun `a fix inside the final lead speaks the final prompt once and opens the engine`() =
        runTest {
            val voice = RecordedVoice()
            val viewModel =
                routeViewModel(
                    location = insideTheFinalLead(),
                    available = true,
                    route = TURNING_ROUTE,
                    navigationSettingsFlow = stillOpenSettings,
                    voice = voice,
                )
            collectUiState(viewModel)

            assertEquals(
                Triple(listOf("FINAL" to "final at 40 m"), 1, 0),
                Triple(voice.spoken, voice.opens, voice.closes),
            )
        }

    @Test
    fun `with spoken prompts off nothing is spoken and the engine is neither opened nor closed`() =
        runTest {
            val voice = RecordedVoice()
            val viewModel =
                routeViewModel(
                    location = insideTheFinalLead(),
                    available = true,
                    route = TURNING_ROUTE,
                    navigationSettingsFlow = flowOf(NavigationSettings.Default.copy(spokenPrompts = false)),
                    voice = voice,
                )
            collectUiState(viewModel)

            assertEquals<Any>(Triple(emptyList<Any>(), 0, 0), Triple(voice.spoken, voice.opens, voice.closes))
        }

    // The close belongs to the engine this view model opened: once, when voice stops being wanted, and never again
    // while it stays unwanted.
    @Test
    fun `switching spoken prompts or the turn card off while the engine is open closes it once`() =
        runTest {
            val settings = MutableStateFlow(NavigationSettings.Default)
            val voice = RecordedVoice()
            val viewModel =
                routeViewModel(
                    location = insideTheFinalLead(),
                    available = true,
                    route = TURNING_ROUTE,
                    navigationSettingsFlow = settings,
                    voice = voice,
                )
            collectUiState(viewModel)
            val whileOn = Pair(voice.opens, voice.closes)

            settings.value = settings.value.copy(spokenPrompts = false)
            val afterTheFirstOff = voice.closes
            settings.value = settings.value.copy(turnCard = false)
            settings.value = settings.value.copy(turnCardNextAfter = false)

            assertEquals(Triple(Pair(1, 0), 1, 1), Triple(whileOn, afterTheFirstOff, voice.closes))
        }

    @Test
    fun `with the turn card off nothing is spoken`() =
        runTest {
            val voice = RecordedVoice()
            val viewModel =
                routeViewModel(
                    location = insideTheFinalLead(),
                    available = true,
                    route = TURNING_ROUTE,
                    navigationSettingsFlow = flowOf(NavigationSettings.Default.copy(turnCard = false)),
                    voice = voice,
                )
            collectUiState(viewModel)

            assertEquals<Any>(Triple(emptyList<Any>(), 0, 0), Triple(voice.spoken, voice.opens, voice.closes))
        }

    @Test
    fun `nothing is spoken before the stored settings are read`() =
        runTest {
            val settings = MutableSharedFlow<NavigationSettings>()
            val voice = RecordedVoice()
            val viewModel =
                routeViewModel(
                    location = insideTheFinalLead(),
                    available = true,
                    route = TURNING_ROUTE,
                    navigationSettingsFlow = settings,
                    voice = voice,
                )
            collectUiState(viewModel)
            val beforeTheRead = Pair(voice.spoken.toList(), voice.opens)

            settings.emit(NavigationSettings.Default)

            assertEquals(
                Pair(Pair(emptyList<Pair<String, String>>(), 0), listOf("FINAL" to "final at 40 m")),
                Pair(beforeTheRead, voice.spoken),
            )
        }

    @Test
    fun `the same fix delivered twice speaks once`() =
        runTest {
            val location = MutableSharedFlow<Location?>()
            val voice = RecordedVoice()
            val viewModel =
                routeViewModel(locationFlow = location, available = true, route = TURNING_ROUTE, voice = voice)
            collectUiState(viewModel)

            location.emit(insideTheFinalLead())
            location.emit(insideTheFinalLead())

            assertEquals(1, voice.spoken.size)
        }

    @Test
    fun `nothing is spoken while the route choice card is open, and the prompt comes once it closes`() =
        runTest {
            val active = MutableStateFlow<ActiveRoute?>(choosingRoute().copy(route = TURNING_ROUTE))
            val voice = RecordedVoice()
            val viewModel =
                routeViewModel(
                    location = insideTheFinalLead(),
                    available = true,
                    activeRouteFlow = active,
                    voice = voice,
                )
            collectUiState(viewModel)
            val whileChoosing = voice.spoken.toList()

            active.value = active.value?.copy(choosing = false, finding = false)

            assertEquals(emptyList<Pair<String, String>>() to 1, whileChoosing to voice.spoken.size)
        }

    @Test
    fun `leaving the dashboard closes the engine`() =
        runTest {
            val voice = RecordedVoice()
            val viewModel =
                routeViewModel(
                    location = insideTheFinalLead(),
                    available = true,
                    route = TURNING_ROUTE,
                    navigationSettingsFlow = stillOpenSettings,
                    voice = voice,
                )
            val collection =
                collectUiState(viewModel)
            val whileShown = voice.closes

            collection.cancel()
            advanceUntilIdle()

            assertEquals(0 to 1, whileShown to voice.closes)
        }

    // A build without routing has no route to follow: its voice callbacks are never called, so the speaker is never
    // created.
    @Test
    fun `where routing is not offered the engine is neither opened nor closed`() =
        runTest {
            val voice = RecordedVoice()
            val viewModel =
                routeViewModel(
                    location = insideTheFinalLead(),
                    available = false,
                    route = TURNING_ROUTE,
                    voice = voice,
                )
            val collection =
                collectUiState(viewModel)
            collection.cancel()
            advanceUntilIdle()

            assertEquals<Any>(Triple(0, 0, emptyList<Any>()), Triple(voice.opens, voice.closes, voice.spoken))
        }

    // The dashboard left for longer than the grace and reopened: the follow starts again on the same route, which must
    // not forget the turns it announced.
    @Test
    fun `the collection ending and starting again on the same route speaks no prompt twice`() =
        runTest {
            val voice = RecordedVoice()
            val viewModel =
                routeViewModel(
                    location = insideTheFinalLead(),
                    available = true,
                    route = TURNING_ROUTE,
                    navigationSettingsFlow = stillOpenSettings,
                    voice = voice,
                )
            val first = collectUiState(viewModel)
            first.cancel()
            advanceUntilIdle()

            collectUiState(viewModel)

            // Opened again for the second collection, and the one prompt was spoken once.
            assertEquals(Pair(1, 2), Pair(voice.spoken.size, voice.opens))
        }

    @Test
    fun `a reroute, a new route of the same session, gets prompts of its own`() =
        runTest {
            val active = MutableStateFlow<ActiveRoute?>(activeRouteOf(TURNING_ROUTE))
            val voice = RecordedVoice()
            val viewModel =
                routeViewModel(
                    location = insideTheFinalLead(),
                    available = true,
                    activeRouteFlow = active,
                    navigationSettingsFlow = stillOpenSettings,
                    voice = voice,
                )
            collectUiState(viewModel)
            val beforeTheReroute = voice.spoken.size

            active.value =
                active.value?.copy(route = TURNING_ROUTE.copy(distanceMeters = TURNING_ROUTE.distanceMeters + 1))

            assertEquals(Pair(1, 2), Pair(beforeTheReroute, voice.spoken.size))
        }

    @Test
    fun `nothing is spoken before the speed unit is read`() =
        runTest {
            val unit = MutableSharedFlow<SpeedUnit>()
            val voice = RecordedVoice()
            val viewModel =
                routeViewModel(
                    location = insideTheFinalLead(),
                    available = true,
                    route = TURNING_ROUTE,
                    navigationSettingsFlow = stillOpenSettings,
                    speedUnitFlow = unit,
                    voice = voice,
                )
            collectUiState(viewModel)
            val beforeTheRead = Pair(voice.spoken.size, voice.opens)

            unit.emit(SpeedUnit.KILOMETERS_PER_HOUR)

            assertEquals(Pair(Pair(0, 0), 1), Pair(beforeTheRead, voice.spoken.size))
        }

    // The vehicle lies along the line within the final lead of the turn while the watch says it is off the route:
    // the card is hidden, and so is the voice, until it is back on it.
    @Test
    fun `nothing is spoken while the vehicle is off the route, and the prompt comes once it is back`() =
        runTest {
            val location = MutableStateFlow<Location?>(null)
            val voice = RecordedVoice()
            val viewModel =
                routeViewModel(
                    locationFlow = location,
                    available = true,
                    route = TURNING_ROUTE,
                    navigationSettingsFlow = stillOpenSettings,
                    voice = voice,
                )
            collectUiState(viewModel)
            location.value = movingFix(latitude = 0.0, second = 0)
            (1..6).forEach { second -> location.value = movingFix(OFF_ROUTE_LATITUDE, second) }
            location.value = movingFix(OFF_ROUTE_LATITUDE, second = 7, longitude = NEAR_TURN_LONGITUDE)
            location.value = movingFix(OFF_ROUTE_LATITUDE, second = 8, longitude = NEAR_TURN_LONGITUDE)
            val whileOff = voice.spoken.toList()

            (9..12).forEach { second ->
                location.value = movingFix(latitude = 0.0, second = second, longitude = NEAR_TURN_LONGITUDE)
            }

            assertEquals(Pair(emptyList<Pair<String, String>>(), 1), Pair(whileOff, voice.spoken.size))
        }

    @Test
    fun `nothing is spoken while a reroute's status shows, and the prompt comes once it is gone`() =
        runTest {
            val active =
                MutableStateFlow<ActiveRoute?>(activeRouteOf(TURNING_ROUTE).copy(reroute = RerouteStatus.REROUTING))
            val voice = RecordedVoice()
            val viewModel =
                routeViewModel(
                    location = insideTheFinalLead(),
                    available = true,
                    activeRouteFlow = active,
                    navigationSettingsFlow = stillOpenSettings,
                    voice = voice,
                )
            collectUiState(viewModel)
            val whileRerouting = voice.spoken.toList()

            active.value = active.value?.copy(reroute = RerouteStatus.NONE)

            assertEquals(Pair(emptyList<Pair<String, String>>(), 1), Pair(whileRerouting, voice.spoken.size))
        }

    // --- The turn card's control for the spoken prompts -----------------------------

    @Test
    fun `the card's spoken state follows the setting`() =
        runTest {
            val settings = MutableStateFlow(NavigationSettings.Default)
            val viewModel =
                routeViewModel(
                    location = beforeTheTurn(),
                    available = true,
                    route = TURNING_ROUTE,
                    navigationSettingsFlow = settings,
                )
            collectUiState(viewModel)
            val shown = mutableListOf<Boolean?>()

            shown += viewModel.uiState.value.activeRoute
                ?.turnCard
                ?.spoken
            settings.value = settings.value.copy(spokenPrompts = false)
            shown += viewModel.uiState.value.activeRoute
                ?.turnCard
                ?.spoken

            assertEquals(listOf<Boolean?>(true, false), shown)
        }

    @Test
    fun `the card offers no control while the speaker is unavailable`() =
        runTest {
            val unavailable = MutableStateFlow(true)
            val viewModel =
                routeViewModel(
                    location = beforeTheTurn(),
                    available = true,
                    route = TURNING_ROUTE,
                    voiceUnavailableFlow = unavailable,
                )
            collectUiState(viewModel)
            val whileUnavailable = viewModel.uiState.value.activeRoute
                ?.turnCard

            unavailable.value = false

            assertEquals(
                Pair(null, true),
                Pair(
                    whileUnavailable?.spoken,
                    viewModel.uiState.value.activeRoute
                        ?.turnCard
                        ?.spoken,
                ),
            )
        }

    // The speaker's status falls back to Closed with the dashboard left; the flow the card reads does not.
    @Test
    fun `the control stays off the card across a close and a reopen while the speaker cannot speak`() =
        runTest {
            val viewModel =
                routeViewModel(
                    location = beforeTheTurn(),
                    available = true,
                    route = TURNING_ROUTE,
                    voiceUnavailableFlow = MutableStateFlow(true),
                )
            val first = collectUiState(viewModel)
            val before = viewModel.uiState.value.activeRoute
                ?.turnCard
            first.cancel()
            advanceUntilIdle()

            collectUiState(viewModel)

            assertEquals(
                Pair(null, null),
                Pair(
                    before?.spoken,
                    viewModel.uiState.value.activeRoute
                        ?.turnCard
                        ?.spoken,
                ),
            )
        }

    @Test
    fun `a tap on the card writes the opposite of the value it shows`() =
        runTest {
            val settings = MutableStateFlow(NavigationSettings.Default)
            val written = mutableListOf<Boolean>()
            val viewModel =
                routeViewModel(
                    location = beforeTheTurn(),
                    available = true,
                    route = TURNING_ROUTE,
                    navigationSettingsFlow = settings,
                    setSpokenPrompts = { value ->
                        written += value
                        settings.value = settings.value.copy(spokenPrompts = value)
                    },
                )
            collectUiState(viewModel)

            viewModel.onAction(HomeAction.ToggleSpokenPrompts)
            advanceUntilIdle()
            viewModel.onAction(HomeAction.ToggleSpokenPrompts)
            advanceUntilIdle()

            assertEquals(listOf(false, true), written)
        }

    @Test
    fun `a tap does nothing where the card offers no control`() =
        runTest {
            val written = mutableListOf<Boolean>()
            val viewModel =
                routeViewModel(
                    location = beforeTheTurn(),
                    available = true,
                    route = TURNING_ROUTE,
                    voiceUnavailableFlow = flowOf(true),
                    setSpokenPrompts = { written += it },
                )
            collectUiState(viewModel)

            viewModel.onAction(HomeAction.ToggleSpokenPrompts)
            advanceUntilIdle()

            assertEquals(emptyList(), written)
        }

    @Test
    fun `a tap does nothing with no card on the map`() =
        runTest {
            val written = mutableListOf<Boolean>()
            val viewModel =
                routeViewModel(available = true, route = EQUATOR_ROUTE, setSpokenPrompts = { written += it })
            collectUiState(viewModel)

            viewModel.onAction(HomeAction.ToggleSpokenPrompts)
            advanceUntilIdle()

            assertEquals(emptyList(), written)
        }

    // --- The route kept across a restart ---------------------------------------

    // The keeper's first-fix decision must run with nothing on the map too.
    @Test
    fun `each live GPS fix's time reaches the route keeper, with no route on the map`() =
        runTest {
            val times = mutableListOf<Long>()
            val viewModel =
                routeViewModel(
                    location =
                        fakeLocation(
                            provider = LocationManager.GPS_PROVIDER,
                            timeMs = GPS_TIME_MS,
                            elapsedRealtimeNanos = BADGE_NOW,
                        ),
                    available = true,
                    activeRouteFlow = flowOf(null),
                    onGpsFix = { times += it },
                    nowElapsedRealtimeNanos = { BADGE_NOW },
                )
            collectUiState(viewModel)

            assertEquals(listOf(GPS_TIME_MS), times)
        }

    // As the trip meter takes fixes: a network position, or the cached seed a subscription replays, says nothing about
    // when the vehicle was last driven.
    @Test
    fun `a network fix and a stale seed never reach the route keeper`() =
        runTest {
            val location = MutableStateFlow<Location?>(null)
            val times = mutableListOf<Long>()
            val viewModel =
                routeViewModel(
                    locationFlow = location,
                    available = true,
                    onGpsFix = { times += it },
                    nowElapsedRealtimeNanos = { BADGE_NOW },
                )
            collectUiState(viewModel)

            location.value =
                fakeLocation(
                    provider = LocationManager.NETWORK_PROVIDER,
                    timeMs = GPS_TIME_MS,
                    elapsedRealtimeNanos = BADGE_NOW,
                )
            location.value =
                fakeLocation(
                    provider = LocationManager.GPS_PROVIDER,
                    timeMs = GPS_TIME_MS + 1,
                    elapsedRealtimeNanos = BADGE_NOW - STALE_SEED_AGE_NANOS,
                )
            location.value =
                fakeLocation(
                    provider = LocationManager.GPS_PROVIDER,
                    timeMs = GPS_TIME_MS + 2,
                    elapsedRealtimeNanos = BADGE_NOW,
                )

            assertEquals(listOf(GPS_TIME_MS + 2), times)
        }

    // --- Route choice card (issue #389 phase 3) -------------------------------

    @Test
    fun `the choice shows the session's candidates and selection`() =
        runTest {
            val viewModel = routeViewModel(available = true, activeRouteFlow = flowOf(choosingRoute()))
            collectUiState(viewModel)

            val route = assertNotNull(viewModel.uiState.value.activeRoute)
            assertEquals(
                RouteChoiceState(
                    session = SESSION,
                    candidates =
                        listOf(
                            CandidateSummary(distanceMeters = 22_000, durationSeconds = 1_200),
                            CandidateSummary(distanceMeters = 22_461, durationSeconds = 1_200),
                        ),
                    selected = 1,
                    finding = true,
                    searchCompleted = false,
                ),
                route.choice,
            )
            assertEquals(PARALLEL_ROUTE.points, route.line, "the selected candidate is the route followed")
            assertEquals(listOf(EQUATOR_ROUTE.points), route.alternativeLines, "the other candidate is drawn thin")
        }

    @Test
    fun `the card says no other route only after a search that ran to its end`() =
        runTest {
            val alone = choosingRoute().copy(route = EQUATOR_ROUTE, candidates = choosingRoute().candidates.take(1))
            val active = MutableStateFlow<ActiveRoute?>(alone.copy(selected = 0, finding = false))
            val viewModel = routeViewModel(available = true, activeRouteFlow = active)
            collectUiState(viewModel)
            val afterAStop = viewModel.uiState.value.activeRoute
                ?.choice
                ?.noOtherRoute

            active.value = active.value?.copy(searchCompleted = true)

            assertEquals(
                false to true,
                afterAStop to
                    viewModel.uiState.value.activeRoute
                        ?.choice
                        ?.noOtherRoute,
            )
        }

    @Test
    fun `a closed choice shows no card and no other lines`() =
        runTest {
            val closed = choosingRoute().copy(choosing = false, finding = false)
            val viewModel = routeViewModel(available = true, activeRouteFlow = flowOf(closed))
            collectUiState(viewModel)

            val route = assertNotNull(viewModel.uiState.value.activeRoute)
            assertEquals(null to emptyList(), route.choice to route.alternativeLines)
        }

    @Test
    fun `selecting a candidate dispatches to the store`() =
        runTest {
            val selections = mutableListOf<Pair<Long, Int>>()
            val viewModel =
                routeViewModel(
                    available = true,
                    activeRouteFlow = flowOf(choosingRoute()),
                    selectRouteCandidate = { session, index -> selections += session to index },
                )
            collectUiState(viewModel)

            viewModel.onAction(HomeAction.SelectRouteCandidate(0))

            assertEquals(listOf(SESSION to 0), selections)
        }

    @Test
    fun `Done on the card dispatches the close to the store`() =
        runTest {
            val closes = mutableListOf<Long>()
            val viewModel =
                routeViewModel(
                    available = true,
                    activeRouteFlow = flowOf(choosingRoute()),
                    closeRouteChoice = { closes += it },
                )
            collectUiState(viewModel)

            viewModel.onAction(HomeAction.CloseRouteChoice)

            assertEquals(listOf(SESSION), closes)
        }

    @Test
    fun `the choice closes after 30 s of driving`() =
        runTest {
            val closes = mutableListOf<Long>()
            val viewModel =
                routeViewModel(
                    location = liveGpsFix(),
                    available = true,
                    activeRouteFlow = flowOf(choosingRoute()),
                    tripStateFlow = flowOf(fakeTripState(currentSpeedMs = MIN_MOVING_SPEED_MS + 10.0)),
                    closeRouteChoice = { closes += it },
                )
            backgroundScope.launch { viewModel.uiState.collect {} }

            at(ROUTE_CHOICE_DRIVING_CLOSE_MS - 1)
            val beforeTheEnd = closes.toList()
            at(ROUTE_CHOICE_DRIVING_CLOSE_MS)

            assertEquals(emptyList<Long>() to listOf(SESSION), beforeTheEnd to closes)
        }

    @Test
    fun `a stop resets the driving count`() =
        runTest {
            val closes = mutableListOf<Long>()
            val trip = MutableStateFlow(fakeTripState(currentSpeedMs = MIN_MOVING_SPEED_MS + 10.0))
            val viewModel =
                routeViewModel(
                    location = liveGpsFix(),
                    available = true,
                    activeRouteFlow = flowOf(choosingRoute()),
                    tripStateFlow = trip,
                    closeRouteChoice = { closes += it },
                )
            backgroundScope.launch { viewModel.uiState.collect {} }
            at(20_000L)

            // A stop at a light, then driving on: the 30 s count starts again.
            trip.value = fakeTripState(currentSpeedMs = 0.0)
            at(25_000L)
            trip.value = fakeTripState(currentSpeedMs = MIN_MOVING_SPEED_MS + 10.0)
            at(25_000L + ROUTE_CHOICE_DRIVING_CLOSE_MS - 1)
            val beforeTheEnd = closes.toList()
            at(25_000L + ROUTE_CHOICE_DRIVING_CLOSE_MS)

            assertEquals(emptyList<Long>() to listOf(SESSION), beforeTheEnd to closes)
        }

    // The session while the driver chooses: the equator route found first, the parallel roads second and selected,
    // and a third being searched for.
    private fun choosingRoute(): ActiveRoute =
        ActiveRoute(
            session = SESSION,
            route = PARALLEL_ROUTE,
            destination = ROUTE_DESTINATION,
            reference = null,
            candidates =
                listOf(
                    RouteCandidate(EQUATOR_ROUTE, reference = null, computingMs = 500L),
                    RouteCandidate(PARALLEL_ROUTE, reference = null, computingMs = 900L),
                ),
            selected = 1,
            choosing = true,
            finding = true,
        )

    // On the equator route at 0 s, then about 110 m north of it, moving east, a fix a second until the watch decides
    // at 6 s that the vehicle has left the route.
    private fun leaveTheRoute(
        location: MutableStateFlow<Location?>,
        hasSpeed: Boolean = true,
        provider: String = TEST_PROVIDER,
    ) {
        location.value = movingFix(latitude = 0.0, second = 0, hasSpeed = hasSpeed, provider = provider)
        (1..6).forEach { second ->
            location.value = movingFix(OFF_ROUTE_LATITUDE, second, hasSpeed = hasSpeed, provider = provider)
        }
    }

    // On the equator route a quarter of the way along it, 5.5 km before its halfway turn.
    private fun beforeTheTurn(): Location = fakeLocation(latitude = 0.0, longitude = ROUTE_LONGITUDE)

    // About 5.6 m north of the equator route, halfway along it.
    private fun besideTheRoute(): Location = fakeLocation(latitude = 0.00005, longitude = 0.1)

    // [drawn] is at the equator route's halfway point, to a micro-degree.
    private fun assertOnTheLineHalfway(drawn: OnLinePoint?) {
        assertNotNull(drawn)
        assertEquals(0.0, drawn.point.latitude, MICRODEGREE)
        assertEquals(0.1, drawn.point.longitude, MICRODEGREE)
    }

    private fun activeRouteOf(route: Route): ActiveRoute =
        ActiveRoute(SESSION, route, ROUTE_DESTINATION, reference = null)

    // The route's progress runs on the test scheduler, so a test reads it as
    // soon as its subscriber has.
    private fun TestScope.routeViewModel(
        location: Location? = null,
        available: Boolean,
        clearRoute: () -> Unit = {},
        locationFlow: Flow<Location?> = flowOf(location),
        route: Route = EQUATOR_ROUTE,
        activeRouteFlow: Flow<ActiveRoute?> = flowOf(activeRouteOf(route)),
        onLeftRoute: (Long, RouteFix) -> Unit = { _, _ -> },
        onBackOnRoute: (Long) -> Unit = {},
        tripState: TripState = fakeTripState(),
        tripStateFlow: Flow<TripState> = flowOf(tripState),
        selectRouteCandidate: (Long, Int) -> Unit = { _, _ -> },
        closeRouteChoice: (Long) -> Unit = {},
        onGpsFix: (Long) -> Unit = {},
        nowElapsedRealtimeNanos: () -> Long = SystemClock::elapsedRealtimeNanos,
        navigationSettingsFlow: Flow<NavigationSettings> = flowOf(NavigationSettings.Default),
        voice: RecordedVoice = RecordedVoice(),
        speedUnitFlow: Flow<SpeedUnit> = flowOf(SpeedUnit.KILOMETERS_PER_HOUR),
        voiceUnavailableFlow: Flow<Boolean> = flowOf(false),
        setSpokenPrompts: suspend (Boolean) -> Unit = {},
    ): HomeViewModel =
        homeViewModel(
            locationFlow = locationFlow,
            weatherFlow = flowOf(null),
            musicStateFlow = flowOf(MusicCardState.NeedsPermission),
            calendarFlow = flowOf(null),
            tripStateFlow = tripStateFlow,
            activeRouteFlow = activeRouteFlow,
            routingAvailable = flowOf(available),
            clearRoute = clearRoute,
            onLeftRoute = onLeftRoute,
            onBackOnRoute = onBackOnRoute,
            selectRouteCandidate = selectRouteCandidate,
            closeRouteChoice = closeRouteChoice,
            routeDispatcher = UnconfinedTestDispatcher(testScheduler),
            onGpsFix = onGpsFix,
            nowElapsedRealtimeNanos = nowElapsedRealtimeNanos,
            navigationSettingsFlow = navigationSettingsFlow,
            speedUnitFlow = speedUnitFlow,
            voiceUnavailableFlow = voiceUnavailableFlow,
            setSpokenPrompts = setSpokenPrompts,
            // The stage names the prompt: the sentences are the text tests' business.
            turnPromptText = { prompt, _ -> prompt.stage.name },
            openTurnVoice = { voice.opens++ },
            speakTurnPrompt = { text, label -> voice.spoken += text to label },
            closeTurnVoice = { voice.closes++ },
        )

    private companion object {
        // The fix at 0.1° east is halfway along it.
        val EQUATOR_ROUTE = fakeEquatorRoute()

        // The second route on the choice card.
        val PARALLEL_ROUTE = fakeParallelRoadsRoute()

        // EQUATOR_ROUTE with turn data: a left turn at its halfway point.
        val TURNING_ROUTE =
            fakeRoute(
                points = EQUATOR_ROUTE.points,
                distanceMeters = EQUATOR_ROUTE.distanceMeters,
                durationSeconds = EQUATOR_ROUTE.durationSeconds,
                turns = listOf(RouteTurn(pointIndex = 1, kind = TurnKind.LEFT, exitNumber = 0, angleDegrees = -90)),
            )

        // Along the equator, straight on across a road at its halfway point and left about 55 m after it.
        val STRAIGHT_THEN_LEFT_ROUTE =
            fakeRoute(
                points = listOf(
                    RoutePoint(0.0, 0.0),
                    RoutePoint(0.0, 0.1),
                    RoutePoint(0.0, 0.1005),
                    RoutePoint(0.0, 0.2),
                ),
                distanceMeters = EQUATOR_ROUTE.distanceMeters,
                durationSeconds = EQUATOR_ROUTE.durationSeconds,
                turns =
                    listOf(
                        RouteTurn(pointIndex = 1, kind = TurnKind.STRAIGHT, exitNumber = 0, angleDegrees = 0),
                        RouteTurn(pointIndex = 2, kind = TurnKind.LEFT, exitNumber = 0, angleDegrees = -90),
                    ),
            )

        // The session the destination panel opened for the route under test, and where the route goes.
        const val SESSION = 7L
        val ROUTE_DESTINATION = RoutePoint(latitude = 0.0, longitude = 0.2)

        // About 40 m before the turn at the equator route's halfway point.
        const val NEAR_TURN_LONGITUDE = 0.0996403

        // About 110 m north of the equator route.
        const val OFF_ROUTE_LATITUDE = 0.001

        // The precision of an engine route's points.
        const val MICRODEGREE = 1e-6

        // The trip's speed from the positions.
        const val TRIP_SPEED_MS = 12.0

        // Past the trip meter's gap window: a seed the trip meter, and so the route keeper, never takes.
        val STALE_SEED_AGE_NANOS = ((MAX_GAP_SECONDS + 1) * 1_000_000_000).toLong()

        // A GPS fix's own time.
        const val GPS_TIME_MS = TEST_EPOCH_MS
    }
}
