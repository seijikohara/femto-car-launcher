@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.testfixtures

import android.content.ComponentName
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import app.cash.turbine.test
import io.github.seijikohara.femto.data.calendar.CalendarSnapshot
import io.github.seijikohara.femto.data.display.DisplaySettingsStore
import io.github.seijikohara.femto.data.dock.DockSettingsStore
import io.github.seijikohara.femto.data.geocoding.ShortAddress
import io.github.seijikohara.femto.data.infopanel.InfoPanelSnapshot
import io.github.seijikohara.femto.data.location.TripState
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.music.MusicCommand
import io.github.seijikohara.femto.data.places.ReceivedPlaceInbox
import io.github.seijikohara.femto.data.routing.ActiveRoute
import io.github.seijikohara.femto.data.routing.NavigationSettings
import io.github.seijikohara.femto.data.routing.RouteFix
import io.github.seijikohara.femto.data.system.SystemStatus
import io.github.seijikohara.femto.data.update.UpdateSettings
import io.github.seijikohara.femto.data.update.UpdateState
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.home.HomeEvent
import io.github.seijikohara.femto.ui.home.HomeUiState
import io.github.seijikohara.femto.ui.home.HomeViewModel
import io.github.seijikohara.femto.ui.home.MusicPort
import io.github.seijikohara.femto.ui.home.RoutePort
import io.github.seijikohara.femto.ui.home.TurnPrompt
import io.github.seijikohara.femto.ui.home.TurnVoicePort
import io.github.seijikohara.femto.ui.home.UpdatePort
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlin.test.assertEquals

/** An hour into the boot clock, so a fix can be dated before "now". */
internal const val BADGE_NOW = 3_600_000_000_000L

/** A quarter of the way along [fakeEquatorRoute]. */
internal const val ROUTE_LONGITUDE = 0.05

/** The heading and the accuracy of a [movingFix]. */
internal const val EAST = 90f
internal const val FIX_ACCURACY_M = 5f

/** A provider that counts as GPS (anything but the network provider). */
internal const val TEST_PROVIDER = "test"

/**
 * Build a [HomeViewModel] on the sources and callbacks most tests use: every source emits one fake value, the two
 * settings stores are in-memory fakes, and every port field is inert: callbacks do nothing, so no test that leaves
 * them reaches an updater, a player, the rerouter or a speech engine, and the flows show no update, no route and a
 * speaker that can speak. The network reads online, the trip reset does nothing, and received places go to an inbox
 * of the test's own, so a test receives none. Neither the ports nor the view model's wired parameters declare
 * defaults, so this builder holds the only ones. A test passes only what it stages or reads back.
 *
 * [routeDispatcher] defaults to a test dispatcher rather than the view model's Dispatchers.Default. A worker thread
 * of that pool can still be handing a value to Dispatchers.Main when MainDispatcherRule resets it, which the test
 * dispatcher reports as "Dispatchers.Main is used concurrently with setting it" in whichever test is running; so a
 * test's view model follows the route on the test's own thread.
 */
internal fun homeViewModel(
    locationFlow: Flow<Location?> = flowOf(fakeLocation()),
    addressFlow: Flow<ShortAddress?> = flowOf(fakeAddress()),
    weatherFlow: Flow<WeatherSnapshot?> = flowOf(fakeWeatherSnapshot()),
    musicStateFlow: Flow<MusicCardState> = flowOf(MusicCardState.Playing(fakeNowPlaying())),
    calendarFlow: Flow<CalendarSnapshot?> = flowOf(fakeCalendarSnapshot()),
    infoPanelFlow: Flow<InfoPanelSnapshot> = flowOf(InfoPanelSnapshot.Empty),
    systemStatusFlow: Flow<SystemStatus> = flowOf(fakeSystemStatus()),
    tripStateFlow: Flow<TripState> = flowOf(fakeTripState()),
    locationGranted: () -> Boolean = { true },
    displayStore: DisplaySettingsStore = FakeDisplaySettingsStore(),
    dockStore: DockSettingsStore = FakeDockSettingsStore(),
    onlineFlow: Flow<Boolean> = flowOf(true),
    updateStateFlow: Flow<UpdateState> = flowOf(UpdateState.Disabled),
    updateSettingsFlow: Flow<UpdateSettings> = flowOf(UpdateSettings.Default),
    recordUpdatePrompted: suspend (Int) -> Unit = {},
    nowElapsedRealtimeNanos: () -> Long = SystemClock::elapsedRealtimeNanos,
    sendMusicCommand: (MusicCommand) -> Unit = {},
    resumeLastMusicSession: () -> Unit = {},
    resumeLastPlayed: suspend (packageName: String) -> Boolean = { false },
    resetTrip: () -> Unit = {},
    resolveMusicSourceComponent: (String) -> ComponentName? = { null },
    spectrumEnabledFlow: Flow<Boolean> = flowOf(false),
    spectrumBandsFor: (Flow<Boolean>) -> Flow<FloatArray?> = { flowOf(null) },
    activeRouteFlow: Flow<ActiveRoute?> = flowOf(null),
    routingAvailable: Flow<Boolean> = flowOf(false),
    clearRoute: () -> Unit = {},
    onLeftRoute: (session: Long, fix: RouteFix) -> Unit = { _, _ -> },
    onBackOnRoute: (session: Long) -> Unit = {},
    selectRouteCandidate: (session: Long, index: Int) -> Unit = { _, _ -> },
    closeRouteChoice: (session: Long) -> Unit = {},
    routeDispatcher: CoroutineDispatcher = UnconfinedTestDispatcher(),
    onGpsFix: (timeEpochMs: Long) -> Unit = {},
    receivedPlaces: ReceivedPlaceInbox = ReceivedPlaceInbox(),
    navigationSettingsFlow: Flow<NavigationSettings> = flowOf(NavigationSettings.Default),
    speedUnitFlow: Flow<SpeedUnit> = flowOf(SpeedUnit.KILOMETERS_PER_HOUR),
    turnPromptText: (TurnPrompt, SpeedUnit) -> String = { _, _ -> "" },
    openTurnVoice: () -> Unit = {},
    speakTurnPrompt: (text: String, label: String) -> Unit = { _, _ -> },
    closeTurnVoice: () -> Unit = {},
    voiceUnavailableFlow: Flow<Boolean> = flowOf(false),
    setSpokenPrompts: suspend (Boolean) -> Unit = {},
): HomeViewModel =
    HomeViewModel(
        locationFlow = locationFlow,
        addressFlow = addressFlow,
        weatherFlow = weatherFlow,
        musicStateFlow = musicStateFlow,
        calendarFlow = calendarFlow,
        infoPanelFlow = infoPanelFlow,
        systemStatusFlow = systemStatusFlow,
        tripStateFlow = tripStateFlow,
        locationGranted = locationGranted,
        displayStore = displayStore,
        dockStore = dockStore,
        onlineFlow = onlineFlow,
        updatePort =
            UpdatePort(
                state = updateStateFlow,
                settings = updateSettingsFlow,
                record = recordUpdatePrompted,
            ),
        nowElapsedRealtimeNanos = nowElapsedRealtimeNanos,
        musicPort =
            MusicPort(
                send = sendMusicCommand,
                resumeLastSession = resumeLastMusicSession,
                resumeLastPlayed = resumeLastPlayed,
                resolveSource = resolveMusicSourceComponent,
                spectrumEnabled = spectrumEnabledFlow,
                spectrumBandsFor = spectrumBandsFor,
            ),
        resetTrip = resetTrip,
        routePort =
            RoutePort(
                active = activeRouteFlow,
                available = routingAvailable,
                clear = clearRoute,
                onLeftRoute = onLeftRoute,
                onBackOnRoute = onBackOnRoute,
                select = selectRouteCandidate,
                closeChoice = closeRouteChoice,
                onGpsFix = onGpsFix,
                navigationSettings = navigationSettingsFlow,
                setSpokenPrompts = setSpokenPrompts,
                voiceUnavailable = voiceUnavailableFlow,
            ),
        routeDispatcher = routeDispatcher,
        receivedPlaces = receivedPlaces,
        turnVoicePort =
            TurnVoicePort(
                text = turnPromptText,
                open = openTurnVoice,
                speak = speakTurnPrompt,
                close = closeTurnVoice,
                speedUnit = speedUnitFlow,
            ),
    )

/**
 * Subscribe to [viewModel]'s dashboard state for the rest of the test, on the test scheduler, so the state reads
 * current as soon as a source emits. Cancel the returned job to take the dashboard off screen.
 */
internal fun TestScope.collectUiState(viewModel: HomeViewModel): Job =
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

/** What the dashboard asked of the voice: the engine openings and closings, and each prompt with its label. */
internal class RecordedVoice {
    var opens = 0
    var closes = 0
    val spoken = mutableListOf<Pair<String, String>>()
}

/** The boot clock, read off the virtual one, so each fix is judged live. */
internal fun TestScope.virtualNowNanos(): Long = BADGE_NOW + currentTime * 1_000_000

/** A GPS receiver fixing once a second on the virtual clock, silent in the [silentSeconds] since the test started. */
internal fun TestScope.liveGpsFixes(silentSeconds: LongRange = LongRange.EMPTY): Flow<Location?> =
    flow {
        while (true) {
            if (currentTime / 1_000 !in silentSeconds) {
                emit(
                    fakeLocation(provider = LocationManager.GPS_PROVIDER, elapsedRealtimeNanos = virtualNowNanos()),
                )
            }
            delay(1_000)
        }
    }

/** A fix at [latitude] and [longitude], [second] seconds into the boot clock, at 10 m/s heading east. */
internal fun movingFix(
    latitude: Double,
    second: Int,
    longitude: Double = ROUTE_LONGITUDE,
    hasSpeed: Boolean = true,
    provider: String = TEST_PROVIDER,
): Location =
    fakeLocation(
        latitude = latitude,
        longitude = longitude,
        speedMps = 10f,
        elapsedRealtimeNanos = second * 1_000_000_000L,
        hasSpeed = hasSpeed,
        bearingDeg = EAST,
        accuracyM = FIX_ACCURACY_M,
        provider = provider,
    )

/** Build a [HomeViewModel] whose sources never emit, for a test that drives an action and reads what it did. */
internal fun stubViewModel(
    sendMusicCommand: (MusicCommand) -> Unit = {},
    resumeLastMusicSession: () -> Unit = {},
    resetTrip: () -> Unit = {},
    resolveMusicSourceComponent: (String) -> ComponentName? = { null },
    receivedPlaces: ReceivedPlaceInbox = ReceivedPlaceInbox(),
    displayStore: DisplaySettingsStore = FakeDisplaySettingsStore(),
    dockStore: DockSettingsStore = FakeDockSettingsStore(),
): HomeViewModel =
    homeViewModel(
        locationFlow = emptyFlow(),
        addressFlow = emptyFlow(),
        weatherFlow = emptyFlow(),
        musicStateFlow = emptyFlow(),
        calendarFlow = emptyFlow(),
        systemStatusFlow = emptyFlow(),
        tripStateFlow = emptyFlow(),
        displayStore = displayStore,
        dockStore = dockStore,
        sendMusicCommand = sendMusicCommand,
        resumeLastMusicSession = resumeLastMusicSession,
        resetTrip = resetTrip,
        resolveMusicSourceComponent = resolveMusicSourceComponent,
        receivedPlaces = receivedPlaces,
    )

/** Assert that [action] makes the view model emit [expected] as its next event. */
internal suspend fun HomeViewModel.assertEvent(
    action: HomeAction,
    expected: HomeEvent,
) {
    events.test {
        onAction(action)
        assertEquals(expected, awaitItem())
        cancelAndIgnoreRemainingEvents()
    }
}

// Subscribes (WhileUiSubscribed runs the combine only while collected) and
// returns the state once every source has emitted. The clock stays put: a
// parked verdict ages out after LOCATION_STALE_THRESHOLD_MS without a new
// fix, and these sources emit one fix each.
internal fun TestScope.settledState(viewModel: HomeViewModel): HomeUiState {
    backgroundScope.launch { viewModel.uiState.collect { } }
    runCurrent()
    return viewModel.uiState.value
}

// Runs the virtual clock to [timeMs] since the test started.
internal fun TestScope.at(timeMs: Long) {
    advanceTimeBy(timeMs - currentTime)
    runCurrent()
}

internal fun liveGpsFix(): Location =
    fakeLocation(provider = LocationManager.GPS_PROVIDER, elapsedRealtimeNanos = BADGE_NOW)
