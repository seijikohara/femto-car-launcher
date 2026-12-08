package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.dock.DockStatusId
import io.github.seijikohara.femto.data.system.SystemStatus
import io.github.seijikohara.femto.data.system.SystemStatusRepository
import io.github.seijikohara.femto.testfixtures.RequestedWindowSizeRule
import io.github.seijikohara.femto.testfixtures.fakeSystemStatus
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DockStatusClusterTest {
    // The long click opens the edit menu in a popup window.
    @get:Rule(order = 0)
    val requestedWindowSizeRule = RequestedWindowSizeRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    // Before this fix, the long press lived only in a raw pointerInput
    // (detectTapGestures), so no semantics node exposed OnLongClick at all and
    // TalkBack could never reach the reorder/hide menu. The lookup goes through
    // the indicator's contentDescription in the MERGED tree on purpose: it
    // asserts the label and the action share ONE node (mergeDescendants), the
    // shape TalkBack actually presents — an action on an unlabeled wrapper with
    // the description on a separate child node would fail this lookup.
    @Test
    fun long_click_semantics_action_opens_the_edit_menu_on_a_status_indicator() {
        rule.setContent {
            FemtoTheme {
                StatusCluster(
                    status = fakeSystemStatus(wifiConnected = true),
                    vertical = false,
                    order = listOf(DockStatusId.WIFI),
                    onAction = {},
                )
            }
        }
        rule
            .onNodeWithContentDescription(stringRes(R.string.status_wifi_connected))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
            .performSemanticsAction(SemanticsActions.OnLongClick)
        // Reset dock has no canMoveLeft/canMoveRight guard, so it always
        // renders once expanded — proof the menu actually opened.
        rule.onNodeWithText(stringRes(R.string.settings_reset_dock)).assertIsDisplayed()
    }

    // The battery indicator's label was a bare "Battery": a screen reader heard
    // neither the level nor the charging state the icon and caption show.
    @Test
    fun battery_description_reads_the_percent() {
        setCluster(fakeSystemStatus(batteryPercent = 78), DockStatusId.BATTERY)
        rule
            .onNodeWithContentDescription(stringRes(R.string.battery_percent, 78), substring = true)
            .assertIsDisplayed()
    }

    // The indicator merges its icon and caption into one node, so the caption's
    // "78%" followed the description's: TalkBack read "Battery 78%, 78%".
    @Test
    fun battery_indicator_reads_the_percent_once() {
        setCluster(fakeSystemStatus(batteryPercent = 78), DockStatusId.BATTERY)
        rule
            .onNodeWithContentDescription(stringRes(R.string.status_battery_level, 78))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
    }

    @Test
    fun battery_description_reads_the_charging_state() {
        setCluster(fakeSystemStatus(batteryPercent = 40, charging = true), DockStatusId.BATTERY)
        rule
            .onNodeWithContentDescription(stringRes(R.string.status_battery_level_charging, 40))
            .assertIsDisplayed()
    }

    // The lit state follows the radio's signal, so with mobile data off and
    // signal present the label read "Mobile data connected".
    @Test
    fun cellular_signal_without_a_data_network_does_not_read_connected() {
        setCluster(fakeSystemStatus(cellularConnected = false, cellularSignalLevel = 3), DockStatusId.CELLULAR)
        rule
            .onNodeWithContentDescription(
                stringRes(R.string.status_cellular_signal, 3, SystemStatusRepository.MAX_SIGNAL_LEVEL),
            ).assertIsDisplayed()
        rule.onNodeWithContentDescription(stringRes(R.string.status_cellular_connected)).assertDoesNotExist()
    }

    private fun setCluster(
        status: SystemStatus,
        id: DockStatusId,
    ) {
        rule.setContent {
            FemtoTheme {
                StatusCluster(status = status, vertical = false, order = listOf(id))
            }
        }
    }
}
