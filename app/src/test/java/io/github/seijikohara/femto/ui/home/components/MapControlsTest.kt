package io.github.seijikohara.femto.ui.home.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * The map's control pill and compass: each button reports its own tap, and the locate button exists only with a fix.
 * The zoom-in tap on the live dashboard is `RouteOverviewDashboardTest`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class MapControlsTest {
    @get:Rule
    val rule = createComposeRule()

    @Composable
    private fun Controls(
        showLocate: Boolean,
        onLocate: () -> Unit = {},
        onZoom: (Int) -> Unit = {},
    ) = FemtoTheme {
        MapControlColumn(
            showLocate = showLocate,
            following = true,
            onLocate = onLocate,
            onZoomIn = { onZoom(1) },
            onZoomOut = { onZoom(-1) },
            hazeState = rememberHazeState(),
            glassConfig = GlassConfig(),
        )
    }

    @Test
    fun zoom_buttons_report_their_deltas() {
        val deltas = mutableListOf<Int>()
        rule.setContent { Controls(showLocate = true, onZoom = { deltas += it }) }
        rule.onNodeWithContentDescription(stringRes(R.string.map_zoom_in_desc)).performClickAndSettle(rule)
        rule.onNodeWithContentDescription(stringRes(R.string.map_zoom_out_desc)).performClickAndSettle(rule)
        assertEquals(listOf(1, -1), deltas)
    }

    @Test
    fun locate_button_dispatches_on_tap() {
        var located = 0
        rule.setContent { Controls(showLocate = true, onLocate = { located++ }) }
        rule.onNodeWithContentDescription(stringRes(R.string.map_recenter_desc)).performClickAndSettle(rule)
        assertEquals(1, located)
    }

    @Test
    fun no_locate_button_without_a_fix() {
        rule.setContent { Controls(showLocate = false) }
        rule.onNodeWithContentDescription(stringRes(R.string.map_recenter_desc)).assertDoesNotExist()
        rule.onNodeWithContentDescription(stringRes(R.string.map_zoom_in_desc)).assertExists()
    }

    @Test
    fun compass_tap_invokes_the_orientation_toggle() {
        var toggled = 0
        rule.setContent {
            FemtoTheme {
                MapCompass(
                    bearingDeg = { 42f },
                    onTap = { toggled++ },
                    hazeState = rememberHazeState(),
                    glassConfig = GlassConfig(),
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.map_compass_desc)).performClickAndSettle(rule)
        assertEquals(1, toggled)
    }
}
