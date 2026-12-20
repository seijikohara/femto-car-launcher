@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.ui.home

import android.content.ComponentName
import android.content.Intent
import android.location.Location
import app.cash.turbine.test
import io.github.seijikohara.femto.data.infopanel.InfoPanelSnapshot
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.music.MusicCommand
import io.github.seijikohara.femto.data.music.SPECTRUM_BAND_COUNT
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.ReceivedPlace
import io.github.seijikohara.femto.data.places.ReceivedPlaceInbox
import io.github.seijikohara.femto.testfixtures.FAKE_MUSIC_PACKAGE
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.assertEvent
import io.github.seijikohara.femto.testfixtures.fakeAddress
import io.github.seijikohara.femto.testfixtures.fakeCalendarSnapshot
import io.github.seijikohara.femto.testfixtures.fakeLocation
import io.github.seijikohara.femto.testfixtures.fakeNowPlaying
import io.github.seijikohara.femto.testfixtures.fakeSystemStatus
import io.github.seijikohara.femto.testfixtures.fakeTripState
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.testfixtures.homeViewModel
import io.github.seijikohara.femto.testfixtures.stubViewModel
import io.github.seijikohara.femto.ui.home.components.sampleInfoSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class HomeViewModelTest {
    @get:Rule
    val mainRule = MainDispatcherRule(UnconfinedTestDispatcher())

    // The view model follows a route on Dispatchers.Default unless it is given another dispatcher, and a worker thread
    // of that pool races mainRule's reset (see homeViewModel, which passes a test dispatcher). A view model a test
    // builds without one would bring the worker thread back, and fail a test only once in a long while. Every test
    // file is read, so a direct construction anywhere, homeViewModel's own included, must pass a
    // route dispatcher; finding none at all fails too, so a moved fixture cannot leave the guard checking nothing.
    @Test
    fun `every view model in this file follows the route on a test dispatcher`() {
        val sources =
            listOf("src/test/java", "src/sharedTest/java")
                .flatMap { root -> File(root).walk().filter { it.extension == "kt" }.toList() }
                .associate { it.path to it.readText() }
        // A construction runs from its opening line to the closing parenthesis at that line's indent.
        val construction = Regex("""(?m)^( *)(?:\S.*)?\bHomeViewModel\(\n[\s\S]*?^\1\)""")
        val routeDispatcher = Regex("""\brouteDispatcher\s=\s""")

        val constructions =
            sources
                .mapValues { (_, source) -> Regex("""\bHomeViewModel\(\n""").findAll(source).count() }
                .filterValues { it > 0 }
        assertTrue(constructions.isNotEmpty(), "no HomeViewModel construction found")
        assertEquals(
            constructions,
            sources
                .mapValues { (_, source) -> construction.findAll(source).count { routeDispatcher in it.value } }
                .filterValues { it > 0 },
        )
    }

    @Test
    fun `combines all flows into one HomeUiState`() =
        runTest {
            // Each source carries a distinct, identity-checkable value so the
            // assertions below pin every field to its own flow. A future reorder
            // of the two-stage combine (or its CoreSignals holder) that swaps two
            // same-typed slots is caught here rather than slipping through.
            val location = fakeLocation()
            val address = fakeAddress()
            val weather = fakeWeatherSnapshot()
            val musicState = MusicCardState.Playing(fakeNowPlaying())
            val calendar = fakeCalendarSnapshot()
            val systemStatus = fakeSystemStatus()
            val tripState = fakeTripState()
            val info = sampleInfoSnapshot()
            val viewModel =
                homeViewModel(
                    locationFlow = flowOf(location),
                    addressFlow = flowOf(address),
                    weatherFlow = flowOf(weather),
                    musicStateFlow = flowOf(musicState),
                    calendarFlow = flowOf(calendar),
                    infoPanelFlow = flowOf(info),
                    systemStatusFlow = flowOf(systemStatus),
                    tripStateFlow = flowOf(tripState),
                )
            viewModel.uiState.test {
                val state = awaitItem()
                assertEquals(location, state.location)
                assertEquals(address, state.address)
                assertEquals(weather, state.weather)
                assertEquals(musicState, state.musicState)
                assertEquals(calendar, state.calendar)
                assertEquals(systemStatus, state.systemStatus)
                assertEquals(tripState, state.tripState)
                assertEquals(info, state.info)
                cancelAndIgnoreRemainingEvents()
            }
        }

    // The map's reconnect must not wait for the rest of the dashboard: held back
    // until every source emits again after a return, it reaches the map after
    // the page the return reload built, which then reloads a second time.
    @Test
    fun `the online reading reaches the map while another dashboard source has not emitted`() =
        runTest {
            val viewModel =
                homeViewModel(
                    // A source still loading, like a slow calendar query.
                    calendarFlow = flow { awaitCancellation() },
                    onlineFlow = flowOf(false),
                )
            backgroundScope.launch { viewModel.uiState.collect {} }
            backgroundScope.launch { viewModel.online.collect {} }
            runCurrent()
            assertEquals(HomeUiState.Initial, viewModel.uiState.value, "the dashboard state still waits")
            assertFalse(viewModel.online.value)
        }

    // A cold start draws the dashboard before its sources speak; a grant prompt
    // there would ask a user who granted everything.
    @Test
    fun `before the sources speak the location and the music are not known yet`() =
        runTest {
            val viewModel =
                homeViewModel(
                    locationFlow = flow { awaitCancellation() },
                    musicStateFlow = flow { awaitCancellation() },
                )
            backgroundScope.launch { viewModel.uiState.collect {} }
            runCurrent()
            assertEquals(
                LocationReading.Pending to MusicCardState.Pending,
                viewModel.uiState.value.let { it.locationReading to it.musicState },
            )
        }

    // The location source sends no fix both without the grant and before the
    // first fix; only the first may show the map's grant prompt.
    @Test
    fun `no fix with location granted is searching, not a missing grant`() =
        runTest {
            assertEquals(
                listOf(LocationReading.Searching, LocationReading.NoPermission),
                listOf(true, false).map { granted -> settledLocation(flowOf(null), granted) },
            )
        }

    // A failed source never speaks again: its slot must leave "not known yet"
    // for a fixed fallback, the grant prompt only when the grant is missing.
    @Test
    fun `a throwing location source falls back by the grant, never to pending`() =
        runTest {
            val broken = flow<Location?> { throw SecurityException("location source broke") }
            assertEquals(
                listOf(LocationReading.Searching, LocationReading.NoPermission),
                listOf(true, false).map { granted -> settledLocation(broken, granted) },
            )
        }

    @Test
    fun `a throwing music source falls back to no access, never to pending`() =
        runTest {
            val viewModel = homeViewModel(musicStateFlow = flow { throw SecurityException("music source broke") })
            backgroundScope.launch { viewModel.uiState.collect {} }
            runCurrent()
            assertEquals(MusicCardState.NeedsPermission, viewModel.uiState.value.musicState)
        }

    @Test
    fun `a throwing info panel source leaves the card empty and the rest of the dashboard running`() =
        runTest {
            val calendar = fakeCalendarSnapshot()
            val viewModel =
                homeViewModel(
                    calendarFlow = flowOf(calendar),
                    infoPanelFlow = flow { throw IllegalStateException("info panel broke") },
                )
            backgroundScope.launch { viewModel.uiState.collect {} }
            runCurrent()
            assertEquals(InfoPanelSnapshot.Empty, viewModel.uiState.value.info)
            assertEquals(calendar, viewModel.uiState.value.calendar)
        }

    // The location reading the dashboard settles on for [locationFlow], with location [granted] or not.
    private fun TestScope.settledLocation(
        locationFlow: Flow<Location?>,
        granted: Boolean,
    ): LocationReading {
        val viewModel = homeViewModel(locationFlow = locationFlow, locationGranted = { granted })
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        return viewModel.uiState.value.locationReading
    }

    @Test
    fun `a throwing source degrades only its own slot and never crashes the combine`() =
        runTest {
            // catchAsDefault must isolate a broken repository: a SecurityException
            // (e.g. a permission revoked between check and register) in one source
            // would otherwise cancel the shared combine and kill the HOME process.
            val weather = fakeWeatherSnapshot()
            val viewModel =
                homeViewModel(
                    weatherFlow = flowOf(weather),
                    systemStatusFlow = flow { throw SecurityException("system status source broke") },
                )
            viewModel.uiState.test {
                val state = awaitItem()
                // The broken system-status source holds its neutral Initial value...
                assertEquals(HomeUiState.Initial.systemStatus, state.systemStatus)
                // ...while every other card still shows its real value.
                assertEquals(weather, state.weather)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a source that fails after emitting falls back to its neutral value`() =
        runTest {
            // Documents the no-retry / no-hold-last-good policy: once a source that
            // had been working throws, its card resets to the neutral default and
            // stays there (until the process restarts), rather than freezing on the
            // last good value.
            val systemStatus = fakeSystemStatus()
            val viewModel =
                homeViewModel(
                    systemStatusFlow =
                        flow {
                            emit(systemStatus)
                            throw IllegalStateException("system status source broke after emitting")
                        },
                )
            viewModel.uiState.test {
                val state = awaitItem()
                assertNotEquals(systemStatus, state.systemStatus)
                assertEquals(HomeUiState.Initial.systemStatus, state.systemStatus)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onAction OpenAppDrawer emits no event (handled at the dashboard overlay layer)`() =
        runTest {
            val viewModel = stubViewModel()
            viewModel.events.test {
                viewModel.onAction(HomeAction.OpenAppDrawer)
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onAction OpenMaps emits LaunchGeo at the latest location when present`() =
        runTest {
            val location = fakeLocation()
            val viewModel = homeViewModel(locationFlow = flowOf(location))
            // uiState uses WhileSubscribed, so collect it first to make the
            // StateFlow value live before onAction reads uiState.value.location.
            viewModel.uiState.test {
                assertNotNull(awaitItem().location)
                viewModel.events.test {
                    viewModel.onAction(HomeAction.OpenMaps)
                    assertEquals(
                        HomeEvent.LaunchGeo(location.latitude, location.longitude),
                        awaitItem(),
                    )
                    cancelAndIgnoreRemainingEvents()
                }
                cancelAndIgnoreRemainingEvents()
            }
        }

    // The dashboard of a recreated activity (a rotation, or one the system
    // finished while the launcher was away) reads the same process inbox: once
    // the panel has taken the place, it must find nothing to open again.
    @Test
    fun `a received place reaches the dashboard once and not after a recreation`() {
        val inbox = ReceivedPlaceInbox()
        val place = ReceivedPlace.Found(PlaceTarget.Query("Matsuyama Castle"))
        inbox.offer(place)
        val first = stubViewModel(receivedPlaces = inbox)
        assertEquals(place, first.receivedPlace.value)

        first.onAction(HomeAction.ReceivedPlaceHandled(place))

        assertNull(stubViewModel(receivedPlaces = inbox).receivedPlace.value)
    }

    @Test
    fun `onAction LaunchMusicSource emits LaunchComponent for the resolved package`() =
        runTest {
            val component = ComponentName(FAKE_MUSIC_PACKAGE, "$FAKE_MUSIC_PACKAGE.MainActivity")
            stubViewModel(resolveMusicSourceComponent = { pkg -> component.takeIf { pkg == FAKE_MUSIC_PACKAGE } })
                .assertEvent(
                    action = HomeAction.LaunchMusicSource(FAKE_MUSIC_PACKAGE),
                    expected = HomeEvent.LaunchComponent(component),
                )
        }

    @Test
    fun `onAction LaunchMusicSource emits no event when the package has no launcher activity`() =
        runTest {
            val viewModel = stubViewModel(resolveMusicSourceComponent = { null })
            viewModel.events.test {
                viewModel.onAction(HomeAction.LaunchMusicSource("com.example.headless"))
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `onAction ResetTrip invokes resetTrip and emits no event`() =
        runTest {
            var resetCount = 0
            val viewModel = stubViewModel(resetTrip = { resetCount++ })
            viewModel.events.test {
                viewModel.onAction(HomeAction.ResetTrip)
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(1, resetCount)
        }

    @Test
    fun `onAction Music forwards the command to sendMusicCommand and emits no event`() =
        runTest {
            val received = mutableListOf<MusicCommand>()
            val viewModel = stubViewModel(sendMusicCommand = { received += it })
            viewModel.events.test {
                viewModel.onAction(HomeAction.Music(MusicCommand.PlayPause))
                viewModel.onAction(HomeAction.Music(MusicCommand.SkipNext))
                viewModel.onAction(HomeAction.Music(MusicCommand.SkipPrevious))
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(
                listOf(MusicCommand.PlayPause, MusicCommand.SkipNext, MusicCommand.SkipPrevious),
                received,
            )
        }

    @Test
    fun `onAction PlayDefaultMusic resumes the last session and emits LaunchAppCategory APP_MUSIC`() =
        runTest {
            var resumeCount = 0
            val viewModel = stubViewModel(resumeLastMusicSession = { resumeCount++ })
            viewModel.events.test {
                viewModel.onAction(HomeAction.PlayDefaultMusic)
                assertEquals(HomeEvent.LaunchAppCategory(Intent.CATEGORY_APP_MUSIC), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
            // Both the best-effort resume and the launch fallback fire on every
            // tap — there is no callback confirming whether the media key alone
            // resumed a session, so the launch always happens too.
            assertEquals(1, resumeCount)
        }

    @Test
    fun `audioSpectrum emits bands while the spectrum is enabled and music is playing`() =
        runTest {
            val bands = FloatArray(SPECTRUM_BAND_COUNT) { 0.5f }
            val viewModel =
                spectrumViewModel(
                    enabled = true,
                    musicState = MusicCardState.Playing(fakeNowPlaying(isPlaying = true)),
                    bands = bands,
                )
            viewModel.audioSpectrum.test {
                // The unconfined dispatcher may run the upstream before the
                // first collect, so the initial null is not always observed.
                assertEquals(bands, awaitItem() ?: awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `audioSpectrum stays null while the spectrum setting is off`() =
        runTest {
            val viewModel =
                spectrumViewModel(
                    enabled = false,
                    musicState = MusicCardState.Playing(fakeNowPlaying(isPlaying = true)),
                    bands = FloatArray(SPECTRUM_BAND_COUNT) { 0.5f },
                )
            viewModel.audioSpectrum.test {
                assertEquals(null, awaitItem())
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `audioSpectrum stays null while playback is paused`() =
        runTest {
            val viewModel =
                spectrumViewModel(
                    enabled = true,
                    musicState = MusicCardState.Playing(fakeNowPlaying(isPlaying = false)),
                    bands = FloatArray(SPECTRUM_BAND_COUNT) { 0.5f },
                )
            viewModel.audioSpectrum.test {
                assertEquals(null, awaitItem())
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    /**
     * Build a view-model whose spectrum source maps the derived active gate
     * straight to [bands], so the assertions above pin the gating logic
     * (enabled AND Playing AND isPlaying) without a real Visualizer.
     */
    private fun spectrumViewModel(
        enabled: Boolean,
        musicState: MusicCardState,
        bands: FloatArray,
    ): HomeViewModel =
        // Every source must emit: the uiState combine (which the spectrum gate
        // derives its music state from) holds Initial until all sources have a
        // first value, and an emptyFlow source would keep the gate shut.
        homeViewModel(
            musicStateFlow = flowOf(musicState),
            spectrumEnabledFlow = flowOf(enabled),
            spectrumBandsFor = { active -> active.map { if (it) bands else null } },
        )
}
