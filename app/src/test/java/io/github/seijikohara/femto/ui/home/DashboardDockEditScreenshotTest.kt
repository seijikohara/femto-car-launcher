package io.github.seijikohara.femto.ui.home

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.data.display.UiScale
import io.github.seijikohara.femto.testfixtures.DashboardForCapture
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.ScreenshotCompareOptions
import io.github.seijikohara.femto.testfixtures.goldenPath
import io.github.seijikohara.femto.testfixtures.stringRes
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The dashboard with the dock in edit mode, as [DashboardScreenshotTest] renders it: on the reference head unit, where
 * the tiles and the edit actions share the dock's one row in place of the status cluster, and on a phone in portrait,
 * where the tiles wrap and the dock grows over the cards while editing, and with a left rail on the head unit, where
 * the tiles wrap into columns and the rail grows over the map while editing. Edit mode opens on a long press, so the
 * dashboard is composed through a rule and captured once the press has settled. Recorded on CI like the other goldens.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DashboardDockEditScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_dock_edit() = capture("head-unit-853x512-dock-edit")

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun dashboard_phone_portrait_dock_edit() = capture("phone-portrait-412x915-dock-edit")

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_dock_edit_left() = capture("head-unit-853x512-dock-edit-left", DockPosition.LEFT)

    private fun capture(
        name: String,
        dockPosition: DockPosition = DockPosition.BOTTOM,
    ) {
        rule.setContent {
            DashboardForCapture(
                uiScale = UiScale.MEDIUM,
                darkTheme = false,
                driverSide = DriverSide.RIGHT,
                dockPosition = dockPosition,
            )
        }
        rule.waitForIdle()
        rule
            .onNode(hasContentDescription(stringRes(R.string.nav_apps)) and hasClickAction(), useUnmergedTree = true)
            .performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = goldenPath("dashboard-$name"),
            roborazziOptions = ScreenshotCompareOptions,
        )
    }
}
