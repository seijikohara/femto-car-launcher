package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.testfixtures.unmergedBoundsOf
import io.github.seijikohara.femto.ui.home.components.CardClusterMaxHeight
import io.github.seijikohara.femto.ui.home.components.DashboardTags
import io.github.seijikohara.femto.ui.home.components.MapConfig
import io.github.seijikohara.femto.ui.home.components.PanelVisibility
import io.github.seijikohara.femto.ui.home.components.PreviewDashboardSettings
import io.github.seijikohara.femto.ui.home.components.WEATHER_CARD_TAG
import io.github.seijikohara.femto.ui.home.components.bottomSafeFraction
import io.github.seijikohara.femto.ui.home.components.dashboardLayout
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The info card cluster takes its height from its cards, below the ceilings (`CardClusterMaxHeight`, and the
 * portrait band's share of the height), rather than filling them: the landscape column ends with its cards, and the
 * portrait band wraps its cards and reports its height, which the speed readout and the self-marker's reserve
 * (`DashboardLayout.bottomCardExtent`) follow.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardClusterHeightTest {
    @get:Rule
    val rule = createComposeRule()

    // The placement inputs the map last composed with.
    private var mapConfig: MapConfig? = null

    private fun setDashboard(panels: PanelVisibility = PanelVisibility()) {
        rule.setContent {
            FemtoTheme {
                TestDashboard(
                    panels = panels,
                    clock = DashboardFixtures.fixedClock,
                    mapSurface = { _, config ->
                        SideEffect { mapConfig = config }
                        Box(Modifier.fillMaxSize())
                    },
                )
            }
        }
        rule.waitForIdle()
    }

    private fun viewport(): DpSize = rule.onRoot().getUnclippedBoundsInRoot().let { DpSize(it.width, it.height) }

    @Test
    @Config(qualifiers = DashboardGeometries.CAR_PORTRAIT_TALL_1200X1920)
    fun `the portrait band wraps its cards and the speed readout and marker reserve follow its top edge`() {
        setDashboard()
        val viewport = viewport()
        val layout = dashboardLayout(viewport, PreviewDashboardSettings)
        val cards = rule.unmergedBoundsOf(DashboardTags.CARDS)
        val speed = rule.unmergedBoundsOf(DashboardTags.SPEED)
        // The reserve the map would get from the band's measured height: the extent is the band's own height.
        val expectedReserve =
            rule.density.bottomSafeFraction(
                viewportHeight = viewport.height,
                speedHeightPx = with(rule.density) { speed.height.roundToPx() },
                dockPosition = PreviewDashboardSettings.dockPosition,
                layout = layout,
                bottomCardExtent = cards.height,
            )

        assertTrue(cards.height < layout.bottomCardBand, "band ${cards.height}, ceiling ${layout.bottomCardBand}")
        assertTrue(abs((speed.bottom - cards.top).value) < TOLERANCE, "speed ${speed.bottom}, band ${cards.top}")
        assertEquals(expectedReserve, checkNotNull(mapConfig).bottomSafeFraction, FRACTION_TOLERANCE)
    }

    @Test
    @Config(qualifiers = DashboardGeometries.FLAGSHIP_1920X1080)
    fun `the landscape column ends with its cards below the ceiling`() {
        setDashboard(PanelVisibility(calendar = false, music = false))
        val cards = rule.unmergedBoundsOf(DashboardTags.CARDS)
        val weather = rule.unmergedBoundsOf(WEATHER_CARD_TAG)
        val padding = dashboardLayout(viewport(), PreviewDashboardSettings).outerPad

        assertTrue(cards.height < CardClusterMaxHeight, "column ${cards.height}")
        assertTrue(abs((cards.bottom - weather.bottom - padding).value) < TOLERANCE, "column $cards, card $weather")
    }

    private companion object {
        // Sub-dp tolerance absorbs the px rounding of a dp layout at mdpi.
        const val TOLERANCE = 0.5f
        const val FRACTION_TOLERANCE = 0.001f
    }
}
