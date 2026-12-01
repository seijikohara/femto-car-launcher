package io.github.seijikohara.femto.ui.drawer

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import io.github.seijikohara.femto.data.apps.DrawerIconSize
import io.github.seijikohara.femto.data.apps.DrawerLayout
import io.github.seijikohara.femto.data.common.UI_SUBSCRIPTION_GRACE_MS
import io.github.seijikohara.femto.testfixtures.FakeAppQuery
import io.github.seijikohara.femto.testfixtures.FakeDrawerSettingsStore
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.appDrawerViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
            val viewModel = appDrawerViewModel(queryApps = { emptyList() }, drawerSettings = FakeDrawerSettingsStore())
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
                appDrawerViewModel(queryApps = { error("pm died") }, drawerSettings = FakeDrawerSettingsStore())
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
                appDrawerViewModel(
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
    fun `a reopen that refreshes before it subscribes queries the apps once`() =
        runTest {
            val appQuery = FakeAppQuery()
            val viewModel = appDrawerViewModel(queryApps = appQuery::query, drawerSettings = FakeDrawerSettingsStore())
            openOnceAndStop(viewModel, appQuery)

            // The open's Refresh starts a query; the upstream restart that the
            // subscription brings joins it.
            viewModel.onAction(AppDrawerAction.Refresh)
            viewModel.uiState.test {
                assertEquals(AppDrawerUiState.Content(emptyList()), awaitItem().apps)
                appQuery.answer(emptyList())
            }

            assertEquals(2, appQuery.calls)
        }

    @Test
    fun `a reopen that subscribes before it refreshes queries the apps once`() =
        runTest {
            val appQuery = FakeAppQuery()
            val viewModel = appDrawerViewModel(queryApps = appQuery::query, drawerSettings = FakeDrawerSettingsStore())
            openOnceAndStop(viewModel, appQuery)

            // The upstream restart starts a query; the open's Refresh joins it.
            viewModel.uiState.test {
                assertEquals(AppDrawerUiState.Content(emptyList()), awaitItem().apps)
                viewModel.onAction(AppDrawerAction.Refresh)
                appQuery.answer(emptyList())
            }

            assertEquals(2, appQuery.calls)
        }

    @Test
    fun `a retry that joins a package change's query shows Error when that query fails`() =
        runTest {
            val appQuery = FakeAppQuery()
            val packageChanges = MutableSharedFlow<Unit>()
            val viewModel =
                appDrawerViewModel(
                    queryApps = appQuery::query,
                    drawerSettings = FakeDrawerSettingsStore(),
                    packageChanges = packageChanges,
                )
            viewModel.uiState.test {
                showErrorAfterFirstQuery(viewModel, appQuery)

                // A package change re-queries from Error; the retry tapped
                // meanwhile shows Loading and joins that query.
                packageChanges.emit(Unit)
                viewModel.onAction(AppDrawerAction.Refresh)
                assertEquals(AppDrawerUiState.Loading, awaitItem().apps)
                appQuery.fail()

                assertEquals(AppDrawerUiState.Error, awaitItem().apps)
            }
            assertEquals(2, appQuery.calls)
        }

    @Test
    fun `a retry that joins a package change's query shows the list when that query succeeds`() =
        runTest {
            val appQuery = FakeAppQuery()
            val packageChanges = MutableSharedFlow<Unit>()
            val viewModel =
                appDrawerViewModel(
                    queryApps = appQuery::query,
                    drawerSettings = FakeDrawerSettingsStore(),
                    packageChanges = packageChanges,
                )
            viewModel.uiState.test {
                showErrorAfterFirstQuery(viewModel, appQuery)

                packageChanges.emit(Unit)
                viewModel.onAction(AppDrawerAction.Refresh)
                assertEquals(AppDrawerUiState.Loading, awaitItem().apps)
                appQuery.answer(emptyList())

                assertEquals(AppDrawerUiState.Content(emptyList()), awaitItem().apps)
            }
            assertEquals(2, appQuery.calls)
        }

    @Test
    fun `a panel left open on an error re-queries the apps in place on its return`() =
        runTest {
            val appQuery = FakeAppQuery()
            val viewModel = appDrawerViewModel(queryApps = appQuery::query, drawerSettings = FakeDrawerSettingsStore())
            viewModel.uiState.test { showErrorAfterFirstQuery(viewModel, appQuery) }

            // The launcher stays stopped past the grace, and the panel, still
            // composed, sends no Refresh on its return.
            advanceTimeBy(UI_SUBSCRIPTION_GRACE_MS + 1)
            viewModel.uiState.test {
                assertEquals(AppDrawerUiState.Error, awaitItem().apps)
                assertEquals(2, appQuery.calls)
                expectNoEvents()

                appQuery.answer(emptyList())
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
            val viewModel = appDrawerViewModel(queryApps = { emptyList() }, drawerSettings = store)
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
            val viewModel = appDrawerViewModel(queryApps = { emptyList() }, drawerSettings = store)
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
            val viewModel = appDrawerViewModel(queryApps = { emptyList() }, drawerSettings = store)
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
            val viewModel = appDrawerViewModel(queryApps = { emptyList() }, drawerSettings = store)

            viewModel.onAction(AppDrawerAction.SelectIconSize(DrawerIconSize.EXTRA_LARGE))

            assertEquals(DrawerIconSize.EXTRA_LARGE, store.iconSize.first())
        }

    @Test
    fun `ReorderPins stores the new dock order`() =
        runTest {
            val store = FakeDrawerSettingsStore().apply { setPinnedOrder(listOf("com.maps/.Main", "com.music/.Main")) }
            val viewModel = appDrawerViewModel(queryApps = { emptyList() }, drawerSettings = store)

            viewModel.onAction(AppDrawerAction.ReorderPins(listOf("com.music/.Main", "com.maps/.Main")))

            assertEquals(listOf("com.music/.Main", "com.maps/.Main"), store.pinned.first())
        }

    // The first open shows the list, then the panel closes for longer than
    // the grace, which stops the shared upstream.
    private suspend fun TestScope.openOnceAndStop(
        viewModel: AppDrawerViewModel,
        appQuery: FakeAppQuery,
    ) {
        viewModel.uiState.test {
            assertEquals(AppDrawerUiState.Loading, awaitItem().apps)
            viewModel.onAction(AppDrawerAction.Refresh)
            appQuery.answer(emptyList())
            assertEquals(AppDrawerUiState.Content(emptyList()), awaitItem().apps)
        }
        advanceTimeBy(UI_SUBSCRIPTION_GRACE_MS + 1)
    }

    private suspend fun ReceiveTurbine<AppsPanelUiState>.showErrorAfterFirstQuery(
        viewModel: AppDrawerViewModel,
        appQuery: FakeAppQuery,
    ) {
        assertEquals(AppDrawerUiState.Loading, awaitItem().apps)
        viewModel.onAction(AppDrawerAction.Refresh)
        appQuery.fail()
        assertEquals(AppDrawerUiState.Error, awaitItem().apps)
    }
}
