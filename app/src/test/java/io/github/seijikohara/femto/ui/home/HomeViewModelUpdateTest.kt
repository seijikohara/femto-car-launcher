@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.ui.home

import android.location.Location
import app.cash.turbine.test
import io.github.seijikohara.femto.data.common.UI_SUBSCRIPTION_GRACE_MS
import io.github.seijikohara.femto.data.location.MIN_MOVING_SPEED_MS
import io.github.seijikohara.femto.data.location.TripState
import io.github.seijikohara.femto.data.update.UpdateFailure
import io.github.seijikohara.femto.data.update.UpdateManifest
import io.github.seijikohara.femto.data.update.UpdateSettings
import io.github.seijikohara.femto.data.update.UpdateState
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.testfixtures.BADGE_NOW
import io.github.seijikohara.femto.testfixtures.FakeUpdateSettingsStore
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.at
import io.github.seijikohara.femto.testfixtures.fakeTripState
import io.github.seijikohara.femto.testfixtures.fakeUpdateManifest
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.testfixtures.homeViewModel
import io.github.seijikohara.femto.testfixtures.liveGpsFix
import io.github.seijikohara.femto.testfixtures.liveGpsFixes
import io.github.seijikohara.femto.testfixtures.settledState
import io.github.seijikohara.femto.testfixtures.virtualNowNanos
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The dock's update dot and the update prompt, offered through [DashboardUpdateOffer]. */
@RunWith(RobolectricTestRunner::class)
class HomeViewModelUpdateTest {
    @get:Rule
    val mainRule = MainDispatcherRule(UnconfinedTestDispatcher())

    @Test
    fun `the update badge shows for an update on offer while a live GPS fix shows the vehicle parked`() =
        runTest {
            val state = settledState(badgeViewModel(update = UpdateState.Available(UPDATE)))
            assertTrue(state.updateBadge)
        }

    @Test
    fun `the update badge stays hidden on a stale GPS fix`() =
        runTest {
            // The cached seed a subscription starts with: the trip speed reads zero
            // until live fixes set it, so the seed alone must not count as parked.
            val seed = liveGpsFix().apply { elapsedRealtimeNanos = BADGE_NOW - STALE_FIX_AGE_NANOS }
            val state = settledState(badgeViewModel(update = UpdateState.Available(UPDATE), location = seed))
            assertFalse(state.updateBadge)
        }

    @Test
    fun `the update badge stays hidden without a fix`() =
        runTest {
            // Before the first fix of a drive the trip speed reads zero, so a
            // stationary trip state alone must not count as parked.
            val state = settledState(badgeViewModel(update = UpdateState.Available(UPDATE), location = null))
            assertFalse(state.updateBadge)
        }

    @Test
    fun `the update badge stays hidden while a fix shows the vehicle moving`() =
        runTest {
            val moving = fakeTripState(currentSpeedMs = MIN_MOVING_SPEED_MS + 10.0)
            val state = settledState(badgeViewModel(update = UpdateState.Available(UPDATE), tripState = moving))
            assertFalse(state.updateBadge)
        }

    @Test
    fun `the update badge stays hidden for a skipped build`() =
        runTest {
            val skipped = UpdateSettings.Default.copy(skippedVersionCode = UPDATE.versionCode)
            val state = settledState(badgeViewModel(update = UpdateState.Available(UPDATE), settings = skipped))
            assertFalse(state.updateBadge)
        }

    @Test
    fun `the update badge shows for a build newer than the skipped one`() =
        runTest {
            val skipped = UpdateSettings.Default.copy(skippedVersionCode = UPDATE.versionCode - 1)
            val state = settledState(badgeViewModel(update = UpdateState.Available(UPDATE), settings = skipped))
            assertTrue(state.updateBadge)
        }

    @Test
    fun `the update prompt never asks about a skipped build`() =
        runTest {
            val store = FakeUpdateSettingsStore(UpdateSettings.Default.copy(skippedVersionCode = UPDATE.versionCode))
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE), store = store)
            assertNull(promptAfterDwell(viewModel))
        }

    @Test
    fun `the update badge stays hidden when the build is up to date`() =
        runTest {
            assertFalse(settledState(badgeViewModel(update = UpdateState.UpToDate)).updateBadge)
        }

    @Test
    fun `the update badge stays up once the update is downloaded and verified`() =
        runTest {
            val state = settledState(badgeViewModel(update = UpdateState.Ready(UPDATE, File("update.apk"))))
            assertTrue(state.updateBadge)
        }

    @Test
    fun `the update badge hides once a failure lost the offer`() =
        runTest {
            val lost = UpdateState.Failed(UpdateFailure.INSTALL_CONFLICT, manifest = null)
            assertFalse(settledState(badgeViewModel(update = lost)).updateBadge)
        }

    @Test
    fun `a failing updater costs only the badge`() =
        runTest {
            val weather = fakeWeatherSnapshot()
            val viewModel =
                homeViewModel(
                    weatherFlow = flowOf(weather),
                    updateStateFlow = flow { throw IllegalStateException("updater broke") },
                )
            val state = settledState(viewModel)
            assertFalse(state.updateBadge)
            assertEquals(weather, state.weather)
        }

    @Test
    fun `an updater that has not resolved yet holds nothing back`() =
        runTest {
            // The updater resolves off the main thread when first collected; until
            // it speaks, the badge slot's seed must keep the dashboard flowing.
            val weather = fakeWeatherSnapshot()
            val viewModel =
                homeViewModel(
                    weatherFlow = flowOf(weather),
                    updateStateFlow = flow { awaitCancellation() },
                )
            val state = settledState(viewModel)
            assertEquals(weather, state.weather)
            assertFalse(state.updateBadge)
        }

    // --- Update prompt -----------------------------------------------------------
    //
    // The prompt waits for UPDATE_PROMPT_PARKED_DWELL_MS of unbroken PARKED, so
    // these run on virtual time with a receiver fixing once a second (see
    // promptViewModel) and judge the prompt only once the dwell is over:
    // otherwise a test for any other gate would pass on the dwell alone.

    @Test
    fun `the update prompt asks about an available update once the vehicle has been parked for the dwell`() =
        runTest {
            assertEquals(UPDATE, promptAfterDwell(promptViewModel(update = UpdateState.Available(UPDATE))))
        }

    @Test
    fun `the update prompt waits out a stop a second shorter than the dwell`() =
        runTest {
            // Most traffic-light stops are shorter than the dwell.
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE))
            watch(viewModel)

            at(UPDATE_PROMPT_PARKED_DWELL_MS - 1_000)

            assertNull(viewModel.updatePrompt.value)
        }

    @Test
    fun `the dot shows at once while the prompt waits for the dwell`() =
        runTest {
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE))
            watch(viewModel)
            runCurrent()

            assertTrue(viewModel.uiState.value.updateBadge)
            assertNull(viewModel.updatePrompt.value)
        }

    @Test
    fun `a MOVING reading 30 s into the dwell starts the count over`() =
        runTest {
            val trip = MutableStateFlow(fakeTripState(currentSpeedMs = 0.0))
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE), tripState = trip)
            watch(viewModel)

            at(30_000)
            trip.value = fakeTripState(currentSpeedMs = MIN_MOVING_SPEED_MS + 10.0)
            at(31_000)
            trip.value = fakeTripState(currentSpeedMs = 0.0)
            at(UPDATE_PROMPT_PARKED_DWELL_MS)
            assertNull(viewModel.updatePrompt.value)

            at(31_000 + UPDATE_PROMPT_PARKED_DWELL_MS)
            assertEquals(UPDATE, viewModel.updatePrompt.value)
        }

    @Test
    fun `an UNKNOWN reading 30 s into the dwell starts the count over`() =
        runTest {
            // The receiver goes quiet after its fix at 20 s, so the parked verdict
            // ages out to UNKNOWN at 30 s; fixes resume at 31 s.
            val fixes = liveGpsFixes(silentSeconds = 21L..30L)
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE), fixes = fixes)
            watch(viewModel)

            at(UPDATE_PROMPT_PARKED_DWELL_MS)
            assertNull(viewModel.updatePrompt.value)

            at(31_000 + UPDATE_PROMPT_PARKED_DWELL_MS)
            assertEquals(UPDATE, viewModel.updatePrompt.value)
        }

    @Test
    fun `a prompt left on screen never comes back stale when the dashboard returns`() =
        runTest {
            // Weather that answers the first subscription only, the way a forecast
            // can take seconds after a drive: the dashboard's combined state waits
            // on it, so a prompt held there would show whatever it last was.
            var weatherSubscriptions = 0
            val weather =
                flow {
                    if (weatherSubscriptions++ == 0) emit(fakeWeatherSnapshot())
                    awaitCancellation()
                }
            val trip = MutableStateFlow(fakeTripState(currentSpeedMs = 0.0))
            val viewModel =
                promptViewModel(update = UpdateState.Available(UPDATE), tripState = trip, weather = weather)
            val onScreen = watch(viewModel)
            at(UPDATE_PROMPT_PARKED_DWELL_MS)
            assertEquals(UPDATE, viewModel.updatePrompt.value)

            // Another app takes the screen for longer than the subscription grace,
            // and the vehicle moves off meanwhile.
            onScreen.cancel()
            at(currentTime + UI_SUBSCRIPTION_GRACE_MS + 1_000)
            trip.value = fakeTripState(currentSpeedMs = MIN_MOVING_SPEED_MS + 10.0)
            watch(viewModel)
            runCurrent()

            assertNull(viewModel.updatePrompt.value)
        }

    @Test
    fun `a prompt left on screen is gone when the dashboard returns a second later, before any new fix`() =
        runTest {
            // The receiver goes quiet once the dashboard leaves at 60 s: the
            // vehicle can move off with no fix yet to say so.
            val fixes = liveGpsFixes(silentSeconds = 61L..Long.MAX_VALUE)
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE), fixes = fixes)
            val onScreen = watch(viewModel)
            at(UPDATE_PROMPT_PARKED_DWELL_MS)
            assertEquals(UPDATE, viewModel.updatePrompt.value)

            onScreen.cancel()
            at(UPDATE_PROMPT_PARKED_DWELL_MS + 1_000)
            watch(viewModel)
            runCurrent()

            assertNull(viewModel.updatePrompt.value)
        }

    @Test
    fun `the update prompt asks about a verified download too`() =
        runTest {
            val ready = UpdateState.Ready(UPDATE, File("update.apk"))
            assertEquals(UPDATE, promptAfterDwell(promptViewModel(update = ready)))
        }

    @Test
    fun `the update prompt leaves an update under way, a failed one and none at all to Settings`() =
        runTest {
            listOf(
                UpdateState.Downloading(UPDATE, fraction = 0.5f),
                UpdateState.Installing(UPDATE, sessionId = 7),
                UpdateState.Failed(UpdateFailure.NETWORK, UPDATE),
                UpdateState.UpToDate,
            ).forEach { state ->
                assertNull(promptAfterDwell(promptViewModel(update = state)), "prompt for $state")
            }
        }

    @Test
    fun `the update prompt waits while a fix shows the vehicle moving`() =
        runTest {
            val moving = fakeTripState(currentSpeedMs = MIN_MOVING_SPEED_MS + 10.0)
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE), tripState = flowOf(moving))
            assertNull(promptAfterDwell(viewModel))
        }

    @Test
    fun `the update prompt waits without a fix`() =
        runTest {
            // Fail-closed, like the dock's dot: no fix never counts as parked.
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE), fixes = flowOf(null))
            assertNull(promptAfterDwell(viewModel))
        }

    @Test
    fun `the update prompt waits on a stale GPS fix`() =
        runTest {
            val seed = liveGpsFix().apply { elapsedRealtimeNanos = BADGE_NOW - STALE_FIX_AGE_NANOS }
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE), fixes = flowOf(seed))
            assertNull(promptAfterDwell(viewModel))
        }

    @Test
    fun `a recorded version, asked about before or shown in Settings, is not asked about again`() =
        runTest {
            val store = FakeUpdateSettingsStore(UpdateSettings.Default.copy(promptedVersionCode = UPDATE.versionCode))
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE), store = store)
            assertNull(promptAfterDwell(viewModel))
        }

    @Test
    fun `a build newer than the recorded one is asked about`() =
        runTest {
            val store =
                FakeUpdateSettingsStore(UpdateSettings.Default.copy(promptedVersionCode = UPDATE.versionCode - 1))
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE), store = store)
            assertEquals(UPDATE, promptAfterDwell(viewModel))
        }

    @Test
    fun `Later records the version, closes the prompt and keeps the dot`() =
        runTest {
            val store = FakeUpdateSettingsStore()
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE), store = store)
            promptAfterDwell(viewModel)

            viewModel.onAction(HomeAction.UpdateLater(UPDATE.versionCode))
            runCurrent()

            assertEquals(UPDATE.versionCode, store.current.promptedVersionCode)
            assertNull(viewModel.updatePrompt.value)
            assertTrue(viewModel.uiState.value.updateBadge)
        }

    @Test
    fun `a failing update store fails open and still asks`() =
        runTest {
            // A broken store may ask again after a restart; within the process,
            // the answers kept in memory still hold.
            val broken = flow<UpdateSettings> { throw IllegalStateException("update store broke") }
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE), settings = broken)
            assertEquals(UPDATE, promptAfterDwell(viewModel))
        }

    @Test
    fun `an answer closes the prompt even when the store loses its record`() =
        runTest {
            // A full or damaged disk must not leave a dialog that no answer closes.
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE), record = {})
            promptAfterDwell(viewModel)

            viewModel.onAction(HomeAction.UpdateLater(UPDATE.versionCode))
            runCurrent()

            assertNull(viewModel.updatePrompt.value)
        }

    @Test
    fun `Update records the version and opens Settings to start the one-tap update`() =
        runTest {
            val store = FakeUpdateSettingsStore()
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE), store = store)
            viewModel.events.test {
                viewModel.onAction(HomeAction.UpdateNow(UPDATE.versionCode))
                assertEquals(HomeEvent.OpenInAppSettings(startUpdate = true), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
            runCurrent()

            assertEquals(UPDATE.versionCode, store.current.promptedVersionCode)
        }

    @Test
    fun `the prompt closes unrecorded once the vehicle moves, and asks again after the next full dwell`() =
        runTest {
            val store = FakeUpdateSettingsStore()
            val trip = MutableStateFlow(fakeTripState(currentSpeedMs = 0.0))
            val viewModel = promptViewModel(update = UpdateState.Available(UPDATE), store = store, tripState = trip)
            assertEquals(UPDATE, promptAfterDwell(viewModel))

            trip.value = fakeTripState(currentSpeedMs = MIN_MOVING_SPEED_MS + 10.0)
            runCurrent()
            assertNull(viewModel.updatePrompt.value)
            assertNull(store.current.promptedVersionCode)

            trip.value = fakeTripState(currentSpeedMs = 0.0)
            runCurrent()
            assertNull(viewModel.updatePrompt.value)
            at(currentTime + UPDATE_PROMPT_PARKED_DWELL_MS)
            assertEquals(UPDATE, viewModel.updatePrompt.value)
        }

    // Every source emits, so the combine settles. The motion inputs default to
    // parked with a live GPS fix, so each test moves exactly one badge input.
    // The clock is pinned: Robolectric's boot clock starts at zero.
    private fun badgeViewModel(
        update: UpdateState,
        location: Location? = liveGpsFix(),
        tripState: TripState = fakeTripState(currentSpeedMs = 0.0),
        settings: UpdateSettings = UpdateSettings.Default,
    ): HomeViewModel =
        homeViewModel(
            locationFlow = flowOf(location),
            tripStateFlow = flowOf(tripState),
            updateStateFlow = flowOf(update),
            updateSettingsFlow = flowOf(settings),
            nowElapsedRealtimeNanos = { BADGE_NOW },
        )

    // Subscribes the way the dashboard does, to its combined state and to the
    // update prompt; cancel the job to take the dashboard off screen.
    private fun TestScope.watch(viewModel: HomeViewModel): Job =
        backgroundScope.launch {
            launch { viewModel.uiState.collect { } }
            launch { viewModel.updatePrompt.collect { } }
        }

    // Watches, lets a full dwell pass on the virtual clock, and returns the
    // prompt then.
    private fun TestScope.promptAfterDwell(viewModel: HomeViewModel): UpdateManifest? {
        watch(viewModel)
        runCurrent()
        advanceTimeBy(UPDATE_PROMPT_PARKED_DWELL_MS)
        runCurrent()
        return viewModel.updatePrompt.value
    }

    // badgeViewModel's sources, plus the updater's own store (the record the
    // prompt reads and its answers write), on the virtual clock: [fixes]
    // defaults to a receiver fixing once a second, since a single fix ages out
    // long before the dwell ends.
    private fun TestScope.promptViewModel(
        update: UpdateState,
        fixes: Flow<Location?> = liveGpsFixes(),
        tripState: Flow<TripState> = flowOf(fakeTripState(currentSpeedMs = 0.0)),
        weather: Flow<WeatherSnapshot?> = flowOf(fakeWeatherSnapshot()),
        store: FakeUpdateSettingsStore = FakeUpdateSettingsStore(),
        settings: Flow<UpdateSettings> = store.settings,
        record: suspend (Int) -> Unit = store::recordPrompted,
    ): HomeViewModel =
        homeViewModel(
            locationFlow = fixes,
            weatherFlow = weather,
            tripStateFlow = tripState,
            updateStateFlow = flowOf(update),
            updateSettingsFlow = settings,
            recordUpdatePrompted = record,
            nowElapsedRealtimeNanos = { virtualNowNanos() },
        )

    private companion object {
        val UPDATE = fakeUpdateManifest(versionCode = 26092501)

        // A minute old: a cached seed from before this subscription.
        const val STALE_FIX_AGE_NANOS = 60_000_000_000L
    }
}
