package io.github.seijikohara.femto.ui.settings

import io.github.seijikohara.femto.data.calendar.CalendarCatalogState
import io.github.seijikohara.femto.data.display.AccentColor
import io.github.seijikohara.femto.data.display.AssistantLaunchSetting
import io.github.seijikohara.femto.data.display.DisplaySettings
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DockWidth
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.data.display.FullscreenSetting
import io.github.seijikohara.femto.data.display.GoogleMapType
import io.github.seijikohara.femto.data.display.MapBackend
import io.github.seijikohara.femto.data.display.MapColorScheme
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.data.display.OrientationSetting
import io.github.seijikohara.femto.data.display.SettingsSectionId
import io.github.seijikohara.femto.data.display.SpeedUnitSetting
import io.github.seijikohara.femto.data.display.ThemeMode
import io.github.seijikohara.femto.data.display.UiScale
import io.github.seijikohara.femto.data.dock.DockNavId
import io.github.seijikohara.femto.data.dock.DockStatusId
import io.github.seijikohara.femto.data.fonts.FontSlot
import io.github.seijikohara.femto.data.fonts.FontSource
import io.github.seijikohara.femto.data.location.LocationQualitySetting
import io.github.seijikohara.femto.data.location.LocationSettings
import io.github.seijikohara.femto.data.location.TrackRetentionSetting
import io.github.seijikohara.femto.data.location.TripAutoResetSetting
import io.github.seijikohara.femto.data.location.VehicleMotion
import io.github.seijikohara.femto.data.routing.NavigationSettings
import io.github.seijikohara.femto.data.routing.RouteRowTime
import io.github.seijikohara.femto.data.update.UpdateFailure
import io.github.seijikohara.femto.data.update.UpdateSettings
import io.github.seijikohara.femto.data.update.UpdateState
import io.github.seijikohara.femto.data.voice.SpeechAvailability
import io.github.seijikohara.femto.testfixtures.FakeCalendarPreferencesStore
import io.github.seijikohara.femto.testfixtures.FakeDisplaySettingsStore
import io.github.seijikohara.femto.testfixtures.FakeDockSettingsStore
import io.github.seijikohara.femto.testfixtures.FakeFontSelectionStore
import io.github.seijikohara.femto.testfixtures.FakeInstallConfirmation
import io.github.seijikohara.femto.testfixtures.FakeLocationSettingsStore
import io.github.seijikohara.femto.testfixtures.FakeNavigationSettingsStore
import io.github.seijikohara.femto.testfixtures.FakeUpdateSettingsStore
import io.github.seijikohara.femto.testfixtures.FakeUpdaterPort
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.fakeCalendarInfo
import io.github.seijikohara.femto.testfixtures.fakeSettingsViewModel
import io.github.seijikohara.femto.testfixtures.fakeUpdateManifest
import io.github.seijikohara.femto.testfixtures.mutateAllAwayFromDefault
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Pure JVM: every collaborator is an in-memory fake, so there is no DataStore IO
// and the test is fully driven by the StandardTestDispatcher.
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val store = FakeDisplaySettingsStore()
    private val fontStore = FakeFontSelectionStore()
    private val locationStore = FakeLocationSettingsStore()
    private val dockStore = FakeDockSettingsStore()
    private val updater = FakeUpdaterPort()
    private val updateStore = FakeUpdateSettingsStore()
    private val navigationStore = FakeNavigationSettingsStore()
    private val motion = MutableStateFlow(VehicleMotion.PARKED)
    private val manifest = fakeUpdateManifest(versionCode = 26092501)
    private val dispatcher = StandardTestDispatcher()

    @get:Rule
    val mainRule = MainDispatcherRule(dispatcher)

    @Test
    fun `SetFullscreen writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetFullscreen(FullscreenSetting.OFF))
            advanceUntilIdle()
            assertEquals(FullscreenSetting.OFF, store.settings.first().fullscreen)
        }

    @Test
    fun `SetKeepScreenOn writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetKeepScreenOn(false))
            advanceUntilIdle()
            assertEquals(false, store.settings.first().keepScreenOn)
        }

    @Test
    fun `SetAssistantLaunch writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetAssistantLaunch(AssistantLaunchSetting.IN_APP))
            advanceUntilIdle()
            assertEquals(AssistantLaunchSetting.IN_APP, store.settings.first().assistantLaunch)
        }

    @Test
    fun `SetAccentColor writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetAccentColor(AccentColor.TEAL))
            advanceUntilIdle()
            assertEquals(AccentColor.TEAL, store.settings.first().accentColor)
        }

    @Test
    fun `SetUiScale writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetUiScale(UiScale.SMALL))
            advanceUntilIdle()
            assertEquals(UiScale.SMALL, store.settings.first().uiScale)
        }

    @Test
    fun `SetShowMusic writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetShowMusic(false))
            advanceUntilIdle()
            assertEquals(false, store.settings.first().showMusic)
        }

    @Test
    fun `SetCalendarDateOnly writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetCalendarDateOnly(true))
            advanceUntilIdle()
            assertEquals(true, store.settings.first().calendarDateOnly)
        }

    @Test
    fun `the ui state mirrors every store field`() =
        runTest(dispatcher) {
            val display = store.mutateAllAwayFromDefault()
            locationStore.setQuality(LocationQualitySetting.LOW_POWER)
            locationStore.setIntervalMillis(1_000L)
            locationStore.setMinUpdateDistanceMeters(5)
            locationStore.setBackgroundRangingEnabled(true)
            locationStore.setTripAutoReset(TripAutoResetSetting.HOURS_12)
            locationStore.setTrackRecordingEnabled(false)
            locationStore.setTrackRetention(TrackRetentionSetting.UNLIMITED)
            val location = locationStore.settings.first()
            navigationStore.setRerouteAutomatically(false)
            navigationStore.setSuggestOtherRoutes(false)
            navigationStore.setRestoreRouteAfterRestart(false)
            navigationStore.setRouteRowTime(RouteRowTime.REMAINING)
            navigationStore.setVehicleOnRouteLine(false)
            navigationStore.setTurnCard(false)
            navigationStore.setTurnCardNextAfter(false)
            navigationStore.setTurnCardStraight(true)
            navigationStore.setSpokenPrompts(false)
            val navigation = navigationStore.current
            // A field left at its default would pass whether or not the view model maps it.
            assertEveryFieldOffDefault(display, DisplaySettings.Default)
            assertEveryFieldOffDefault(location, LocationSettings.Default)
            assertEveryFieldOffDefault(navigation, NavigationSettings.Default)

            val vm = viewModel()
            backgroundScope.launch { vm.uiState.collect { } }
            advanceUntilIdle()

            assertEquals(display, vm.uiState.value.display)
            assertEquals(location, vm.uiState.value.location)
            assertEquals(navigation, vm.uiState.value.navigation.settings)
        }

    @Test
    fun `the saved map regions row stays hidden when the build does not carry the feature`() =
        runTest(dispatcher) {
            val vm = viewModel(offlineRegionsAvailable = false)
            backgroundScope.launch { vm.uiState.collect { } }
            advanceUntilIdle()
            assertFalse(vm.uiState.value.offlineRegionsAvailable)
        }

    @Test
    fun `the saved map regions row shows when the build carries the feature`() =
        runTest(dispatcher) {
            val vm = viewModel(offlineRegionsAvailable = true)
            // Before the stores answer too: the flag is fixed for the build, so it never waits on them.
            assertTrue(vm.uiState.value.offlineRegionsAvailable)
            backgroundScope.launch { vm.uiState.collect { } }
            advanceUntilIdle()
            assertTrue(vm.uiState.value.offlineRegionsAvailable)
        }

    @Test
    fun `the routing data row stays hidden where routing is not offered`() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.uiState.collect { } }
            advanceUntilIdle()
            assertNull(vm.uiState.value.routingData)
        }

    @Test
    fun `the routing data row sums up the routing data where routing is offered`() =
        runTest(dispatcher) {
            val vm = viewModel(routingData = flowOf(RoutingDataSummary(tileCount = 2, totalBytes = 144_000_000L)))
            backgroundScope.launch { vm.uiState.collect { } }
            advanceUntilIdle()
            assertEquals(RoutingDataSummary(tileCount = 2, totalBytes = 144_000_000L), vm.uiState.value.routingData)
        }

    @Test
    fun `routing data that cannot be read leaves the rest of settings in place`() =
        runTest(dispatcher) {
            val vm = viewModel(routingData = flow { throw java.io.IOException("unreadable") })
            backgroundScope.launch { vm.uiState.collect { } }
            advanceUntilIdle()
            assertNull(vm.uiState.value.routingData)
            assertEquals(store.settings.first().mapBackend, vm.uiState.value.display.mapBackend)
        }

    @Test
    fun `SetMusicSpectrum writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetMusicSpectrum(true))
            advanceUntilIdle()
            assertEquals(true, store.settings.first().musicSpectrum)
        }

    @Test
    fun `SetMusicShowAlbum writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetMusicShowAlbum(false))
            advanceUntilIdle()
            assertEquals(false, store.settings.first().musicShowAlbum)
        }

    @Test
    fun `SetMusicShowArt writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetMusicShowArt(false))
            advanceUntilIdle()
            assertEquals(false, store.settings.first().musicShowArt)
        }

    @Test
    fun `SetShowClockSeconds writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetShowClockSeconds(true))
            advanceUntilIdle()
            assertEquals(true, store.settings.first().showClockSeconds)
        }

    @Test
    fun `SetMapNorthUp writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetMapNorthUp(true))
            advanceUntilIdle()
            assertEquals(true, store.settings.first().mapNorthUp)
        }

    @Test
    fun `SetMapSchemeLight writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetMapSchemeLight(MapColorScheme.BRIGHT))
            advanceUntilIdle()
            assertEquals(MapColorScheme.BRIGHT, store.settings.first().mapSchemeLight)
        }

    @Test
    fun `SetMapSchemeDark writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetMapSchemeDark(MapColorScheme.FIORD))
            advanceUntilIdle()
            assertEquals(MapColorScheme.FIORD, store.settings.first().mapSchemeDark)
        }

    @Test
    fun `SetMapMarkerPos writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetMapMarkerPos(40))
            advanceUntilIdle()
            assertEquals(40, store.settings.first().mapMarkerPos)
        }

    @Test
    fun `SetMap3dBuildings writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetMap3dBuildings(false))
            advanceUntilIdle()
            assertEquals(false, store.settings.first().map3dBuildings)
        }

    @Test
    fun `SetMapTerrain writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetMapTerrain(true))
            advanceUntilIdle()
            assertEquals(true, store.settings.first().mapTerrain)
        }

    @Test
    fun `SetLocationQuality writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetLocationQuality(LocationQualitySetting.LOW_POWER))
            advanceUntilIdle()
            assertEquals(LocationQualitySetting.LOW_POWER, locationStore.settings.first().quality)
        }

    @Test
    fun `SetLocationIntervalMillis writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetLocationIntervalMillis(1_000L))
            advanceUntilIdle()
            assertEquals(1_000L, locationStore.settings.first().intervalMillis)
        }

    @Test
    fun `SetLocationMinDistance writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetLocationMinDistance(5))
            advanceUntilIdle()
            assertEquals(5, locationStore.settings.first().minUpdateDistanceMeters)
        }

    @Test
    fun `SetBackgroundRanging writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetBackgroundRanging(true))
            advanceUntilIdle()
            assertEquals(true, locationStore.settings.first().backgroundRangingEnabled)
        }

    // The full reset through the dialog, every store included, is
    // ResetSettingsDialogTest's.
    @Test
    fun `a reset of every section keeps the entered values when their row is not ticked`() =
        runTest(dispatcher) {
            val vm = viewModel()
            val mutated = store.mutateAllAwayFromDefault()

            vm.onAction(SettingsAction.ResetSettings(SettingsSectionId.entries.toSet(), deleteEnteredValues = false))
            advanceUntilIdle()

            assertEquals(mutated.enteredValuesOnly(), store.settings.first())
        }

    // Without its key the Google Maps provider could only show its missing-key
    // notice, so the provider goes back to its default with the entered values.
    @Test
    fun `the entered values row alone deletes the entered values and resets only the map provider besides`() =
        runTest(dispatcher) {
            val vm = viewModel()
            val mutated = store.mutateAllAwayFromDefault()
            moveOtherStoresAwayFromDefault()
            assertEquals(MapBackend.GOOGLEMAPS, mutated.mapBackend)

            vm.onAction(SettingsAction.ResetSettings(emptySet(), deleteEnteredValues = true))
            advanceUntilIdle()

            assertEquals(
                mutated.withoutEnteredValues().copy(mapBackend = DisplaySettings.Default.mapBackend),
                store.settings.first(),
            )
            assertOtherStoresKept()
        }

    @Test
    fun `a reset resets only the ticked sections and leaves the unticked ones as they are`() =
        runTest(dispatcher) {
            val vm = viewModel()
            val mutated = store.mutateAllAwayFromDefault()
            moveOtherStoresAwayFromDefault()

            vm.onAction(
                SettingsAction.ResetSettings(
                    setOf(SettingsSectionId.UNITS, SettingsSectionId.PANELS),
                    deleteEnteredValues = false,
                ),
            )
            advanceUntilIdle()

            val default = DisplaySettings.Default
            assertEquals(
                mutated.copy(
                    speedUnit = default.speedUnit,
                    temperatureUnit = default.temperatureUnit,
                    clock = default.clock,
                    showClockSeconds = default.showClockSeconds,
                    showCalendar = default.showCalendar,
                    showWeather = default.showWeather,
                    showMusic = default.showMusic,
                    showInfo = default.showInfo,
                    infoSlot = default.infoSlot,
                    calendarDateOnly = default.calendarDateOnly,
                    musicSpectrum = default.musicSpectrum,
                    musicShowAlbum = default.musicShowAlbum,
                    musicShowArt = default.musicShowArt,
                ),
                store.settings.first(),
            )
            // Appearance, Location, Updates and Navigation were not ticked.
            assertOtherStoresKept()
        }

    // Panels' calendars and video setting are reset with it (see
    // SettingsViewModelVideoTest for the video store).
    @Test
    fun `a reset resets each ticked section's other store`() =
        runTest(dispatcher) {
            val calendarPrefs = FakeCalendarPreferencesStore(initialHidden = setOf(1L))
            val vm = viewModel(calendarPrefs = calendarPrefs)
            moveOtherStoresAwayFromDefault()

            vm.onAction(
                SettingsAction.ResetSettings(
                    setOf(
                        SettingsSectionId.APPEARANCE,
                        SettingsSectionId.LOCATION,
                        SettingsSectionId.PANELS,
                        SettingsSectionId.UPDATES,
                        SettingsSectionId.NAVIGATION,
                    ),
                    deleteEnteredValues = false,
                ),
            )
            advanceUntilIdle()

            assertEquals(FontSource.SystemDefault, fontStore.selection.first().latin)
            assertEquals(LocationSettings.Default, locationStore.settings.first())
            assertEquals(emptySet(), calendarPrefs.hiddenCalendarIds.first())
            assertEquals(UpdateSettings.Default.autoCheck, updateStore.current.autoCheck)
            assertEquals(NavigationSettings.Default, navigationStore.current)
        }

    @Test
    fun `a reset leaves the other stores of unticked sections alone`() =
        runTest(dispatcher) {
            val calendarPrefs = FakeCalendarPreferencesStore(initialHidden = setOf(1L))
            val vm = viewModel(calendarPrefs = calendarPrefs)
            moveOtherStoresAwayFromDefault()

            vm.onAction(
                SettingsAction.ResetSettings(
                    setOf(SettingsSectionId.SCREEN, SettingsSectionId.UNITS, SettingsSectionId.MAP),
                    deleteEnteredValues = true,
                ),
            )
            advanceUntilIdle()

            assertOtherStoresKept()
            assertEquals(setOf(1L), calendarPrefs.hiddenCalendarIds.first())
        }

    @Test
    fun `the Map and Appearance header resets keep the entered values`() =
        runTest(dispatcher) {
            val vm = viewModel()
            val mutated = store.mutateAllAwayFromDefault()

            vm.onAction(SettingsAction.ResetSection(SettingsSectionId.MAP))
            vm.onAction(SettingsAction.ResetSection(SettingsSectionId.APPEARANCE))
            advanceUntilIdle()

            val settings = store.settings.first()
            assertEquals(mutated.googleMapsApiKey, settings.googleMapsApiKey)
            assertEquals(mutated.googleMapsMapId, settings.googleMapsMapId)
            assertEquals(mutated.mapTileHost, settings.mapTileHost)
            assertEquals(mutated.mapCustomStyleUrl, settings.mapCustomStyleUrl)
            // The rest of both sections is reset.
            assertEquals(DisplaySettings.Default.mapBackend, settings.mapBackend)
            assertEquals(DisplaySettings.Default.themeMode, settings.themeMode)
        }

    @Test
    fun `ResetSection(APPEARANCE) resets its fields and the font store, leaves other sections alone`() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.onAction(SettingsAction.SetThemeMode(ThemeMode.DARK))
            vm.onAction(SettingsAction.SetSpeedUnit(SpeedUnitSetting.MILES))
            fontStore.setSource(FontSlot.LATIN, FontSource.GoogleFonts("Roboto Slab"))
            advanceUntilIdle()

            vm.onAction(SettingsAction.ResetSection(SettingsSectionId.APPEARANCE))
            advanceUntilIdle()

            assertEquals(DisplaySettings.Default.themeMode, store.settings.first().themeMode)
            assertEquals(FontSource.SystemDefault, fontStore.selection.first().latin)
            // Units is a different section — untouched by an Appearance reset.
            assertEquals(SpeedUnitSetting.MILES, store.settings.first().speedUnit)
        }

    @Test
    fun `ResetSection(SCREEN) resets its fields, leaves other sections alone`() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.onAction(SettingsAction.SetFullscreen(FullscreenSetting.OFF))
            vm.onAction(SettingsAction.SetDockPosition(DockPosition.LEFT))
            vm.onAction(SettingsAction.SetMotionTier(MotionTier.OFF))
            vm.onAction(SettingsAction.SetShowMusic(false))
            advanceUntilIdle()

            vm.onAction(SettingsAction.ResetSection(SettingsSectionId.SCREEN))
            advanceUntilIdle()

            assertEquals(DisplaySettings.Default.fullscreen, store.settings.first().fullscreen)
            assertEquals(DisplaySettings.Default.dockPosition, store.settings.first().dockPosition)
            assertEquals(DisplaySettings.Default.motionTier, store.settings.first().motionTier)
            // Panels is a different section — untouched by a Screen reset.
            assertEquals(false, store.settings.first().showMusic)
        }

    @Test
    fun `ResetSection(UNITS) resets its fields, leaves other sections alone`() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.onAction(SettingsAction.SetSpeedUnit(SpeedUnitSetting.MILES))
            vm.onAction(SettingsAction.SetShowClockSeconds(true))
            vm.onAction(SettingsAction.SetDriverSide(DriverSide.LEFT))
            advanceUntilIdle()

            vm.onAction(SettingsAction.ResetSection(SettingsSectionId.UNITS))
            advanceUntilIdle()

            assertEquals(DisplaySettings.Default.speedUnit, store.settings.first().speedUnit)
            assertEquals(DisplaySettings.Default.showClockSeconds, store.settings.first().showClockSeconds)
            // Screen is a different section — untouched by a Units reset.
            assertEquals(DriverSide.LEFT, store.settings.first().driverSide)
        }

    @Test
    fun `ResetSection(MAP) resets its fields, leaves other sections alone`() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.onAction(SettingsAction.SetMapBackend(MapBackend.GOOGLEMAPS))
            vm.onAction(SettingsAction.SetMapZoom(11))
            vm.onAction(SettingsAction.SetShowMusic(false))
            advanceUntilIdle()

            vm.onAction(SettingsAction.ResetSection(SettingsSectionId.MAP))
            advanceUntilIdle()

            assertEquals(DisplaySettings.Default.mapBackend, store.settings.first().mapBackend)
            assertEquals(DisplaySettings.Default.mapZoom, store.settings.first().mapZoom)
            // Panels is a different section — untouched by a Map reset.
            assertEquals(false, store.settings.first().showMusic)
        }

    @Test
    fun `ResetSection(LOCATION) resets the location store only, leaves the display store alone`() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.onAction(SettingsAction.SetLocationQuality(LocationQualitySetting.LOW_POWER))
            vm.onAction(SettingsAction.SetMapZoom(11))
            advanceUntilIdle()

            vm.onAction(SettingsAction.ResetSection(SettingsSectionId.LOCATION))
            advanceUntilIdle()

            assertEquals(LocationSettings.Default.quality, locationStore.settings.first().quality)
            // LOCATION owns no DisplayPreferences key, so the display store is untouched.
            assertEquals(11, store.settings.first().mapZoom)
        }

    @Test
    fun `ResetSection(PANELS) resets its fields and the calendar store, leaves other sections alone`() =
        runTest(dispatcher) {
            val calendarPrefs = FakeCalendarPreferencesStore(initialHidden = setOf(1L))
            val vm = viewModel(calendarPrefs = calendarPrefs)
            vm.onAction(SettingsAction.SetShowMusic(false))
            vm.onAction(SettingsAction.SetMusicSpectrum(true))
            vm.onAction(SettingsAction.SetMapZoom(11))
            advanceUntilIdle()

            vm.onAction(SettingsAction.ResetSection(SettingsSectionId.PANELS))
            advanceUntilIdle()

            assertEquals(DisplaySettings.Default.showMusic, store.settings.first().showMusic)
            assertEquals(DisplaySettings.Default.musicSpectrum, store.settings.first().musicSpectrum)
            assertEquals(emptySet(), calendarPrefs.hiddenCalendarIds.first())
            // Map is a different section — untouched by a Panels reset.
            assertEquals(11, store.settings.first().mapZoom)
        }

    @Test
    fun `SetRerouteAutomatically writes the value to the navigation store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetRerouteAutomatically(false))
            advanceUntilIdle()
            assertEquals(false, navigationStore.current.rerouteAutomatically)
        }

    @Test
    fun `SetSuggestOtherRoutes writes the value to the navigation store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetSuggestOtherRoutes(false))
            advanceUntilIdle()
            assertEquals(false, navigationStore.current.suggestOtherRoutes)
        }

    @Test
    fun `SetRestoreRouteAfterRestart writes the value to the navigation store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetRestoreRouteAfterRestart(false))
            advanceUntilIdle()
            assertEquals(false, navigationStore.current.restoreRouteAfterRestart)
        }

    @Test
    fun `SetRouteRowTime writes the value to the navigation store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetRouteRowTime(RouteRowTime.REMAINING))
            advanceUntilIdle()
            assertEquals(RouteRowTime.REMAINING, navigationStore.current.routeRowTime)
        }

    @Test
    fun `SetVehicleOnRouteLine writes the value to the navigation store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetVehicleOnRouteLine(false))
            advanceUntilIdle()
            assertEquals(false, navigationStore.current.vehicleOnRouteLine)
        }

    @Test
    fun `SetTurnCard writes the value to the navigation store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetTurnCard(false))
            advanceUntilIdle()
            assertEquals(false, navigationStore.current.turnCard)
        }

    @Test
    fun `SetTurnCardNextAfter writes the value to the navigation store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetTurnCardNextAfter(false))
            advanceUntilIdle()
            assertEquals(false, navigationStore.current.turnCardNextAfter)
        }

    @Test
    fun `SetTurnCardStraight writes the value to the navigation store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetTurnCardStraight(true))
            advanceUntilIdle()
            assertEquals(true, navigationStore.current.turnCardStraight)
        }

    @Test
    fun `SetSpokenPrompts writes the value to the navigation store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetSpokenPrompts(false))
            advanceUntilIdle()
            assertEquals(false, navigationStore.current.spokenPrompts)
        }

    // Each engine is started for the question, a cold one with its whole process: once per view model, and only for a
    // screen that offers the Navigation category.
    @Test
    fun `the engines are asked once where the Navigation category is offered and the answer reaches its rows`() =
        runTest(dispatcher) {
            var asked = 0
            val summary = RoutingDataSummary(tileCount = 2, totalBytes = 144_000_000L)
            val vm =
                viewModel(
                    routingData = flowOf(summary, summary.copy(tileCount = 3)),
                    speechAvailability = {
                        asked++
                        SpeechAvailability.NoEnglish
                    },
                )
            backgroundScope.launch { vm.uiState.collect { } }
            advanceUntilIdle()

            assertEquals(Pair(1, SpeechAvailability.NoEnglish), Pair(asked, vm.uiState.value.navigation.speech))
        }

    @Test
    fun `the engines are not asked where routing is not offered`() =
        runTest(dispatcher) {
            var asked = 0
            val vm =
                viewModel(
                    speechAvailability = {
                        asked++
                        SpeechAvailability.NoEngine
                    },
                )
            backgroundScope.launch { vm.uiState.collect { } }
            advanceUntilIdle()

            assertEquals(Pair(0, null), Pair(asked, vm.uiState.value.navigation.speech))
        }

    @Test
    fun `ResetSection(NAVIGATION) resets the navigation store only, leaves the display store alone`() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.onAction(SettingsAction.SetRerouteAutomatically(false))
            vm.onAction(SettingsAction.SetRouteRowTime(RouteRowTime.REMAINING))
            vm.onAction(SettingsAction.SetTurnCard(false))
            vm.onAction(SettingsAction.SetTurnCardStraight(true))
            vm.onAction(SettingsAction.SetMapZoom(11))
            advanceUntilIdle()

            vm.onAction(SettingsAction.ResetSection(SettingsSectionId.NAVIGATION))
            advanceUntilIdle()

            assertEquals(NavigationSettings.Default, navigationStore.current)
            // NAVIGATION owns no DisplayPreferences key, so the display store is untouched.
            assertEquals(11, store.settings.first().mapZoom)
        }

    @Test
    fun `a section reset elsewhere leaves the navigation settings alone`() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.onAction(SettingsAction.SetRerouteAutomatically(false))
            advanceUntilIdle()

            vm.onAction(SettingsAction.ResetSection(SettingsSectionId.MAP))
            advanceUntilIdle()

            assertEquals(false, navigationStore.current.rerouteAutomatically)
        }

    @Test
    fun `glass defaults and setters write to the store`() =
        runTest(dispatcher) {
            val vm = viewModel()
            assertEquals(16, vm.uiState.value.display.glassBlurRadius)
            assertEquals(50, vm.uiState.value.display.glassTintScale)
            vm.onAction(SettingsAction.SetGlassBlurRadius(12))
            vm.onAction(SettingsAction.SetGlassTintScale(60))
            advanceUntilIdle()
            assertEquals(12, store.settings.first().glassBlurRadius)
            assertEquals(60, store.settings.first().glassTintScale)
        }

    @Test
    fun `SetGlassShowBorder writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetGlassShowBorder(true))
            advanceUntilIdle()
            assertEquals(true, store.settings.first().glassShowBorder)
        }

    @Test
    fun `SetGlassShadowEnabled writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetGlassShadowEnabled(false))
            advanceUntilIdle()
            assertEquals(false, store.settings.first().glassShadowEnabled)
        }

    @Test
    fun `SetGlassShadowIntensity writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetGlassShadowIntensity(70))
            advanceUntilIdle()
            assertEquals(70, store.settings.first().glassShadowIntensity)
        }

    @Test
    fun `SetGlassShadowSizeDp writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetGlassShadowSizeDp(16))
            advanceUntilIdle()
            assertEquals(16, store.settings.first().glassShadowSizeDp)
        }

    @Test
    fun `SetFontBaseSizeSp writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetFontBaseSizeSp(18))
            advanceUntilIdle()
            assertEquals(18, store.settings.first().fontBaseSizeSp)
        }

    @Test
    fun `SetFontWeightStep writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetFontWeightStep(2))
            advanceUntilIdle()
            assertEquals(2, store.settings.first().fontWeightStep)
        }

    @Test
    fun `SetFontLetterSpacingCentiEm writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetFontLetterSpacingCentiEm(6))
            advanceUntilIdle()
            assertEquals(6, store.settings.first().fontLetterSpacingCentiEm)
        }

    @Test
    fun `SetDockPosition writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetDockPosition(DockPosition.LEFT))
            advanceUntilIdle()
            assertEquals(DockPosition.LEFT, store.settings.first().dockPosition)
        }

    @Test
    fun `SetDriverSide writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetDriverSide(DriverSide.LEFT))
            advanceUntilIdle()
            assertEquals(DriverSide.LEFT, store.settings.first().driverSide)
        }

    @Test
    fun `SetMotionTier writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetMotionTier(MotionTier.OFF))
            advanceUntilIdle()
            assertEquals(MotionTier.OFF, store.settings.first().motionTier)
        }

    @Test
    fun `SetOrientation writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetOrientation(OrientationSetting.LANDSCAPE))
            advanceUntilIdle()
            assertEquals(OrientationSetting.LANDSCAPE, store.settings.first().orientation)
        }

    @Test
    fun `SetMapBackend persists and reflects in state`() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.uiState.collect { } }
            vm.onAction(SettingsAction.SetMapBackend(MapBackend.GOOGLEMAPS))
            advanceUntilIdle()
            assertEquals(MapBackend.GOOGLEMAPS, store.settings.first().mapBackend)
            assertEquals(MapBackend.GOOGLEMAPS, vm.uiState.value.display.mapBackend)
        }

    @Test
    fun `SetMapTileHost persists the trimmed host and ClearMapTileHost blanks it`() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.onAction(SettingsAction.SetMapTileHost("  https://tiles.example.test  "))
            advanceUntilIdle()
            assertEquals("https://tiles.example.test", store.settings.first().mapTileHost)

            vm.onAction(SettingsAction.ClearMapTileHost)
            advanceUntilIdle()
            assertEquals("", store.settings.first().mapTileHost)
        }

    @Test
    fun `SetMapCustomStyleUrl persists the trimmed url and ClearMapCustomStyleUrl blanks it`() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.onAction(SettingsAction.SetMapCustomStyleUrl("  https://example.test/style.json?key=k  "))
            advanceUntilIdle()
            assertEquals("https://example.test/style.json?key=k", store.settings.first().mapCustomStyleUrl)

            vm.onAction(SettingsAction.ClearMapCustomStyleUrl)
            advanceUntilIdle()
            assertEquals("", store.settings.first().mapCustomStyleUrl)
        }

    @Test
    fun `available calendars and hidden set surface and SetCalendarHidden toggles`() =
        runTest(dispatcher) {
            val calendarPrefs = FakeCalendarPreferencesStore()
            val vm =
                viewModel(
                    calendarPrefs = calendarPrefs,
                    availableCalendars =
                        CalendarCatalogState(
                            hasAccess = true,
                            calendars =
                                listOf(
                                    fakeCalendarInfo(id = 1L),
                                    fakeCalendarInfo(id = 2L, displayName = "Work"),
                                ),
                        ),
                )
            backgroundScope.launch { vm.uiState.collect { } }
            advanceUntilIdle()
            assertEquals(
                listOf(1L, 2L),
                vm.uiState.value.availableCalendars
                    .map { it.id },
            )
            assertEquals(emptySet(), vm.uiState.value.hiddenCalendarIds)

            vm.onAction(SettingsAction.SetCalendarHidden(id = 2L, hidden = true))
            advanceUntilIdle()
            assertEquals(setOf(2L), vm.uiState.value.hiddenCalendarIds)
        }

    @Test
    fun `SaveGoogleMapsKey persists key then switches backend atomically`() =
        runTest(dispatcher) {
            val vm = viewModel()
            // Subscribe so WhileUiSubscribed keeps the upstream combine alive across both phases.
            backgroundScope.launch { vm.uiState.collect { } }
            advanceUntilIdle()

            vm.onAction(SettingsAction.SaveGoogleMapsKey("AIza-test-key"))
            advanceUntilIdle()
            assertEquals("AIza-test-key", vm.uiState.value.display.googleMapsApiKey)
            assertEquals(MapBackend.GOOGLEMAPS, vm.uiState.value.display.mapBackend)

            vm.onAction(SettingsAction.ClearGoogleMapsKey)
            advanceUntilIdle()
            assertEquals("", vm.uiState.value.display.googleMapsApiKey)
        }

    @Test
    fun `SetGoogleMapsMapType writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetGoogleMapsMapType(GoogleMapType.SATELLITE))
            advanceUntilIdle()
            assertEquals(GoogleMapType.SATELLITE, store.settings.first().googleMapsMapType)
        }

    @Test
    fun `SetGoogleMapsTraffic writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetGoogleMapsTraffic(true))
            advanceUntilIdle()
            assertEquals(true, store.settings.first().googleMapsTraffic)
        }

    @Test
    fun `SetTripAutoReset writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetTripAutoReset(TripAutoResetSetting.OFF))
            advanceUntilIdle()
            assertEquals(TripAutoResetSetting.OFF, locationStore.settings.first().tripAutoReset)
        }

    @Test
    fun `ResetDock restores the dock store to its defaults`() =
        runTest(dispatcher) {
            val vm = viewModel()
            dockStore.toggleNavHidden(DockNavId.MUSIC)
            dockStore.setNavOrder(listOf(DockNavId.SETTINGS) + DockNavId.entries.filterNot { it == DockNavId.SETTINGS })
            advanceUntilIdle()

            vm.onAction(SettingsAction.ResetDock)
            advanceUntilIdle()

            assertEquals(DockNavId.entries, dockStore.navOrder.first())
            assertEquals(emptySet(), dockStore.navHidden.first())
        }

    @Test
    fun `SetDockWidth writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetDockWidth(DockWidth.EXTENDED))
            advanceUntilIdle()
            assertEquals(DockWidth.EXTENDED, store.settings.first().dockWidth)
        }

    @Test
    fun `SetDockStatusVisible false hides every indicator in the dock store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetDockStatusVisible(false))
            advanceUntilIdle()
            assertEquals(DockStatusId.entries.toSet(), dockStore.statusHidden.first())
        }

    // The switch owns no boolean of its own: it reads the dock store's hidden
    // set, so a per-indicator hide from the dock's long-press menu moves it too.
    @Test
    fun `dockStatusVisible is derived from the dock store's hidden set`() =
        runTest(dispatcher) {
            val vm = viewModel()
            // Subscribe so WhileUiSubscribed keeps the upstream combine alive across both phases.
            backgroundScope.launch { vm.uiState.collect { } }
            advanceUntilIdle()
            assertEquals(true, vm.uiState.value.dockStatusVisible)

            DockStatusId.entries.forEach { dockStore.toggleStatusHidden(it) }
            advanceUntilIdle()
            assertEquals(false, vm.uiState.value.dockStatusVisible)
        }

    // --- Updates ---------------------------------------------------------------

    @Test
    fun `a build that never checks shows the disabled status, no available version and no step`() =
        runTest(dispatcher) {
            val updates = updatesFor(UpdateState.Disabled)
            assertEquals(UpdateStatus.Disabled, updates.status)
            assertNull(updates.availableVersion)
            assertNull(updates.step)
        }

    @Test
    fun `Idle shows the persisted last attempt`() =
        runTest(dispatcher) {
            updateStore.setLastCheckAttemptAt(ATTEMPT_MS)
            assertEquals(
                UpdateStatus.Checked(Instant.ofEpochMilli(ATTEMPT_MS)),
                updatesFor(UpdateState.Idle(lastAttemptAt = null)).status,
            )
        }

    @Test
    fun `Idle without a recorded attempt has never checked`() =
        runTest(dispatcher) {
            assertEquals(UpdateStatus.NeverChecked, updatesFor(UpdateState.Idle(lastAttemptAt = null)).status)
        }

    @Test
    fun `Checking shows the checking status and offers no step`() =
        runTest(dispatcher) {
            val updates = updatesFor(UpdateState.Checking)
            assertEquals(UpdateStatus.Checking, updates.status)
            assertNull(updates.step)
        }

    @Test
    fun `the check row reports the last check, never what it found`() =
        runTest(dispatcher) {
            // The offer lives only in the "Available version" row.
            updateStore.setLastCheckAttemptAt(ATTEMPT_MS)
            listOf(
                UpdateState.UpToDate,
                UpdateState.Available(manifest),
                UpdateState.Downloading(manifest, fraction = 0.5f),
                UpdateState.Ready(manifest, File("update.apk")),
                installingWithConfirmation(),
            ).forEach { state ->
                assertEquals(
                    UpdateStatus.Checked(Instant.ofEpochMilli(ATTEMPT_MS)),
                    updatesFor(state).status,
                    "status for $state",
                )
            }
        }

    @Test
    fun `a result whose attempt the store lost shows no time rather than never checked`() =
        runTest(dispatcher) {
            // A result means a check ran; only its time is unknown.
            assertEquals(UpdateStatus.Checked(lastAttemptAt = null), updatesFor(UpdateState.UpToDate).status)
        }

    @Test
    fun `the available version row names the offer wherever the state carries one`() =
        runTest(dispatcher) {
            val offered = AvailableVersion.Offered(manifest.versionName, manifest.apk.size)
            listOf(
                UpdateState.Available(manifest),
                UpdateState.Downloading(manifest, fraction = 0.5f),
                UpdateState.Ready(manifest, File("update.apk")),
                UpdateState.Installing(manifest, sessionId = SESSION_ID),
                installingWithConfirmation(),
                UpdateState.Failed(UpdateFailure.NETWORK, manifest),
            ).forEach { state ->
                assertEquals(offered, updatesFor(state).availableVersion, "availableVersion for $state")
            }
        }

    @Test
    fun `the available version row says up to date only after a check found nothing newer`() =
        runTest(dispatcher) {
            mapOf(
                UpdateState.UpToDate to AvailableVersion.UpToDate,
                UpdateState.Idle(lastAttemptAt = null) to null,
                UpdateState.Checking to null,
                UpdateState.Failed(UpdateFailure.NETWORK, manifest = null) to null,
            ).forEach { (state, availableVersion) ->
                assertEquals(availableVersion, updatesFor(state).availableVersion, "availableVersion for $state")
            }
        }

    @Test
    fun `Available offers the one-tap update at the manifest's size before it starts`() =
        runTest(dispatcher) {
            assertEquals(
                downloadStep(),
                updatesFor(UpdateState.Available(manifest)).step,
            )
        }

    @Test
    fun `Downloading reports its fraction in the update step`() =
        runTest(dispatcher) {
            assertEquals(
                UpdateStep.Downloading(manifest.versionName, fraction = 0.42f),
                updatesFor(UpdateState.Downloading(manifest, fraction = 0.42f)).step,
            )
        }

    @Test
    fun `Ready offers the install`() =
        runTest(dispatcher) {
            assertEquals(
                UpdateStep.Install(manifest.versionName, blockedWhileMoving = false, grantDeclined = false),
                updatesFor(UpdateState.Ready(manifest, File("update.apk"))).step,
            )
        }

    @Test
    fun `Installing before the confirmation arrives reports the hand-off`() =
        runTest(dispatcher) {
            assertEquals(
                UpdateStep.Installing(manifest.versionName),
                updatesFor(UpdateState.Installing(manifest, sessionId = SESSION_ID)).step,
            )
        }

    @Test
    fun `Installing with a kept confirmation offers the install dialog again`() =
        runTest(dispatcher) {
            assertEquals(
                UpdateStep.ShowInstallDialog(blockedWhileMoving = false, grantDeclined = false),
                updatesFor(installingWithConfirmation()).step,
            )
        }

    // Cancel on the system's install confirmation left "Downloaded and
    // verified", while a tap outside it left "Show the install dialog again".
    @Test
    fun `a cancelled confirmation offers the install dialog again as one closed without an answer does`() =
        runTest(dispatcher) {
            assertEquals(
                updatesFor(installingWithConfirmation()).step,
                updatesFor(UpdateState.Ready(manifest, File("update.apk"), declined = true)).step,
            )
        }

    @Test
    fun `a failure that still names its offer offers a retry at the download's size`() =
        runTest(dispatcher) {
            // The retry may download the whole APK again, so its size shows first.
            val updates = updatesFor(UpdateState.Failed(UpdateFailure.NETWORK, manifest))
            assertEquals(UpdateStatus.Failed(UpdateFailure.NETWORK), updates.status)
            assertEquals(UpdateStep.Retry(manifest.versionName, manifest.apk.size), updates.step)
        }

    @Test
    fun `a failure that lost its offer offers no step`() =
        runTest(dispatcher) {
            val updates = updatesFor(UpdateState.Failed(UpdateFailure.INSTALL_CONFLICT, manifest = null))
            assertEquals(UpdateStatus.Failed(UpdateFailure.INSTALL_CONFLICT), updates.status)
            assertNull(updates.step)
        }

    @Test
    fun `the check row is tappable only where a check can start`() =
        runTest(dispatcher) {
            // Everywhere else the updater ignores the tap: a check is running, the
            // offer is being acted on, or the build never checks.
            mapOf(
                UpdateState.Disabled to false,
                UpdateState.Idle(lastAttemptAt = null) to true,
                UpdateState.Checking to false,
                UpdateState.UpToDate to true,
                UpdateState.Available(manifest) to true,
                UpdateState.Downloading(manifest, fraction = 0.5f) to false,
                UpdateState.Ready(manifest, File("update.apk")) to false,
                installingWithConfirmation() to false,
                UpdateState.Failed(UpdateFailure.NETWORK, manifest = null) to true,
            ).forEach { (state, canCheck) ->
                assertEquals(canCheck, updatesFor(state).canCheck, "canCheck for $state")
            }
        }

    @Test
    fun `the category list's dot follows the dock badge's offer rule`() =
        runTest(dispatcher) {
            mapOf(
                UpdateState.Disabled to false,
                UpdateState.Idle(lastAttemptAt = null) to false,
                UpdateState.Checking to false,
                UpdateState.UpToDate to false,
                UpdateState.Available(manifest) to true,
                UpdateState.Downloading(manifest, fraction = 0.5f) to true,
                UpdateState.Ready(manifest, File("update.apk")) to true,
                installingWithConfirmation() to true,
                UpdateState.Failed(UpdateFailure.NETWORK, manifest) to true,
                UpdateState.Failed(UpdateFailure.INSTALL_CONFLICT, manifest = null) to false,
            ).forEach { (state, offered) ->
                assertEquals(offered, updatesFor(state).updateOffered, "updateOffered for $state")
            }
        }

    @Test
    fun `a declined install grant marks the one-tap update step until the update starts`() =
        runTest(dispatcher) {
            // StartUpdate reaches the ViewModel only once the access is on.
            updater.state.value = UpdateState.Available(manifest)
            val vm = viewModel()
            backgroundScope.launch { vm.uiState.collect { } }

            vm.onAction(SettingsAction.InstallGrantDeclined)
            advanceUntilIdle()
            assertEquals(
                downloadStep(grantDeclined = true),
                vm.uiState.value.updates.step,
            )

            vm.onAction(SettingsAction.StartUpdate)
            advanceUntilIdle()
            assertEquals(
                downloadStep(),
                vm.uiState.value.updates.step,
            )
        }

    @Test
    fun `a declined install grant marks the install step until an install goes ahead`() =
        runTest(dispatcher) {
            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            val vm = viewModel()
            backgroundScope.launch { vm.uiState.collect { } }

            vm.onAction(SettingsAction.InstallGrantDeclined)
            advanceUntilIdle()
            assertEquals(
                UpdateStep.Install(manifest.versionName, blockedWhileMoving = false, grantDeclined = true),
                vm.uiState.value.updates.step,
            )

            vm.onAction(SettingsAction.InstallUpdate)
            advanceUntilIdle()
            assertEquals(
                UpdateStep.Install(manifest.versionName, blockedWhileMoving = false, grantDeclined = false),
                vm.uiState.value.updates.step,
            )
        }

    @Test
    fun `an updater that has not resolved yet holds the rest of Settings open`() =
        runTest(dispatcher) {
            val stalled = object : UpdaterPort by updater {
                override val state: Flow<UpdateState> = flow { awaitCancellation() }
            }
            store.setShowMusic(false)
            val vm = viewModel(updaterPort = stalled)
            backgroundScope.launch { vm.uiState.collect { } }
            advanceUntilIdle()

            assertEquals(false, vm.uiState.value.display.showMusic)
            assertEquals(UpdatesUiState.Initial, vm.uiState.value.updates)
        }

    @Test
    fun `a failing updater costs only the Updates section`() =
        runTest(dispatcher) {
            val broken = object : UpdaterPort by updater {
                override val state: Flow<UpdateState> = flow { throw IllegalStateException("updater broke") }
            }
            store.setShowMusic(false)
            val vm = viewModel(updaterPort = broken)
            backgroundScope.launch { vm.uiState.collect { } }
            advanceUntilIdle()

            assertEquals(false, vm.uiState.value.display.showMusic)
            assertEquals(UpdatesUiState.Initial, vm.uiState.value.updates)
        }

    @Test
    fun `a fix showing the vehicle moving holds the install step`() =
        runTest(dispatcher) {
            motion.value = VehicleMotion.MOVING
            assertEquals(
                UpdateStep.Install(manifest.versionName, blockedWhileMoving = true, grantDeclined = false),
                updatesFor(UpdateState.Ready(manifest, File("update.apk"))).step,
            )
        }

    @Test
    fun `a fix showing the vehicle moving holds the install dialog step`() =
        runTest(dispatcher) {
            motion.value = VehicleMotion.MOVING
            assertEquals(
                UpdateStep.ShowInstallDialog(blockedWhileMoving = true, grantDeclined = false),
                updatesFor(installingWithConfirmation()).step,
            )
        }

    @Test
    fun `a fix showing the vehicle moving makes the update row's tap a plain download`() =
        runTest(dispatcher) {
            motion.value = VehicleMotion.MOVING
            assertEquals(
                downloadStep(downloadOnly = true),
                updatesFor(UpdateState.Available(manifest)).step,
            )
        }

    @Test
    fun `no fix leaves the update row's tap the whole one-tap update`() =
        runTest(dispatcher) {
            motion.value = VehicleMotion.UNKNOWN
            assertEquals(
                downloadStep(),
                updatesFor(UpdateState.Available(manifest)).step,
            )
        }

    @Test
    fun `while moving, the update row drops a declined access, since its tap asks for none`() =
        runTest(dispatcher) {
            updater.state.value = UpdateState.Available(manifest)
            val vm = viewModel()
            backgroundScope.launch { vm.uiState.collect { } }
            vm.onAction(SettingsAction.InstallGrantDeclined)
            motion.value = VehicleMotion.MOVING
            advanceUntilIdle()

            assertEquals(
                downloadStep(downloadOnly = true),
                vm.uiState.value.updates.step,
            )
        }

    @Test
    fun `no fix leaves the install step open`() =
        runTest(dispatcher) {
            motion.value = VehicleMotion.UNKNOWN
            assertEquals(
                UpdateStep.Install(manifest.versionName, blockedWhileMoving = false, grantDeclined = false),
                updatesFor(UpdateState.Ready(manifest, File("update.apk"))).step,
            )
        }

    @Test
    fun `InstallUpdate installs while parked`() =
        runTest(dispatcher) {
            motion.value = VehicleMotion.PARKED
            viewModel().onAction(SettingsAction.InstallUpdate)
            advanceUntilIdle()
            assertEquals(1, updater.installs)
        }

    @Test
    fun `InstallUpdate installs without a fix`() =
        runTest(dispatcher) {
            // A phone without the location grant never gets a fix, and must still
            // be able to install the update it asked for.
            motion.value = VehicleMotion.UNKNOWN
            viewModel().onAction(SettingsAction.InstallUpdate)
            advanceUntilIdle()
            assertEquals(1, updater.installs)
        }

    @Test
    fun `InstallUpdate is ignored while a fix shows the vehicle moving`() =
        runTest(dispatcher) {
            motion.value = VehicleMotion.MOVING
            viewModel().onAction(SettingsAction.InstallUpdate)
            advanceUntilIdle()
            assertEquals(0, updater.installs)
        }

    // --- One-tap update --------------------------------------------------------

    @Test
    fun `StartUpdate downloads the offer`() =
        runTest(dispatcher) {
            updater.state.value = UpdateState.Available(manifest)
            viewModel().onAction(SettingsAction.StartUpdate)
            advanceUntilIdle()
            assertEquals(1, updater.downloads)
        }

    @Test
    fun `the one-tap update asks for the install once its download lands while parked`() =
        runTest(dispatcher) {
            val requests = startedOneTapUpdate()

            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            advanceUntilIdle()

            assertEquals(1, requests.size)
        }

    @Test
    fun `the one-tap update asks for the install without a fix, as the tap would`() =
        runTest(dispatcher) {
            motion.value = VehicleMotion.UNKNOWN
            val requests = startedOneTapUpdate()

            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            advanceUntilIdle()

            assertEquals(1, requests.size)
        }

    @Test
    fun `a download that lands while moving stops the one-tap update for good`() =
        runTest(dispatcher) {
            val requests = startedOneTapUpdate()

            motion.value = VehicleMotion.MOVING
            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            advanceUntilIdle()
            // Stopping later must not pop the install up by itself: the row
            // waits for a tap.
            motion.value = VehicleMotion.PARKED
            advanceUntilIdle()

            assertEquals(0, requests.size)
        }

    @Test
    fun `a failed download ends the one-tap update`() =
        runTest(dispatcher) {
            val requests = startedOneTapUpdate()

            updater.state.value = UpdateState.Failed(UpdateFailure.NETWORK, manifest)
            advanceUntilIdle()
            // A retry is a plain download: its verified file waits for a tap.
            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            advanceUntilIdle()

            assertEquals(0, requests.size)
        }

    @Test
    fun `leaving the Updates section ends the one-tap update`() =
        runTest(dispatcher) {
            val vm = viewModel()
            val requests = startedOneTapUpdate(vm)

            vm.onAction(SettingsAction.UpdatesHidden)
            advanceUntilIdle()
            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            advanceUntilIdle()

            assertEquals(0, requests.size)
        }

    @Test
    fun `the one-tap update installs a build already downloaded at once`() =
        runTest(dispatcher) {
            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            val vm = viewModel()
            val requests = installRequestsOf(vm)

            vm.onAction(SettingsAction.StartUpdate)
            advanceUntilIdle()

            assertEquals(1, requests.size)
        }

    @Test
    fun `an install request waits for the screen to start collecting`() =
        runTest(dispatcher) {
            // Settings opened by the dashboard's prompt on a build already
            // downloaded: the verdict can land before the screen collects.
            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            val vm = viewModel()
            vm.onAction(SettingsAction.StartUpdate)
            advanceUntilIdle()

            val requests = installRequestsOf(vm)
            advanceUntilIdle()

            assertEquals(1, requests.size)
        }

    @Test
    fun `leaving the Updates section ends a request still waiting for the screen`() =
        runTest(dispatcher) {
            // What keeps an install from starting later or elsewhere: UpdatesHidden,
            // sent on ON_STOP, ends the mark even while its request waits for a
            // collector, so the screen coming back finds nothing to run.
            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            val vm = viewModel()
            vm.onAction(SettingsAction.StartUpdate)
            advanceUntilIdle()
            vm.onAction(SettingsAction.UpdatesHidden)
            advanceUntilIdle()

            val requests = installRequestsOf(vm)
            advanceUntilIdle()

            assertEquals(0, requests.size)
        }

    @Test
    fun `the one-tap update asks for the install only once`() =
        runTest(dispatcher) {
            val requests = startedOneTapUpdate()
            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            advanceUntilIdle()

            // The install went ahead and came back declined: the verified file
            // is offered again, for a tap.
            updater.state.value = UpdateState.Installing(manifest, sessionId = SESSION_ID)
            advanceUntilIdle()
            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            advanceUntilIdle()

            assertEquals(1, requests.size)
        }

    @Test
    fun `a download the update row starts while moving asks for no install once it lands`() =
        runTest(dispatcher) {
            // The row's tap while moving is a plain download: no mark follows it.
            motion.value = VehicleMotion.MOVING
            updater.state.value = UpdateState.Available(manifest)
            val vm = viewModel()
            val requests = installRequestsOf(vm)
            vm.onAction(SettingsAction.DownloadUpdate)
            advanceUntilIdle()

            motion.value = VehicleMotion.PARKED
            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            advanceUntilIdle()

            assertEquals(0, requests.size)
        }

    @Test
    fun `the install the one-tap update asks for goes ahead while the section stays on screen`() =
        runTest(dispatcher) {
            val vm = viewModel()
            val requests = startedOneTapUpdate(vm)
            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            advanceUntilIdle()

            vm.onAction(requests.single())
            advanceUntilIdle()

            assertEquals(1, updater.installs)
        }

    @Test
    fun `the install the one-tap update asks for installs nothing once the section has left`() =
        runTest(dispatcher) {
            // The screen runs the request only after the section left: back from
            // the "Install unknown apps" screen, or late.
            val vm = viewModel()
            val requests = startedOneTapUpdate(vm)
            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            advanceUntilIdle()

            vm.onAction(SettingsAction.UpdatesHidden)
            vm.onAction(requests.single())
            advanceUntilIdle()

            assertEquals(0, updater.installs)
        }

    @Test
    fun `a tap on the install step still installs once the one-tap update's install lapsed`() =
        runTest(dispatcher) {
            val vm = viewModel()
            val requests = startedOneTapUpdate(vm)
            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            advanceUntilIdle()
            vm.onAction(SettingsAction.UpdatesHidden)
            vm.onAction(requests.single())
            advanceUntilIdle()

            vm.onAction(SettingsAction.InstallUpdate)
            advanceUntilIdle()

            assertEquals(1, updater.installs)
        }

    @Test
    fun `a verified download without the one-tap update waits for a tap`() =
        runTest(dispatcher) {
            val vm = viewModel()
            val requests = installRequestsOf(vm)

            updater.state.value = UpdateState.Ready(manifest, File("update.apk"))
            advanceUntilIdle()

            assertEquals(0, requests.size)
        }

    // --- Offers seen in Settings ------------------------------------------------

    @Test
    fun `an offer the Updates section shows counts as prompted`() =
        runTest(dispatcher) {
            // The dashboard's prompt then never asks about what the user read here.
            updater.state.value = UpdateState.Available(manifest)
            val vm = viewModel()

            vm.onAction(SettingsAction.UpdatesShown)
            advanceUntilIdle()

            assertEquals(manifest.versionCode, updateStore.current.promptedVersionCode)
        }

    @Test
    fun `an offer found while the Updates section shows counts as prompted`() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.onAction(SettingsAction.UpdatesShown)
            advanceUntilIdle()

            updater.state.value = UpdateState.Available(manifest)
            advanceUntilIdle()

            assertEquals(manifest.versionCode, updateStore.current.promptedVersionCode)
        }

    @Test
    fun `an offer the Updates section never showed is not recorded`() =
        runTest(dispatcher) {
            viewModel()
            updater.state.value = UpdateState.Available(manifest)
            advanceUntilIdle()

            assertNull(updateStore.current.promptedVersionCode)
        }

    @Test
    fun `an offer found after the Updates section left is not recorded`() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.onAction(SettingsAction.UpdatesShown)
            advanceUntilIdle()
            vm.onAction(SettingsAction.UpdatesHidden)
            advanceUntilIdle()

            updater.state.value = UpdateState.Available(manifest)
            advanceUntilIdle()

            assertNull(updateStore.current.promptedVersionCode)
        }

    @Test
    fun `leaving the Updates section still lands the record of an offer it showed`() =
        runTest(dispatcher) {
            // The section leaves while the record's write is under way.
            updater.state.value = UpdateState.Available(manifest)
            val write = updateStore.gatePromptedWrites()
            val vm = viewModel()
            vm.onAction(SettingsAction.UpdatesShown)
            advanceUntilIdle()

            vm.onAction(SettingsAction.UpdatesHidden)
            advanceUntilIdle()
            write.complete(Unit)
            advanceUntilIdle()

            assertEquals(manifest.versionCode, updateStore.current.promptedVersionCode)
        }

    @Test
    fun `a skipped offer is still named, marked skipped, and raises no category dot`() =
        runTest(dispatcher) {
            updateStore.setSkippedVersionCode(manifest.versionCode)

            val updates = updatesFor(UpdateState.Available(manifest))

            assertEquals(
                AvailableVersion.Offered(manifest.versionName, manifest.apk.size, skipped = true),
                updates.availableVersion,
            )
            assertEquals(downloadStep(), updates.step)
            assertFalse(updates.canSkip)
            assertFalse(updates.updateOffered)
        }

    @Test
    fun `a newer build than the skipped one is offered as usual`() =
        runTest(dispatcher) {
            updateStore.setSkippedVersionCode(manifest.versionCode - 1)

            val updates = updatesFor(UpdateState.Available(manifest))

            assertEquals(AvailableVersion.Offered(manifest.versionName, manifest.apk.size), updates.availableVersion)
            assertTrue(updates.canSkip)
            assertTrue(updates.updateOffered)
        }

    @Test
    fun `discard shows only while a verified download is staged`() =
        runTest(dispatcher) {
            mapOf(
                UpdateState.Available(manifest) to false,
                UpdateState.Downloading(manifest, fraction = 0.5f) to false,
                UpdateState.Ready(manifest, File("update.apk")) to true,
                installingWithConfirmation() to false,
                UpdateState.Failed(UpdateFailure.INSTALL_BLOCKED, manifest, staged = true) to true,
                UpdateState.Failed(UpdateFailure.NETWORK, manifest) to false,
                UpdateState.UpToDate to false,
            ).forEach { (state, canDiscard) ->
                assertEquals(canDiscard, updatesFor(state).canDiscard, "canDiscard for $state")
            }
        }

    @Test
    fun `skip shows while an offer waits for the user`() =
        runTest(dispatcher) {
            mapOf(
                UpdateState.Available(manifest) to true,
                UpdateState.Downloading(manifest, fraction = 0.5f) to false,
                UpdateState.Ready(manifest, File("update.apk")) to true,
                installingWithConfirmation() to false,
                UpdateState.Failed(UpdateFailure.NETWORK, manifest) to true,
                UpdateState.Failed(UpdateFailure.INSTALL_CONFLICT, manifest = null) to false,
                UpdateState.UpToDate to false,
            ).forEach { (state, canSkip) ->
                assertEquals(canSkip, updatesFor(state).canSkip, "canSkip for $state")
            }
        }

    @Test
    fun `DiscardUpdate and SkipUpdate reach the updater, whatever the motion`() =
        runTest(dispatcher) {
            motion.value = VehicleMotion.MOVING
            val vm = viewModel()

            vm.onAction(SettingsAction.DiscardUpdate)
            vm.onAction(SettingsAction.SkipUpdate)
            advanceUntilIdle()

            assertEquals(1, updater.discards)
            assertEquals(1, updater.skips)
        }

    @Test
    fun `CheckForUpdates asks the updater to check, whatever the motion`() =
        runTest(dispatcher) {
            motion.value = VehicleMotion.MOVING
            viewModel().onAction(SettingsAction.CheckForUpdates)
            advanceUntilIdle()
            assertEquals(1, updater.checks)
        }

    @Test
    fun `DownloadUpdate asks the updater to download, whatever the motion`() =
        runTest(dispatcher) {
            motion.value = VehicleMotion.MOVING
            viewModel().onAction(SettingsAction.DownloadUpdate)
            advanceUntilIdle()
            assertEquals(1, updater.downloads)
        }

    @Test
    fun `SetUpdateAutoCheck writes the update store and surfaces in uiState`() =
        runTest(dispatcher) {
            val vm = viewModel()
            backgroundScope.launch { vm.uiState.collect { } }
            vm.onAction(SettingsAction.SetUpdateAutoCheck(false))
            advanceUntilIdle()
            assertEquals(false, updateStore.current.autoCheck)
            assertEquals(false, vm.uiState.value.updates.autoCheck)
        }

    @Test
    fun `the updated-to notice surfaces until acknowledged`() =
        runTest(dispatcher) {
            updater.updatedTo.value = "2026.09.25-1"
            val vm = viewModel()
            backgroundScope.launch { vm.uiState.collect { } }
            advanceUntilIdle()
            assertEquals("2026.09.25-1", vm.uiState.value.updates.updatedTo)

            vm.onAction(SettingsAction.AcknowledgeUpdatedTo)
            advanceUntilIdle()
            assertNull(vm.uiState.value.updates.updatedTo)
        }

    @Test
    fun `ResetSection(UPDATES) restores the auto-check default, leaves the display store alone`() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.onAction(SettingsAction.SetUpdateAutoCheck(false))
            vm.onAction(SettingsAction.SetMapZoom(11))
            advanceUntilIdle()

            vm.onAction(SettingsAction.ResetSection(SettingsSectionId.UPDATES))
            advanceUntilIdle()

            assertEquals(UpdateSettings.Default.autoCheck, updateStore.current.autoCheck)
            // UPDATES owns no DisplayPreferences key, so the display store is untouched.
            assertEquals(11, store.settings.first().mapZoom)
        }

    // Moves one setting of each store a section owns beyond DisplayPreferences off
    // its default (the calendar store is set up per test through viewModel()).
    private suspend fun moveOtherStoresAwayFromDefault() {
        fontStore.setSource(FontSlot.LATIN, FontSource.GoogleFonts("Roboto Slab"))
        locationStore.setQuality(LocationQualitySetting.LOW_POWER)
        updateStore.setAutoCheck(false)
        navigationStore.setRerouteAutomatically(false)
    }

    private suspend fun assertOtherStoresKept() {
        assertEquals(FontSource.GoogleFonts("Roboto Slab"), fontStore.selection.first().latin)
        assertEquals(LocationQualitySetting.LOW_POWER, locationStore.settings.first().quality)
        assertEquals(false, updateStore.current.autoCheck)
        assertEquals(false, navigationStore.current.rerouteAutomatically)
    }

    // Reads the backing fields rather than a list, so a field added to a settings class later fails here until the
    // mirror test moves it off its default too.
    private fun <T : Any> assertEveryFieldOffDefault(
        changed: T,
        default: T,
    ) = changed.javaClass.declaredFields
        .filterNot { it.isSynthetic || Modifier.isStatic(it.modifiers) }
        .forEach { field ->
            field.isAccessible = true
            assertNotEquals(field.get(default), field.get(changed), "${changed.javaClass.simpleName}.${field.name}")
        }

    // The defaults, holding this state's entered values.
    private fun DisplaySettings.enteredValuesOnly() =
        DisplaySettings.Default.copy(
            googleMapsApiKey = googleMapsApiKey,
            googleMapsMapId = googleMapsMapId,
            mapCustomStyleUrl = mapCustomStyleUrl,
            mapTileHost = mapTileHost,
        )

    // This state, with the entered values back at their defaults.
    private fun DisplaySettings.withoutEnteredValues() =
        copy(
            googleMapsApiKey = DisplaySettings.Default.googleMapsApiKey,
            googleMapsMapId = DisplaySettings.Default.googleMapsMapId,
            mapCustomStyleUrl = DisplaySettings.Default.mapCustomStyleUrl,
            mapTileHost = DisplaySettings.Default.mapTileHost,
        )

    // Subscribes (WhileUiSubscribed runs the combine only while collected), stages
    // [state] and returns the section's state once it has settled.
    private fun TestScope.updatesFor(state: UpdateState): UpdatesUiState {
        updater.state.value = state
        val vm = viewModel()
        backgroundScope.launch { vm.uiState.collect { } }
        advanceUntilIdle()
        return vm.uiState.value.updates
    }

    // Every install request [vm] makes from now on. Collected unconfined, so a
    // request lands at once: advanceUntilIdle does not wait for background work.
    private fun TestScope.installRequestsOf(vm: SettingsViewModel): List<SettingsAction.InstallOneTapUpdate> =
        mutableListOf<SettingsAction.InstallOneTapUpdate>().also { requests ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.installRequests.toList(requests) }
        }

    // Starts the one-tap update on an offer and lets its download begin; returns
    // the install requests [vm] makes from then on.
    private fun TestScope.startedOneTapUpdate(
        vm: SettingsViewModel = viewModel(),
    ): List<SettingsAction.InstallOneTapUpdate> {
        val requests = installRequestsOf(vm)
        updater.state.value = UpdateState.Available(manifest)
        vm.onAction(SettingsAction.StartUpdate)
        advanceUntilIdle()
        updater.state.value = UpdateState.Downloading(manifest, fraction = 0.5f)
        advanceUntilIdle()
        return requests
    }

    // The one-tap update's first step on [manifest].
    private fun downloadStep(
        grantDeclined: Boolean = false,
        downloadOnly: Boolean = false,
    ) = UpdateStep.Download(manifest.versionName, manifest.apk.size, grantDeclined, downloadOnly)

    private fun installingWithConfirmation() =
        UpdateState.Installing(manifest, sessionId = SESSION_ID, confirmation = FakeInstallConfirmation())

    private fun viewModel(
        calendarPrefs: FakeCalendarPreferencesStore = FakeCalendarPreferencesStore(),
        availableCalendars: CalendarCatalogState = CalendarCatalogState(hasAccess = true, calendars = emptyList()),
        updaterPort: UpdaterPort = updater,
        offlineRegionsAvailable: Boolean = false,
        routingData: Flow<RoutingDataSummary?> = flowOf(null),
        speechAvailability: suspend () -> SpeechAvailability? = { null },
    ) = fakeSettingsViewModel(
        displayPreferences = store,
        fontPreferences = fontStore,
        locationPreferences = locationStore,
        calendarPreferences = calendarPrefs,
        dockPreferences = dockStore,
        availableCalendars = availableCalendars,
        updater = updaterPort,
        updatePreferences = updateStore,
        motion = motion,
        navigationPreferences = navigationStore,
        offlineRegionsAvailable = offlineRegionsAvailable,
        ioDispatcher = dispatcher,
        routingData = routingData,
        speechAvailability = speechAvailability,
    )

    private companion object {
        const val ATTEMPT_MS = 1_790_000_000_000L
        const val SESSION_ID = 7
    }
}
