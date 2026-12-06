package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.fakeCalendarSnapshot
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertTrue

/** The calendar panel's header buttons: collapse and open-the-app reach their callbacks. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class CalendarPanelTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun collapse_button_invokes_onClose() {
        var closed = false
        rule.setContent {
            FemtoTheme {
                CalendarPanel(
                    snapshot = fakeCalendarSnapshot(),
                    is24Hour = true,
                    onOpenExternal = {},
                    onClose = { closed = true },
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.panel_collapse)).performClickAndSettle(rule)
        assertTrue(closed)
    }

    @Test
    fun open_external_button_invokes_callback() {
        var opened = false
        rule.setContent {
            FemtoTheme {
                CalendarPanel(
                    snapshot = fakeCalendarSnapshot(),
                    is24Hour = true,
                    onOpenExternal = { opened = true },
                    onClose = {},
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.calendar_open_app)).performClickAndSettle(rule)
        assertTrue(opened)
    }
}
