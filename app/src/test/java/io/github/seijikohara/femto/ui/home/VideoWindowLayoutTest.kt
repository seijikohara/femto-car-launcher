package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.testfixtures.DashboardCoverTags
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.DashboardGeometry
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.testfixtures.fakeVideoUiState
import io.github.seijikohara.femto.testfixtures.overlaps
import io.github.seijikohara.femto.testfixtures.selfMarkerChevronBounds
import io.github.seijikohara.femto.testfixtures.unmergedBoundsOf
import io.github.seijikohara.femto.ui.home.components.DashboardTags
import io.github.seijikohara.femto.ui.home.components.MapConfig
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * Where the video window sits across the dashboard geometry matrix
 * ([DashboardGeometries]) on both driver sides: never over the compass, the
 * map control column, the clock, the speed readout, the cards or the vehicle's
 * chevron at the default marker position and both ends of its range, which
 * the map raises above the middle where the bottom overlays reach past it,
 * and in the upper half of the
 * screen, clear of the map credit in the bottom corner. Each geometry is laid
 * out at its own size inside one window larger than all of them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w2000dp-h1920dp-mdpi")
class VideoWindowLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private var geometry by mutableStateOf(DashboardGeometries.all.first())
    private var driverSide by mutableStateOf(DriverSide.RIGHT)
    private var markerPos by mutableIntStateOf(MapConfig().markerPos)

    // The map placement the dashboard hands the map, which puts the chevron.
    private var mapConfig = MapConfig()

    @Test
    fun `the window clears every dashboard overlay at every geometry`() {
        rule.setContent {
            FemtoTheme {
                Box(modifier = Modifier.size(geometry.widthDp.dp, geometry.heightDp.dp)) {
                    TestDashboard(
                        mapConfig = MapConfig(markerPos = markerPos),
                        driverSide = driverSide,
                        clock = DashboardFixtures.fixedClock,
                        mapSurface = { _, config ->
                            mapConfig = config
                            Box(Modifier.fillMaxSize())
                        },
                        video = fakeVideoUiState(),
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
        val window = rule.unmergedBoundsOf(DashboardTags.VIDEO_WINDOW)
        val overlaps =
            DashboardCoverTags
                .filter { window.overlaps(rule.unmergedBoundsOf(it)) }
                .map { "$case: window $window covers $it ${rule.unmergedBoundsOf(it)}" }
        val aspect = window.width / window.height
        val chevron = selfMarkerChevronBounds(mapConfig, geometry.widthDp.dp, geometry.heightDp.dp)
        return overlaps +
            listOfNotNull(
                "$case: window $window covers the chevron $chevron".takeIf { window.overlaps(chevron) },
                "$case: window $window reaches below the screen's middle".takeIf {
                    window.bottom > (geometry.heightDp / 2).dp
                },
                "$case: window $window is not 16:9".takeIf { aspect !in 1.75f..1.80f },
                "$case: window $window leaves the screen".takeIf {
                    window.left < 0.dp || window.right > geometry.widthDp.dp || window.top < 0.dp
                },
            )
    }

    private companion object {
        // The default Marker position and both ends of its range.
        val MARKER_POSITIONS = listOf(MapConfig().markerPos, 0, 100)
    }
}
