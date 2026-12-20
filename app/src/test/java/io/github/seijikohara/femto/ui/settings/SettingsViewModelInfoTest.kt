package io.github.seijikohara.femto.ui.settings

import io.github.seijikohara.femto.data.display.InfoCardSlot
import io.github.seijikohara.femto.data.infopanel.SourceApproval
import io.github.seijikohara.femto.testfixtures.FakeDisplaySettingsStore
import io.github.seijikohara.femto.testfixtures.FakeInfoSourcesPort
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.fakeKnownInfoSource
import io.github.seijikohara.femto.testfixtures.fakeSettingsViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

// The Panels category's info card switch and its list of sources. Pure JVM: the display store and the info panel's
// sources are in-memory fakes.
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelInfoTest {
    private val dispatcher = StandardTestDispatcher()

    @get:Rule
    val mainRule = MainDispatcherRule(dispatcher)

    private val store = FakeDisplaySettingsStore()
    private val sources = FakeInfoSourcesPort(listOf(fakeKnownInfoSource()))

    @Test
    fun `SetShowInfo writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetShowInfo(true))
            advanceUntilIdle()

            assertEquals(true, store.settings.first().showInfo)
        }

    @Test
    fun `SetInfoSlot writes the value to the store`() =
        runTest(dispatcher) {
            viewModel().onAction(SettingsAction.SetInfoSlot(InfoCardSlot.LEADING))
            advanceUntilIdle()

            assertEquals(InfoCardSlot.LEADING, store.settings.first().infoSlot)
        }

    @Test
    fun `the state lists every known info source`() =
        runTest(dispatcher) {
            val vm = viewModel()
            subscribe(vm)
            advanceUntilIdle()

            assertEquals(listOf(fakeKnownInfoSource()), vm.uiState.value.infoSources)
        }

    @Test
    fun `SetInfoSourceApproval hands the decision to the info panel`() =
        runTest(dispatcher) {
            val vm = viewModel()
            subscribe(vm)

            vm.onAction(
                SettingsAction.SetInfoSourceApproval(fakeKnownInfoSource().packageName, SourceApproval.APPROVED),
            )
            advanceUntilIdle()

            assertEquals(
                SourceApproval.APPROVED,
                vm.uiState.value.infoSources
                    .single()
                    .approval,
            )
        }

    private fun TestScope.subscribe(vm: SettingsViewModel) {
        backgroundScope.launch { vm.uiState.collect {} }
    }

    private fun viewModel() =
        fakeSettingsViewModel(displayPreferences = store, infoSources = sources, ioDispatcher = dispatcher)
}
