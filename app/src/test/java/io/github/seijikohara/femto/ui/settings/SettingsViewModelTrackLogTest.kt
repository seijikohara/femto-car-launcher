package io.github.seijikohara.femto.ui.settings

import android.net.Uri
import io.github.seijikohara.femto.data.location.TrackRetentionSetting
import io.github.seijikohara.femto.testfixtures.FakeLocationSettingsStore
import io.github.seijikohara.femto.testfixtures.FakeTrackLogPort
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.fakeSettingsViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

// Robolectric (unlike the sibling pure-JVM SettingsViewModelTest) because
// SettingsAction.ExportTrackLog carries a real android.net.Uri.
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SettingsViewModelTrackLogTest {
    private val locationStore = FakeLocationSettingsStore()
    private val trackLog = FakeTrackLogPort()
    private val dispatcher = StandardTestDispatcher()

    @get:Rule
    val mainRule = MainDispatcherRule(dispatcher)

    private fun viewModel() =
        fakeSettingsViewModel(locationPreferences = locationStore, trackLog = trackLog, ioDispatcher = dispatcher)

    @Test
    fun `persists the track recording toggle and retention`() =
        runTest {
            val vm = viewModel()
            vm.onAction(SettingsAction.SetTrackRecording(false))
            vm.onAction(SettingsAction.SetTrackRetention(TrackRetentionSetting.DAYS_30))
            advanceUntilIdle()

            val settings = locationStore.settings.first()
            assertEquals(false, settings.trackRecordingEnabled)
            assertEquals(TrackRetentionSetting.DAYS_30, settings.trackRetention)
        }

    @Test
    fun `export success reports the exported point count`() =
        runTest {
            trackLog.exportResult = 1_234L
            val vm = viewModel()
            vm.onAction(SettingsAction.ExportTrackLog(Uri.parse("content://test/track.gpx")))
            advanceUntilIdle()

            // first { } rather than first(): the stateIn seed (Idle) is what a
            // plain first() returns before the upstream combine ever runs.
            val exported = vm.uiState.first { it.trackExport != TrackExportState.Idle }
            assertEquals(TrackExportState.Done(1_234L), exported.trackExport)
            assertEquals(1, trackLog.exportedTo.size)
        }

    @Test
    fun `export failure reports Failed`() =
        runTest {
            trackLog.exportResult = null
            val vm = viewModel()
            vm.onAction(SettingsAction.ExportTrackLog(Uri.parse("content://test/track.gpx")))
            advanceUntilIdle()

            val exported = vm.uiState.first { it.trackExport != TrackExportState.Idle }
            assertEquals(TrackExportState.Failed, exported.trackExport)
        }

    // A summary of an export from before the clear would misdescribe the now-empty history.
    @Test
    fun `clear history delegates to the port`() =
        runTest {
            trackLog.exportResult = 1_234L
            val vm = viewModel()
            backgroundScope.launch { vm.uiState.collect { } }
            vm.onAction(SettingsAction.ExportTrackLog(Uri.parse("content://test/track.gpx")))
            advanceUntilIdle()
            assertEquals(TrackExportState.Done(1_234L), vm.uiState.value.trackExport)

            vm.onAction(SettingsAction.ClearTrackHistory)
            advanceUntilIdle()

            assertEquals(1, trackLog.clearCalls)
            assertEquals(TrackExportState.Idle, vm.uiState.value.trackExport)
        }
}
