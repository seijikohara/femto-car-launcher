package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.testfixtures.DashboardCoverTags
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.DashboardGeometry
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.testfixtures.contains
import io.github.seijikohara.femto.testfixtures.cutLines
import io.github.seijikohara.femto.testfixtures.overlaps
import io.github.seijikohara.femto.testfixtures.selfMarkerChevronBounds
import io.github.seijikohara.femto.testfixtures.unmergedBoundsOf
import io.github.seijikohara.femto.ui.home.components.DashboardTags
import io.github.seijikohara.femto.ui.home.components.MapConfig
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * Where the route choice card sits across the dashboard geometry matrix ([DashboardGeometries]) on both driver sides,
 * at its widest content (three routes, one over an hour): never over the compass, the map control column, the clock,
 * the speed readout, the cards or the vehicle's chevron at the default marker position and both ends of its range,
 * inside the screen, with every tile whole inside the card and a full tap target, and no line of a tile cut short. Each
 * geometry is laid out at its own size inside one window larger than all of them, as in VideoWindowLayoutTest.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w2000dp-h1920dp-mdpi")
class RouteChoiceLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private var geometry by mutableStateOf(DashboardGeometries.all.first())
    private var driverSide by mutableStateOf(DriverSide.RIGHT)
    private var markerPos by mutableIntStateOf(MapConfig().markerPos)

    // The map placement the dashboard hands the map, which puts the chevron.
    private var mapConfig = MapConfig()

    @Test
    fun `the card clears every dashboard overlay and the chevron, and holds its tiles whole, at every geometry`() {
        rule.setContent {
            FemtoTheme {
                Box(modifier = Modifier.size(geometry.widthDp.dp, geometry.heightDp.dp)) {
                    TestDashboard(
                        uiState = DashboardFixtures.routeChoiceState,
                        mapConfig = MapConfig(markerPos = markerPos),
                        driverSide = driverSide,
                        clock = DashboardFixtures.fixedClock,
                        mapSurface = { _, config ->
                            mapConfig = config
                            Box(Modifier.fillMaxSize())
                        },
                    )
                }
            }
        }
        val failures =
            MARKER_POSITIONS.flatMap { position ->
                markerPos = position
                DashboardGeometries.all.flatMap { candidate ->
                    DriverSide.entries.flatMap { side ->
                        geometry = candidate
                        driverSide = side
                        rule.waitForIdle()
                        layoutFailures(candidate, side)
                    }
                }
            }
        assertEquals(emptyList(), failures)
    }

    private fun layoutFailures(
        geometry: DashboardGeometry,
        side: DriverSide,
    ): List<String> {
        val case = "${geometry.id} ${side.name} markerPos $markerPos"
        val card = rule.unmergedBoundsOf(DashboardTags.ROUTE_CHOICE)
        val chevron = selfMarkerChevronBounds(mapConfig, geometry.widthDp.dp, geometry.heightDp.dp)
        val tiles = (1..3).map { rule.onNodeWithText("Route $it").getUnclippedBoundsInRoot() }
        val overlaps =
            DashboardCoverTags
                .filter { card.overlaps(rule.unmergedBoundsOf(it)) }
                .map { "$case: card $card covers $it ${rule.unmergedBoundsOf(it)}" }
        val tileFailures =
            tiles.flatMapIndexed { index, tile ->
                listOfNotNull(
                    "$case: tile ${index + 1} $tile is not whole inside the card $card".takeIf { !card.contains(tile) },
                    "$case: tile ${index + 1} $tile is under the tap-target floor".takeIf {
                        tile.width < FemtoDimens.MinTouchTarget || tile.height < FemtoDimens.MinTouchTarget
                    },
                )
            }
        return overlaps + tileFailures + rule.cutLines(case, DashboardTags.ROUTE_CHOICE) +
            listOfNotNull(
                "$case: card $card covers the chevron $chevron".takeIf { card.overlaps(chevron) },
                "$case: card $card leaves the screen".takeIf {
                    card.left < 0.dp || card.right > geometry.widthDp.dp || card.top < 0.dp
                },
            )
    }

    private companion object {
        // The default Marker position and both ends of its range: the card's bound must not depend on the setting.
        val MARKER_POSITIONS = listOf(MapConfig().markerPos, 0, 100)
    }
}
