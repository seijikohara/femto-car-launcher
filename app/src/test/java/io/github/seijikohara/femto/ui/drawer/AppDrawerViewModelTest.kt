package io.github.seijikohara.femto.ui.drawer

import app.cash.turbine.test
import io.github.seijikohara.femto.data.apps.DrawerIconSize
import io.github.seijikohara.femto.data.apps.DrawerLayout
import io.github.seijikohara.femto.testfixtures.FakeDrawerSettingsStore
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

// Content(emptyList()) is the legitimate "no apps installed" success state, so
// the transitions are assertable without constructing AppEntry (whose Bitmap
// icon needs an Android runtime).
@OptIn(ExperimentalCoroutinesApi::class)
class AppDrawerViewModelTest {
    @get:Rule
    val mainRule = MainDispatcherRule(UnconfinedTestDispatcher())

    @Test
    fun `refresh emits content when the query succeeds`() =
        runTest {
            val viewModel = AppDrawerViewModel(queryApps = { emptyList() }, drawerSettings = FakeDrawerSettingsStore())
            viewModel.uiState.test {
                assertEquals(AppDrawerUiState.Loading, awaitItem().apps)

                viewModel.onAction(AppDrawerAction.Refresh)

                assertEquals(AppDrawerUiState.Content(emptyList()), awaitItem().apps)
            }
        }

    @Test
    fun `refresh emits error when the query throws`() =
        runTest {
            val viewModel =
                AppDrawerViewModel(queryApps = { error("pm died") }, drawerSettings = FakeDrawerSettingsStore())
            viewModel.uiState.test {
                assertEquals(AppDrawerUiState.Loading, awaitItem().apps)

                viewModel.onAction(AppDrawerAction.Refresh)

                assertIs<AppDrawerUiState.Error>(awaitItem().apps)
            }
        }

    @Test
    fun `retry after an error flips back through loading to content`() =
        runTest {
            var failOnce = true
            val viewModel =
                AppDrawerViewModel(
                    queryApps = {
                        if (failOnce) {
                            failOnce = false
                            error("pm died")
                        } else {
                            emptyList()
                        }
                    },
                    drawerSettings = FakeDrawerSettingsStore(),
                )
            viewModel.uiState.test {
                assertEquals(AppDrawerUiState.Loading, awaitItem().apps)

                viewModel.onAction(AppDrawerAction.Refresh)
                assertIs<AppDrawerUiState.Error>(awaitItem().apps)

                viewModel.onAction(AppDrawerAction.Refresh)
                assertEquals(AppDrawerUiState.Loading, awaitItem().apps)
                assertEquals(AppDrawerUiState.Content(emptyList()), awaitItem().apps)
            }
        }

    @Test
    fun `the state carries the stored layout, icon size, pins and hidden apps`() =
        runTest {
            val store =
                FakeDrawerSettingsStore().apply {
                    setLayout(DrawerLayout.LIST)
                    setIconSize(DrawerIconSize.LARGE)
                    setPinnedOrder(listOf("com.maps/.Main", "com.music/.Main"))
                    toggleHidden("com.clock/.Main")
                }
            val viewModel = AppDrawerViewModel(queryApps = { emptyList() }, drawerSettings = store)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

            assertEquals(
                DrawerOptions(
                    layout = DrawerLayout.LIST,
                    iconSize = DrawerIconSize.LARGE,
                    pinned = listOf("com.maps/.Main", "com.music/.Main"),
                    hidden = setOf("com.clock/.Main"),
                ),
                viewModel.uiState.value.options,
            )
        }

    @Test
    fun `a stored option change reaches the open panel`() =
        runTest {
            val store = FakeDrawerSettingsStore()
            val viewModel = AppDrawerViewModel(queryApps = { emptyList() }, drawerSettings = store)
            viewModel.uiState.test {
                assertEquals(DrawerOptions.Default, awaitItem().options)

                store.setIconSize(DrawerIconSize.SMALL)

                assertEquals(DrawerOptions.Default.copy(iconSize = DrawerIconSize.SMALL), awaitItem().options)
            }
        }

    @Test
    fun `ToggleLayout stores the layout the panel does not show`() =
        runTest {
            val store = FakeDrawerSettingsStore()
            val viewModel = AppDrawerViewModel(queryApps = { emptyList() }, drawerSettings = store)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

            viewModel.onAction(AppDrawerAction.ToggleLayout)
            assertEquals(DrawerLayout.LIST, store.layout.first())

            viewModel.onAction(AppDrawerAction.ToggleLayout)
            assertEquals(DrawerLayout.GRID, store.layout.first())
        }

    @Test
    fun `SelectIconSize stores the preset`() =
        runTest {
            val store = FakeDrawerSettingsStore()
            val viewModel = AppDrawerViewModel(queryApps = { emptyList() }, drawerSettings = store)

            viewModel.onAction(AppDrawerAction.SelectIconSize(DrawerIconSize.EXTRA_LARGE))

            assertEquals(DrawerIconSize.EXTRA_LARGE, store.iconSize.first())
        }

    @Test
    fun `ReorderPins stores the new dock order`() =
        runTest {
            val store = FakeDrawerSettingsStore().apply { setPinnedOrder(listOf("com.maps/.Main", "com.music/.Main")) }
            val viewModel = AppDrawerViewModel(queryApps = { emptyList() }, drawerSettings = store)

            viewModel.onAction(AppDrawerAction.ReorderPins(listOf("com.music/.Main", "com.maps/.Main")))

            assertEquals(listOf("com.music/.Main", "com.maps/.Main"), store.pinned.first())
        }
}
