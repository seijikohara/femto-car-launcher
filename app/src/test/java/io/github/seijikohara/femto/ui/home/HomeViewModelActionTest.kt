@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.ui.home

import android.content.Intent
import io.github.seijikohara.femto.data.display.DisplaySettings
import io.github.seijikohara.femto.data.dock.DockNavId
import io.github.seijikohara.femto.data.dock.DockSettingsStore
import io.github.seijikohara.femto.data.dock.DockStatusId
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.testfixtures.FakeDisplaySettingsStore
import io.github.seijikohara.femto.testfixtures.FakeDockSettingsStore
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.testfixtures.TokyoStation
import io.github.seijikohara.femto.testfixtures.assertEvent
import io.github.seijikohara.femto.testfixtures.stubViewModel
import io.github.seijikohara.femto.ui.home.components.AppsBarShortcut
import io.github.seijikohara.femto.ui.home.components.DockConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import kotlin.test.assertEquals

/** Each action that only asks the activity for something emits the one event that asks it. */
@RunWith(ParameterizedRobolectricTestRunner::class)
internal class HomeViewModelActionTest(
    private val row: ActionEvent,
) {
    @get:Rule
    val mainRule = MainDispatcherRule(UnconfinedTestDispatcher())

    @Test
    fun `onAction emits the action's event`() =
        runTest {
            stubViewModel().assertEvent(action = row.action, expected = row.expected)
        }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun rows(): List<Array<Any>> =
            listOf(
                ActionEvent(
                    "onAction OpenMaps emits LaunchAppCategory APP_MAPS",
                    action = HomeAction.OpenMaps,
                    expected = HomeEvent.LaunchAppCategory(Intent.CATEGORY_APP_MAPS),
                ),
                ActionEvent(
                    "onAction Navigate with a typed query emits LaunchDestination for the query",
                    action = HomeAction.Navigate(PlaceTarget.Query("1st & Pike")),
                    expected = HomeEvent.LaunchDestination(PlaceTarget.Query("1st & Pike"), label = ""),
                ),
                TokyoStation.let { point ->
                    ActionEvent(
                        "onAction Navigate with a saved place emits LaunchDestination carrying its label",
                        action = HomeAction.Navigate(point, label = "Home"),
                        expected = HomeEvent.LaunchDestination(point, label = "Home"),
                    )
                },
                ActionEvent(
                    "onAction Shortcut Music emits LaunchAppCategory APP_MUSIC",
                    action = HomeAction.Shortcut(AppsBarShortcut.Music),
                    expected = HomeEvent.LaunchAppCategory(Intent.CATEGORY_APP_MUSIC),
                ),
                ActionEvent(
                    "onAction Shortcut Phone emits LaunchDialer, not a contacts category",
                    action = HomeAction.Shortcut(AppsBarShortcut.Phone),
                    expected = HomeEvent.LaunchDialer,
                ),
                ActionEvent(
                    "onAction OpenBrowser emits LaunchAppCategory APP_BROWSER",
                    action = HomeAction.OpenBrowser,
                    expected = HomeEvent.LaunchAppCategory(Intent.CATEGORY_APP_BROWSER),
                ),
                ActionEvent(
                    "onAction OpenCalendar emits LaunchAppCategory APP_CALENDAR",
                    action = HomeAction.OpenCalendar,
                    expected = HomeEvent.LaunchAppCategory(Intent.CATEGORY_APP_CALENDAR),
                ),
                ActionEvent(
                    "onAction OpenWeather emits LaunchAppCategory APP_WEATHER",
                    action = HomeAction.OpenWeather,
                    expected = HomeEvent.LaunchAppCategory(Intent.CATEGORY_APP_WEATHER),
                ),
                ActionEvent(
                    "onAction OpenSettings emits OpenInAppSettings",
                    action = HomeAction.OpenSettings,
                    expected = HomeEvent.OpenInAppSettings(),
                ),
                ActionEvent(
                    "onAction OpenLicenses emits OpenLicenses",
                    action = HomeAction.OpenLicenses,
                    expected = HomeEvent.OpenLicenses,
                ),
                ActionEvent(
                    "onAction OpenAssistant emits OpenAssistant",
                    action = HomeAction.OpenAssistant,
                    expected = HomeEvent.OpenAssistant,
                ),
                ActionEvent(
                    "onAction ConnectMusicPlayer emits OpenNotificationListenerSettings",
                    action = HomeAction.ConnectMusicPlayer,
                    expected = HomeEvent.OpenNotificationListenerSettings,
                ),
            ).map { arrayOf<Any>(it) }
    }
}

/** Each action that changes a stored dashboard setting writes it to its store; both stores are read back. */
@RunWith(ParameterizedRobolectricTestRunner::class)
internal class HomeViewModelStoreWriteTest(
    private val row: StoreWrite,
) {
    @get:Rule
    val mainRule = MainDispatcherRule(UnconfinedTestDispatcher())

    @Test
    fun `onAction writes the action's change to its store and nothing else`() =
        runTest {
            val displayStore = FakeDisplaySettingsStore()
            val dockStore = FakeDockSettingsStore().apply { row.dockBefore(this) }

            stubViewModel(displayStore = displayStore, dockStore = dockStore).onAction(row.action)

            assertEquals(row.display to row.dock, displayStore.settings.first() to dockStore.config())
        }

    // The whole dock layout a store holds, so a test sees a write to the wrong part of it as well as a missing one.
    private suspend fun DockSettingsStore.config(): DockConfig =
        DockConfig(navOrder.first(), navHidden.first(), statusOrder.first(), statusHidden.first())

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun rows(): List<Array<Any>> =
            listOf(
                StoreWrite(
                    "onAction AdjustMapZoom steps the stored zoom by the delta",
                    action = HomeAction.AdjustMapZoom(-1),
                    display = DisplaySettings.Default.copy(mapZoom = DisplaySettings.Default.mapZoom - 1),
                ),
                StoreWrite(
                    "onAction ToggleMapNorthUp flips the stored north-up",
                    action = HomeAction.ToggleMapNorthUp,
                    display = DisplaySettings.Default.copy(mapNorthUp = !DisplaySettings.Default.mapNorthUp),
                ),
                DockNavId.entries.reversed().let { order ->
                    StoreWrite(
                        "SetDockNavOrder writes the same order to the dock store",
                        action = HomeAction.SetDockNavOrder(order),
                        dock = DockConfig(navOrder = order),
                    )
                },
                StoreWrite(
                    "onAction HideDockNav hides the same id in the dock store",
                    action = HomeAction.HideDockNav(DockNavId.MUSIC),
                    dock = DockConfig(navHidden = setOf(DockNavId.MUSIC)),
                ),
                StoreWrite(
                    "onAction MoveDockStatus moves the same id in the dock store's status order",
                    action = HomeAction.MoveDockStatus(DockStatusId.WIFI, 1),
                    dock =
                        DockConfig(
                            statusOrder =
                                listOf(
                                    DockStatusId.CELLULAR,
                                    DockStatusId.BLUETOOTH,
                                    DockStatusId.WIFI,
                                    DockStatusId.GPS,
                                    DockStatusId.BATTERY,
                                ),
                        ),
                ),
                StoreWrite(
                    "onAction HideDockStatus hides the same id in the dock store",
                    action = HomeAction.HideDockStatus(DockStatusId.WIFI),
                    dock = DockConfig(statusHidden = setOf(DockStatusId.WIFI)),
                ),
                StoreWrite(
                    "onAction ResetDock restores the dock store's defaults",
                    action = HomeAction.ResetDock,
                    dockBefore = {
                        setNavOrder(DockNavId.entries.reversed())
                        toggleNavHidden(DockNavId.MUSIC)
                        moveStatus(DockStatusId.WIFI, 1)
                        toggleStatusHidden(DockStatusId.GPS)
                    },
                ),
            ).map { arrayOf<Any>(it) }
    }
}

/** An action and the event it emits; [name] labels the row. */
internal class ActionEvent(
    private val name: String,
    val action: HomeAction,
    val expected: HomeEvent,
) {
    override fun toString(): String = name
}

/** An action, what the dock store holds before it, and what both stores hold after it. */
internal class StoreWrite(
    private val name: String,
    val action: HomeAction,
    val display: DisplaySettings = DisplaySettings.Default,
    val dock: DockConfig = DockConfig(),
    val dockBefore: suspend FakeDockSettingsStore.() -> Unit = {},
) {
    override fun toString(): String = name
}
