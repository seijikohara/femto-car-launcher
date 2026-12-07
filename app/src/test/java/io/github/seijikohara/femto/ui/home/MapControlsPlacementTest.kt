package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.data.display.UiScale
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.DashboardGeometry
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.testfixtures.overlaps
import io.github.seijikohara.femto.testfixtures.unmergedBoundsOf
import io.github.seijikohara.femto.ui.home.components.DashboardTags
import io.github.seijikohara.femto.ui.home.components.PreviewDashboardSettings
import io.github.seijikohara.femto.ui.home.components.dashboardLayout
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * Where the map control column sits on the portrait geometries of the matrix ([DashboardGeometries]) at the Medium
 * display size, on both driver sides, with and without a route row in the speed readout: in the map the bottom card
 * band and the speed readout leave visible, never under them, wherever the part between the compass and the readout
 * is tall enough for the column and a card gap on each side. Each geometry is laid out at its own size inside one window
 * larger than all of them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w2000dp-h1920dp-mdpi")
class MapControlsPlacementTest {
    @get:Rule
    val rule = createComposeRule()

    private var geometry by mutableStateOf(PORTRAIT.first())
    private var driverSide by mutableStateOf(DriverSide.RIGHT)
    private var uiState by mutableStateOf(DashboardFixtures.state)

    @Test
    fun `the column clears the cards and the speed readout on every portrait geometry with room for it`() {
        rule.setContent {
            FemtoTheme(uiScale = UiScale.MEDIUM) {
                Box(modifier = Modifier.size(geometry.widthDp.dp, geometry.heightDp.dp)) {
                    TestDashboard(
                        uiState = uiState,
                        driverSide = driverSide,
                        clock = DashboardFixtures.fixedClock,
                        mapSurface = { _, _ -> Box(Modifier.fillMaxSize()) },
                    )
                }
            }
        }
        val failures =
            listOf(DashboardFixtures.state, DashboardFixtures.routeState).flatMap { state ->
                PORTRAIT.flatMap { candidate ->
                    DriverSide.entries.flatMap { side ->
                        uiState = state
                        geometry = candidate
                        driverSide = side
                        rule.waitForIdle()
                        coverFailures("${candidate.id} ${side.name} route ${state.activeRoute != null}", candidate)
                    }
                }
            }
        assertEquals(emptyList(), failures)
    }

    // Nothing when the part between the compass and the speed readout has no room for the column and a card gap on
    // each side: the column then starts below the compass, and a tight screen may still overlap.
    private fun coverFailures(
        case: String,
        candidate: DashboardGeometry,
    ): List<String> {
        val column = rule.unmergedBoundsOf(DashboardTags.MAP_CONTROLS)
        val room = rule.unmergedBoundsOf(DashboardTags.SPEED).top - rule.unmergedBoundsOf(DashboardTags.COMPASS).bottom
        val gap = dashboardLayout(DpSize(candidate.widthDp.dp, candidate.heightDp.dp), PreviewDashboardSettings).cardGap
        return if (room < column.height + gap * 2) {
            emptyList()
        } else {
            listOf(DashboardTags.CARDS, DashboardTags.SPEED, DashboardTags.COMPASS)
                .filter { column.overlaps(rule.unmergedBoundsOf(it)) }
                .map { "$case: column $column covers $it ${rule.unmergedBoundsOf(it)}" }
        }
    }

    private companion object {
        val PORTRAIT = DashboardGeometries.all.filter { it.heightDp > it.widthDp }
    }
}
