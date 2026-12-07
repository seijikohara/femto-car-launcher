package io.github.seijikohara.femto.ui.home.components

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.RequestedWindowSizeRule
import io.github.seijikohara.femto.testfixtures.fakeSystemStatus
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val DOCK_TAG = "dock"

/**
 * The dock's edit toolbar (Reset, Done) opens on the map's side of the dock, for a dock on every edge: beside a rail
 * and below a top bar it covers none of the dock, and so none of its slots, and above a bottom bar it keeps its place,
 * centred over the bar. The toolbar is a popup, its own window, so both are compared on the screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class DockEditToolbarPlacementTest {
    // The toolbar opens in a popup window.
    @get:Rule(order = 0)
    val requestedWindowSizeRule = RequestedWindowSizeRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun the_toolbar_beside_a_left_rail_covers_none_of_its_slots() = assertToolbarClearsDock(DockPosition.LEFT)

    @Test
    fun the_toolbar_beside_a_right_rail_covers_none_of_its_slots() = assertToolbarClearsDock(DockPosition.RIGHT)

    @Test
    fun the_toolbar_below_a_top_bar_covers_none_of_its_slots() = assertToolbarClearsDock(DockPosition.TOP)

    @Test
    fun the_toolbar_of_a_bottom_bar_stays_centred_above_it() {
        val (toolbar, bar) = toolbarAndDock(DockPosition.BOTTOM)
        assertTrue(
            toolbar.bottom <= bar.top && abs(toolbar.center.x - bar.center.x) <= 1f,
            "the toolbar $toolbar is not centred above the bar $bar",
        )
    }

    private fun assertToolbarClearsDock(position: DockPosition) {
        val (toolbar, dock) = toolbarAndDock(position)
        assertFalse(toolbar.overlaps(dock), "the toolbar $toolbar covers the dock $dock")
    }

    // The toolbar and the dock on the screen, once a long press has opened edit mode on a dock at [position], placed
    // on its edge as DashboardScaffold places it.
    private fun toolbarAndDock(position: DockPosition): Pair<Rect, Rect> {
        val rail = position == DockPosition.LEFT || position == DockPosition.RIGHT
        rule.setContent {
            FemtoTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    DashboardDock(
                        systemStatus = fakeSystemStatus(),
                        onAction = {},
                        position = position,
                        modifier =
                            Modifier
                                .align(dockAlignment(position))
                                .then(if (rail) Modifier.fillMaxHeight() else Modifier)
                                .padding(dockFloatPadding(position, FemtoDimens.ScreenPadding))
                                .testTag(DOCK_TAG),
                    )
                }
            }
        }
        rule.waitForIdle()
        rule
            .onNode(
                hasContentDescription(context.getString(R.string.nav_apps)) and hasClickAction(),
                useUnmergedTree = true,
            ).performTouchInput { longClick() }
        rule.waitForIdle()
        // The popup window's root holds the toolbar and nothing else.
        val toolbar =
            rule
                .onNode(isRoot() and hasAnyDescendant(hasText(context.getString(R.string.settings_reset_dock))))
                .fetchSemanticsNode()
                .screenBounds()
        val dock = rule.onNodeWithTag(DOCK_TAG).fetchSemanticsNode().screenBounds()
        return toolbar to dock
    }
}

private fun SemanticsNode.screenBounds(): Rect =
    Rect(positionOnScreen, Size(size.width.toFloat(), size.height.toFloat()))
