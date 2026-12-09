package io.github.seijikohara.femto.ui.home.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.dock.DockNavId
import io.github.seijikohara.femto.data.dock.DockStatusId
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.RequestedWindowSizeRule
import io.github.seijikohara.femto.testfixtures.fakeSystemStatus
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The dashboard dock outside edit mode: the Assistant button's dispatch, the spoken labels and captions of the status
 * indicators, the rail's buttons, a reordered and hidden dock configuration, and a status indicator's long-press menu.
 * The edit mode is `DashboardDockEditTest`; the goldens pin the bar's pixels.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class DashboardDockTest {
    // A status indicator's long press opens its menu in a popup window.
    @get:Rule(order = 0)
    val requestedWindowSizeRule = RequestedWindowSizeRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    @Test
    fun tapping_assistant_dispatches_open_assistant() {
        var lastAction: HomeAction? = null
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    systemStatus = fakeSystemStatus(),
                    onAction = { lastAction = it },
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.nav_assistant)).performClickAndSettle(rule)
        assertEquals(HomeAction.OpenAssistant, lastAction)
    }

    @Test
    fun shows_wifi_connected_description_when_wifi_connected() {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    systemStatus = fakeSystemStatus(wifiConnected = true),
                    onAction = {},
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.status_wifi_connected)).assertIsDisplayed()
    }

    @Test
    fun shows_bluetooth_on_description_when_enabled_but_not_connected() {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    systemStatus = fakeSystemStatus(bluetoothEnabled = true, bluetoothConnected = false),
                    onAction = {},
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.status_bluetooth_on)).assertIsDisplayed()
    }

    @Test
    fun shows_bluetooth_off_description_when_adapter_disabled() {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    systemStatus = fakeSystemStatus(bluetoothEnabled = false, bluetoothConnected = false),
                    onAction = {},
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.status_bluetooth_off)).assertIsDisplayed()
    }

    @Test
    fun shows_graduated_cellular_icon_when_level_is_known() {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    systemStatus = fakeSystemStatus(cellularConnected = true, cellularSignalLevel = 3),
                    onAction = {},
                )
            }
        }
        // The graduated path still labels the indicator "Mobile data connected"; the
        // glyph differs by level but the semantics stay stable for the screen reader.
        rule.onNodeWithContentDescription(stringRes(R.string.status_cellular_connected)).assertIsDisplayed()
    }

    @Test
    fun degrades_cellular_to_binary_icon_when_level_is_null() {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    // Connected but level unknown (READ_PHONE_STATE withheld): the
                    // indicator still renders, falling back to the binary glyph.
                    systemStatus = fakeSystemStatus(cellularConnected = true, cellularSignalLevel = null),
                    onAction = {},
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.status_cellular_connected)).assertIsDisplayed()
    }

    @Test
    fun shows_cellular_disconnected_when_signal_level_is_zero() {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    // A known level drives the lit state off signal presence, not the
                    // validated-route flag: zero bars reads as disconnected even while
                    // the cellular network momentarily holds NET_CAPABILITY_VALIDATED.
                    systemStatus = fakeSystemStatus(cellularConnected = true, cellularSignalLevel = 0),
                    onAction = {},
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.status_cellular_disconnected)).assertIsDisplayed()
    }

    @Test
    fun shows_graduated_wifi_icon_when_connected_with_a_level() {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    systemStatus = fakeSystemStatus(wifiConnected = true, wifiSignalLevel = 1),
                    onAction = {},
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.status_wifi_connected)).assertIsDisplayed()
    }

    @Test
    fun shows_gps_fixed_description_when_gps_is_fixed() {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    systemStatus = fakeSystemStatus(gpsFixed = true),
                    onAction = {},
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.status_gps_fixed)).assertIsDisplayed()
    }

    @Test
    fun shows_gps_searching_description_when_gps_is_not_fixed() {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    systemStatus = fakeSystemStatus(gpsFixed = false),
                    onAction = {},
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.status_gps_searching)).assertIsDisplayed()
    }

    @Test
    fun renders_gps_satellite_count_text() {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    systemStatus = fakeSystemStatus(gpsFixed = true, gpsSatelliteCount = 9),
                    onAction = {},
                )
            }
        }
        rule.onNodeWithText(stringRes(R.string.status_gps_satellites, 9)).assertIsDisplayed()
    }

    // The percent caption carries no semantics of its own (the icon's
    // description says it), so the dock's percent is found through the label.
    @Test
    fun shows_the_battery_percent() {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    systemStatus = fakeSystemStatus(batteryPercent = 78),
                    onAction = {},
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.status_battery_level, 78)).assertIsDisplayed()
    }

    @Test
    fun does_not_render_a_charging_caption() {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    systemStatus = fakeSystemStatus(charging = true),
                    onAction = {},
                )
            }
        }
        // Charging reads from the bolt glyph and tint alone; no text caption.
        rule.onNodeWithText("Charging").assertDoesNotExist()
    }

    @Test
    fun vertical_rail_renders_all_nav_buttons() {
        rule.setContent {
            FemtoTheme {
                DashboardDock(
                    systemStatus = fakeSystemStatus(),
                    onAction = {},
                    position = DockPosition.LEFT,
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.nav_apps)).assertIsDisplayed()
        rule.onNodeWithContentDescription(stringRes(R.string.nav_settings)).assertIsDisplayed()
        rule.onNodeWithContentDescription(stringRes(R.string.nav_phone)).assertIsDisplayed()
    }

    // --- Dock configuration and the status indicators' long-press menu ---

    private fun setDock(
        dockConfig: DockConfig = DockConfig(),
        onAction: (HomeAction) -> Unit = {},
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        rule.setContent {
            FemtoTheme {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    DashboardDock(
                        systemStatus = fakeSystemStatus(),
                        onAction = onAction,
                        dockConfig = dockConfig,
                    )
                }
            }
        }
    }

    @Test
    fun a_reordered_and_hidden_dock_config_renders_the_order_and_drops_the_hidden() {
        // Settings moved to the front, Music hidden: the visible buttons follow the
        // configured order and the hidden one is absent.
        setDock(
            dockConfig =
                DockConfig(
                    navOrder = listOf(DockNavId.SETTINGS) + (DockNavId.entries - DockNavId.SETTINGS),
                    navHidden = setOf(DockNavId.MUSIC),
                ),
        )
        rule.onNodeWithContentDescription(stringRes(R.string.nav_music)).assertDoesNotExist()
        // Settings now precedes Phone in the row (it is the last button by default).
        val settingsLeft =
            rule.onNodeWithContentDescription(stringRes(R.string.nav_settings)).getUnclippedBoundsInRoot().left
        val phoneLeft = rule.onNodeWithContentDescription(stringRes(R.string.nav_phone)).getUnclippedBoundsInRoot().left
        assertTrue(settingsLeft < phoneLeft)
    }

    @Test
    fun long_pressing_a_status_indicator_dispatches_move_status() {
        var lastAction: HomeAction? = null
        setDock(onAction = { lastAction = it })
        // Status icons are read-only at rest, so their long-press menu is wired via a
        // raw pointerInput rather than combinedClickable. Wi-Fi is not the first
        // indicator, so Move left is offered and swaps it one step earlier.
        rule.onNodeWithContentDescription(stringRes(R.string.status_wifi_connected)).performTouchInput { longClick() }
        rule.onNodeWithText(stringRes(R.string.drawer_move_left)).performClickAndSettle(rule)
        assertEquals(HomeAction.MoveDockStatus(DockStatusId.WIFI, -1), lastAction)
    }

    @Test
    fun in_a_right_to_left_layout_move_left_moves_the_status_indicator_toward_the_visual_left() {
        var lastAction: HomeAction? = null
        setDock(onAction = { lastAction = it }, layoutDirection = LayoutDirection.Rtl)
        // Right to left, the row runs from the right: Bluetooth, one step later than Wi-Fi, sits on Wi-Fi's left, so
        // "Move left" swaps Wi-Fi with it, one step later.
        val wifi = rule.onNodeWithContentDescription(stringRes(R.string.status_wifi_connected))
        val bluetooth = rule.onNodeWithContentDescription(stringRes(R.string.status_bluetooth_connected))
        assertTrue(bluetooth.getUnclippedBoundsInRoot().right <= wifi.getUnclippedBoundsInRoot().left)

        wifi.performTouchInput { longClick() }
        rule.onNodeWithText(stringRes(R.string.drawer_move_left)).performClickAndSettle(rule)

        assertEquals(HomeAction.MoveDockStatus(DockStatusId.WIFI, 1), lastAction)
    }

    @Test
    fun long_pressing_a_status_indicator_dispatches_hide_status() {
        var lastAction: HomeAction? = null
        setDock(onAction = { lastAction = it })
        rule.onNodeWithContentDescription(stringRes(R.string.status_wifi_connected)).performTouchInput { longClick() }
        rule.onNodeWithText(stringRes(R.string.dock_hide)).performClickAndSettle(rule)
        assertEquals(HomeAction.HideDockStatus(DockStatusId.WIFI), lastAction)
    }
}
