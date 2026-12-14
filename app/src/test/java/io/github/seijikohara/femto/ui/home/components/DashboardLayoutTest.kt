package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DriverSide
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The placement rules of [dashboardLayout] that no composed test pins directly: the right-hand safe area adds the
 * card column and a right dock, the portrait card band stops growing at the cluster cap on tall panels, and the
 * landscape card width and the one-row boundary ([infoCardsFitOneRow]) the wide portrait band takes from it. The
 * expected values are worked out by hand from the geometry: a 1280×720 panel takes the comfortable 24 dp margin, a
 * 350 dp card column (its 512 dp share clamped) and an 88 dp dock (64 dp thick plus the margin); a panel under 600 dp
 * wide or 560 dp tall takes the compact 12 dp margin and a 76 dp dock.
 */
class DashboardLayoutTest {
    @Test
    fun right_safe_fraction_adds_the_card_column_and_a_right_dock() =
        listOf(
            // Column 350 + gap 24 + dock 88 = 462 of 1280.
            Case(MAINSTREAM, DriverSide.RIGHT, DockPosition.RIGHT, expected = 0.3609375f),
            // The column alone: 374 of 1280.
            Case(MAINSTREAM, DriverSide.RIGHT, DockPosition.BOTTOM, expected = 0.2921875f),
            // The column moves left with the driver; the dock alone: 88 of 1280.
            Case(MAINSTREAM, DriverSide.LEFT, DockPosition.RIGHT, expected = 0.06875f),
            // No cards, the dock alone: 88 of 1280.
            Case(MAINSTREAM, DriverSide.RIGHT, DockPosition.RIGHT, expected = 0.06875f, cards = false),
            // Compact head unit: column 341.2 (40 % of 853) + gap 12 + dock 76 = 429.2 of 853.
            Case(DpSize(853.dp, 512.dp), DriverSide.RIGHT, DockPosition.RIGHT, expected = 0.50317f),
            // Portrait has no side column: the dock alone, 76 of 412.
            Case(DpSize(412.dp, 915.dp), DriverSide.RIGHT, DockPosition.RIGHT, expected = 0.18447f),
        ).forEach { case ->
            assertEquals(case.toString(), case.expected, case.layout().rightSafeFraction, TOLERANCE)
        }

    @Test
    fun bottom_card_band_caps_on_the_tallest_portrait() =
        // (1920 − 88) × 0.52 = 952.64, held at the 680 dp cap.
        assertEquals(680f, layoutAt(DpSize(1200.dp, 1920.dp)).bottomCardBand.value, TOLERANCE)

    @Test
    fun bottom_card_band_follows_the_height_below_the_cap() =
        listOf(
            // (1365 − 88) × 0.52.
            DpSize(1024.dp, 1365.dp) to 664.04f,
            // (1280 − 88) × 0.52.
            DpSize(800.dp, 1280.dp) to 619.84f,
            // Compact: (915 − 76) × 0.52.
            DpSize(412.dp, 915.dp) to 436.28f,
        ).forEach { (viewport, expected) ->
            assertEquals(viewport.toString(), expected, layoutAt(viewport).bottomCardBand.value, TOLERANCE)
        }

    @Test
    fun info_cards_fit_one_row_from_the_music_card_two_minimum_pair_cards_and_two_gaps() =
        // 296 + 2 × 160 + 2 × 24 = 664 px at one pixel per dp.
        listOf(664 to true, 663 to false, 900 to true).forEach { (band, expected) ->
            assertEquals(band.toString(), expected, fitsOneRow(band, density = 1f))
        }

    @Test
    fun info_cards_fit_one_row_judges_in_the_pixels_the_row_is_split_in() =
        // At 1.002 px per dp the music card is 297 px, the gaps 24 and the pair cards at least 161 (160 dp rounded
        // up): 297 + 2 × 161 + 2 × 24 = 667. 666 px is 664.7 dp, but it would leave a pair card 160 px, under 160 dp.
        listOf(666 to false, 667 to true).forEach { (band, expected) ->
            assertEquals(band.toString(), expected, fitsOneRow(band, density = 1.002f))
        }

    @Test
    fun landscape_card_width_is_the_column_less_its_one_margin() =
        listOf(
            // 40 % of 800 = 320, less the 24 dp margin.
            DpSize(800.dp, 1280.dp) to 296f,
            // Clamped at 350, less 24.
            DpSize(1200.dp, 1920.dp) to 326f,
            // Compact: clamped at 260, less 12.
            DpSize(412.dp, 915.dp) to 248f,
        ).forEach { (viewport, expected) ->
            assertEquals(viewport.toString(), expected, layoutAt(viewport).landscapeCardWidth.value, TOLERANCE)
        }

    @Test
    fun landscape_has_no_bottom_card_band() = assertEquals(0f, layoutAt(MAINSTREAM).bottomCardBand.value, TOLERANCE)

    private fun fitsOneRow(
        bandWidth: Int,
        density: Float,
    ) = infoCardsFitOneRow(bandWidth, musicWidth = 296.dp, cardGap = 24.dp, density = Density(density))

    private data class Case(
        val viewport: DpSize,
        val driverSide: DriverSide,
        val dockPosition: DockPosition,
        val expected: Float,
        val cards: Boolean = true,
    ) {
        fun layout(): DashboardLayout =
            dashboardLayout(
                viewport = viewport,
                settings =
                    PreviewDashboardSettings.copy(
                        driverSide = driverSide,
                        dockPosition = dockPosition,
                        panels = PanelVisibility(calendar = cards, weather = cards, music = cards),
                    ),
            )
    }

    private fun layoutAt(viewport: DpSize): DashboardLayout = dashboardLayout(viewport, PreviewDashboardSettings)

    private companion object {
        const val TOLERANCE = 1e-3f
        val MAINSTREAM = DpSize(1280.dp, 720.dp)
    }
}
