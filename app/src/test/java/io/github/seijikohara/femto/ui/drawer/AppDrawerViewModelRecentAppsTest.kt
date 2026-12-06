package io.github.seijikohara.femto.ui.drawer

import app.cash.turbine.test
import io.github.seijikohara.femto.data.apps.AppEntry
import io.github.seijikohara.femto.data.common.UI_SUBSCRIPTION_GRACE_MS
import io.github.seijikohara.femto.testfixtures.FakeAppQuery
import io.github.seijikohara.femto.testfixtures.FakeDrawerSettingsStore
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.appDrawerViewModel
import io.github.seijikohara.femto.testfixtures.fakeAppEntry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Exercises [AppDrawerViewModel]'s recentApps resolution against real
 * [AppEntry] objects (which need a real [android.graphics.Bitmap], hence
 * Robolectric), and the actions keyed by a real [android.content.ComponentName]
 * — [AppDrawerViewModelTest] deliberately avoids that runtime cost and covers
 * the Loading/Content/Error apps-query transitions, the stored options and the
 * option writes keyed by plain values.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AppDrawerViewModelRecentAppsTest {
    private val maps = fakeAppEntry(packageName = "com.maps", className = ".Main", label = "Maps")
    private val music = fakeAppEntry(packageName = "com.music", className = ".Main", label = "Music")

    @get:Rule
    val mainRule = MainDispatcherRule(UnconfinedTestDispatcher())

    @Test
    fun `content resolves recentApps in recency order and drops an uninstalled entry`() =
        runTest {
            val recent = MutableStateFlow(listOf("com.music/.Main", "com.stale/.Gone", "com.maps/.Main"))
            val viewModel = appDrawerViewModel(
                queryApps = { listOf(maps, music) },
                drawerSettings = FakeDrawerSettingsStore(),
                recentComponents = recent,
            )

            viewModel.uiState.test {
                assertEquals(AppDrawerUiState.Loading, awaitItem().apps)

                viewModel.onAction(AppDrawerAction.Refresh)

                val content = assertIs<AppDrawerUiState.Content>(awaitItem().apps)
                assertEquals(listOf(music, maps), content.recentApps)
            }
        }

    @Test
    fun `a later launch-history emission updates recentApps without a new apps query`() =
        runTest {
            var queryCount = 0
            val recent = MutableStateFlow(listOf("com.maps/.Main"))
            val viewModel =
                appDrawerViewModel(
                    queryApps = {
                        queryCount++
                        listOf(maps, music)
                    },
                    drawerSettings = FakeDrawerSettingsStore(),
                    recentComponents = recent,
                )

            viewModel.uiState.test {
                assertEquals(AppDrawerUiState.Loading, awaitItem().apps)

                viewModel.onAction(AppDrawerAction.Refresh)
                val firstContent = assertIs<AppDrawerUiState.Content>(awaitItem().apps)
                assertEquals(listOf(maps), firstContent.recentApps)

                // Simulate a launch from the same open sheet: the store's flow
                // emits a new order, and Content updates in place.
                recent.value = listOf("com.music/.Main", "com.maps/.Main")
                val secondContent = assertIs<AppDrawerUiState.Content>(awaitItem().apps)
                assertEquals(listOf(music, maps), secondContent.recentApps)
                assertEquals(listOf(maps, music), secondContent.apps)
            }
            assertEquals(1, queryCount)
        }

    @Test
    fun `content starts with no recent apps when the launch history is empty`() =
        runTest {
            val viewModel =
                appDrawerViewModel(queryApps = { listOf(maps, music) }, drawerSettings = FakeDrawerSettingsStore())

            viewModel.uiState.test {
                assertEquals(AppDrawerUiState.Loading, awaitItem().apps)

                viewModel.onAction(AppDrawerAction.Refresh)

                val content = assertIs<AppDrawerUiState.Content>(awaitItem().apps)
                assertEquals(emptyList(), content.recentApps)
            }
        }

    @Test
    fun `Launch records the launch in recent history when launchApp resolves`() =
        runTest {
            val recorded = mutableListOf<String>()
            val viewModel =
                appDrawerViewModel(
                    queryApps = { listOf(maps) },
                    drawerSettings = FakeDrawerSettingsStore(),
                    launchApp = { true },
                    recordLaunch = { recorded += it },
                )

            viewModel.onAction(AppDrawerAction.Launch(maps.componentName))

            assertEquals(listOf(maps.componentName.flattenToString()), recorded)
        }

    @Test
    fun `OpenAppInfo invokes the app-details seam`() =
        runTest {
            val opened = mutableListOf<android.content.ComponentName>()
            val viewModel = appDrawerViewModel(
                queryApps = { listOf(maps) },
                drawerSettings = FakeDrawerSettingsStore(),
                openAppInfo = opened::add,
            )

            viewModel.onAction(AppDrawerAction.OpenAppInfo(maps.componentName))

            assertEquals(listOf(maps.componentName), opened)
        }

    @Test
    fun `RequestUninstall invokes the uninstall seam`() =
        runTest {
            val requested = mutableListOf<android.content.ComponentName>()
            val viewModel = appDrawerViewModel(
                queryApps = { listOf(maps) },
                drawerSettings = FakeDrawerSettingsStore(),
                requestUninstall = requested::add,
            )

            viewModel.onAction(AppDrawerAction.RequestUninstall(maps.componentName))

            assertEquals(listOf(maps.componentName), requested)
        }

    @Test
    fun `a package change re-queries apps in place without a loading flash`() =
        runTest {
            var queryCount = 0
            val packageChanges = MutableSharedFlow<Unit>()
            val viewModel =
                appDrawerViewModel(
                    queryApps = {
                        queryCount++
                        if (queryCount == 1) listOf(maps) else listOf(maps, music)
                    },
                    drawerSettings = FakeDrawerSettingsStore(),
                    packageChanges = packageChanges,
                )

            // Collect while asserting, as the open panel does: the ViewModel
            // reads package changes only while its state has a subscriber.
            viewModel.uiState.test {
                assertEquals(AppDrawerUiState.Loading, awaitItem().apps)
                viewModel.onAction(AppDrawerAction.Refresh)
                assertEquals(listOf(maps), assertIs<AppDrawerUiState.Content>(awaitItem().apps).apps)

                // An uninstall (or install) landing while the panel is open:
                // the next emission is the refreshed Content directly — a
                // Loading flash here would blank the grid and reset scroll.
                packageChanges.emit(Unit)
                assertEquals(listOf(maps, music), assertIs<AppDrawerUiState.Content>(awaitItem().apps).apps)
            }
            assertEquals(2, queryCount)
        }

    @Test
    fun `package changes during a query get one more query that reads the newer list`() =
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
                assertEquals(AppDrawerUiState.Loading, awaitItem().apps)
                viewModel.onAction(AppDrawerAction.Refresh)

                // Two installs land while the open's query runs: it may have
                // read the list before them.
                packageChanges.emit(Unit)
                packageChanges.emit(Unit)
                appQuery.answer(listOf(maps))
                assertEquals(listOf(maps), assertIs<AppDrawerUiState.Content>(awaitItem().apps).apps)

                appQuery.answer(listOf(maps, music))
                assertEquals(listOf(maps, music), assertIs<AppDrawerUiState.Content>(awaitItem().apps).apps)
            }
            assertEquals(2, appQuery.calls)
        }

    @Test
    fun `a panel left open while the launcher was stopped re-queries the apps in place on its return`() =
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
                assertEquals(AppDrawerUiState.Loading, awaitItem().apps)
                viewModel.onAction(AppDrawerAction.Refresh)
                appQuery.answer(listOf(maps))
                assertEquals(listOf(maps), assertIs<AppDrawerUiState.Content>(awaitItem().apps).apps)
            }

            // The launcher stays stopped past the grace, so nothing collects
            // the install of music, and the panel, still composed, sends no
            // Refresh on its return.
            advanceTimeBy(UI_SUBSCRIPTION_GRACE_MS + 1)
            viewModel.uiState.test {
                assertEquals(listOf(maps), assertIs<AppDrawerUiState.Content>(awaitItem().apps).apps)
                assertEquals(2, appQuery.calls)
                expectNoEvents()

                appQuery.answer(listOf(maps, music))
                assertEquals(listOf(maps, music), assertIs<AppDrawerUiState.Content>(awaitItem().apps).apps)
            }
        }

    @Test
    fun `a reopen shows the cached list until the refreshed one replaces it`() =
        runTest {
            val appQuery = FakeAppQuery()
            val viewModel = appDrawerViewModel(queryApps = appQuery::query, drawerSettings = FakeDrawerSettingsStore())
            viewModel.uiState.test {
                assertEquals(AppDrawerUiState.Loading, awaitItem().apps)
                viewModel.onAction(AppDrawerAction.Refresh)
                appQuery.answer(listOf(maps))
                assertEquals(listOf(maps), assertIs<AppDrawerUiState.Content>(awaitItem().apps).apps)
            }

            viewModel.uiState.test {
                assertEquals(listOf(maps), assertIs<AppDrawerUiState.Content>(awaitItem().apps).apps)
                viewModel.onAction(AppDrawerAction.Refresh)
                expectNoEvents()

                appQuery.answer(listOf(maps, music))
                assertEquals(listOf(maps, music), assertIs<AppDrawerUiState.Content>(awaitItem().apps).apps)
            }
            assertEquals(2, appQuery.calls)
        }

    @Test
    fun `Launch does not record when launchApp fails to resolve`() =
        runTest {
            val recorded = mutableListOf<String>()
            var attempted: android.content.ComponentName? = null
            val viewModel =
                appDrawerViewModel(
                    queryApps = { listOf(maps) },
                    drawerSettings = FakeDrawerSettingsStore(),
                    launchApp = { component ->
                        attempted = component
                        false
                    },
                    recordLaunch = { recorded += it },
                )

            viewModel.onAction(AppDrawerAction.Launch(maps.componentName))

            // A stale tile never opened anything worth surfacing again.
            assertEquals(maps.componentName, attempted)
            assertEquals(emptyList(), recorded)
        }

    @Test
    fun `TogglePin stores the flattened component in the dock`() =
        runTest {
            val store = FakeDrawerSettingsStore()
            val viewModel = appDrawerViewModel(queryApps = { listOf(maps) }, drawerSettings = store)

            viewModel.onAction(AppDrawerAction.TogglePin(maps.componentName))

            assertEquals(listOf("com.maps/.Main"), store.pinned.first())
        }

    @Test
    fun `ToggleHide stores the flattened component as hidden`() =
        runTest {
            val store = FakeDrawerSettingsStore()
            val viewModel = appDrawerViewModel(queryApps = { listOf(maps) }, drawerSettings = store)

            viewModel.onAction(AppDrawerAction.ToggleHide(maps.componentName))

            assertEquals(setOf("com.maps/.Main"), store.hidden.first())
        }
}
