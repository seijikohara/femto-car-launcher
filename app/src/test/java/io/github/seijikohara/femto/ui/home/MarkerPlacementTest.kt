package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.SelfMarkerAnchor
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.testfixtures.eachDashboardArrangement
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
import kotlin.math.abs
import kotlin.test.assertEquals

/**
 * Where the vehicle's chevron sits across the dashboard geometry matrix ([DashboardGeometries]), at every Display size,
 * on both driver sides and with the dock on each edge, without a route and with one (the route row makes the speed
 * readout, and the bottom reserve with it, taller; the turn card is an overlay of its own and leaves the readout as
 * it is): above the speed readout's top edge and clear of the cards, also where the bottom overlays reach past the
 * middle of the map and the map raises the marker to their top edge. The map raises it no higher than
 * [SelfMarkerAnchor.maxMarkerRise], so where the overlays reach past that the chevron stays under them; those
 * arrangements are pinned in [RISE_CAPPED]. The cap is there to keep it from the clock and the compass; where the
 * chevron still meets one of them, the arrangement is pinned in [UNDER_TOP_OVERLAY]. Without a route, the same pass
 * places the speed readout: its centre line is the vehicle marker's, and in portrait it ends where the card band
 * begins, so the band's own padding is the one gap between it and the cards. A Display size multiplies the density,
 * so a screen at a scale lays out like the same screen with its sides divided by the scale's factor; each case is
 * laid out at that size inside one window larger than all of them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w3000dp-h2880dp-mdpi")
class MarkerPlacementTest {
    @get:Rule
    val rule = createComposeRule()

    private var width by mutableStateOf(800.dp)
    private var height by mutableStateOf(480.dp)
    private var driverSide by mutableStateOf(DriverSide.RIGHT)
    private var dockPosition by mutableStateOf(DockPosition.BOTTOM)
    private var uiState by mutableStateOf(DashboardFixtures.state)

    // The map placement the dashboard hands the map, which puts the chevron.
    private var mapConfig = MapConfig()

    // One pass per state for every result, the speed readout's included: laying out the 480 arrangements is the
    // cost, not the checks.
    @Test
    fun `the chevron sits above the speed readout and clear of the cards, and the readout is centred on it`() {
        setDashboard()
        val capped = mutableListOf<String>()
        val underTop = mutableListOf<String>()
        val readoutOff = mutableListOf<String>()
        val failures =
            STATES.flatMap { (name, state) ->
                uiState = state
                eachArrangement { arrangement ->
                    val case = "$name $arrangement"
                    if (state === DashboardFixtures.state) {
                        readoutOff +=
                            listOfNotNull(
                                offCentre(arrangement),
                                if (height > width) offTheBand(arrangement) else null,
                            )
                    }
                    underTop +=
                        topOverlays().filter { chevron().overlaps(rule.unmergedBoundsOf(it)) }.map { "$case $it" }
                    if (mapConfig.bottomSafeFraction > 0.5f + SelfMarkerAnchor.maxMarkerRise) {
                        capped += case
                        emptyList()
                    } else {
                        coverFailures(case)
                    }
                }
            }
        assertEquals(emptyList(), failures)
        assertEquals(emptyList(), readoutOff.toList())
        assertEquals(RISE_CAPPED, capped.toList())
        assertEquals(UNDER_TOP_OVERLAY, underTop.toList())
    }

    // What the rise cap keeps the chevron away from at the top of the map.
    private fun topOverlays() = listOf(DashboardTags.CLOCK, DashboardTags.COMPASS)

    private fun setDashboard() =
        rule.setContent {
            FemtoTheme {
                Box(modifier = Modifier.size(width, height)) {
                    TestDashboard(
                        uiState = uiState,
                        dockPosition = dockPosition,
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

    private fun eachArrangement(failures: (case: String) -> List<String>): List<String> =
        eachDashboardArrangement(
            rule,
            arrange = { newWidth, newHeight, side, dock ->
                width = newWidth
                height = newHeight
                driverSide = side
                dockPosition = dock
            },
            failures = failures,
        )

    private fun chevron(): DpRect = selfMarkerChevronBounds(mapConfig, width, height)

    private fun coverFailures(case: String): List<String> {
        val chevron = chevron()
        val speed = rule.unmergedBoundsOf(DashboardTags.SPEED)
        return listOfNotNull(
            "$case: chevron $chevron reaches below the speed readout's top ${speed.top}".takeIf {
                chevron.bottom > speed.top
            },
            "$case: chevron $chevron leaves the top of the screen".takeIf { chevron.top < 0.dp },
            "$case: chevron $chevron is under the cards".takeIf {
                chevron.overlaps(
                    rule.unmergedBoundsOf(DashboardTags.CARDS),
                )
            },
        )
    }

    private fun offCentre(case: String): String? {
        val speed = rule.unmergedBoundsOf(DashboardTags.SPEED)
        val chevron = chevron()
        val off = (speed.left + speed.right) / 2 - (chevron.left + chevron.right) / 2
        return "$case: the readout's centre is ${off.shown()} from the chevron's".takeIf { off.isOff() }
    }

    private fun offTheBand(case: String): String? {
        val off = rule.unmergedBoundsOf(DashboardTags.CARDS).top - rule.unmergedBoundsOf(DashboardTags.SPEED).bottom
        return "$case: the readout ends ${off.shown()} above the card band".takeIf { off.isOff() }
    }

    private fun Dp.isOff(): Boolean = abs(value) > TOLERANCE_DP

    private fun Dp.shown(): String = "%.1f dp".format(value)

    private companion object {
        // Rounding to whole pixels on each side, at the fractional sizes the Display sizes give.
        const val TOLERANCE_DP = 1f

        val STATES =
            listOf(
                "no route" to DashboardFixtures.state,
                "route" to DashboardFixtures.routeState,
            )

        // The arrangements whose bottom overlays reach past the rise cap, so the chevron stays under them: none,
        // without a route or with one, so the marker sits just above the speed readout everywhere.
        val RISE_CAPPED: List<String> = emptyList()

        // The arrangements that put the chevron under the clock or the compass. A phone in landscape at the largest
        // Display size with a route: the route row lifts the readout's top to about a quarter of the map's height,
        // inside the rise cap, and the marker raised to it meets the bottom corner of the clock beside the card
        // column (the chevron's box overlaps it by about 2 dp across and 1 dp down).
        val UNDER_TOP_OVERLAY: List<String> =
            listOf("RIGHT BOTTOM", "RIGHT TOP", "LEFT BOTTOM", "LEFT TOP").map {
                "route phone-landscape-915x412 LARGE $it ${DashboardTags.CLOCK}"
            }
    }
}
