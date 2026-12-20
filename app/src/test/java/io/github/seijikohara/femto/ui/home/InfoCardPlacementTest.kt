package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.data.display.InfoCardSlot
import io.github.seijikohara.femto.data.infopanel.InfoPanelSnapshot
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.testfixtures.unmergedBoundsOf
import io.github.seijikohara.femto.ui.home.components.CALENDAR_CARD_TAG
import io.github.seijikohara.femto.ui.home.components.INFO_CARD_TAG
import io.github.seijikohara.femto.ui.home.components.MUSIC_CARD_TAG
import io.github.seijikohara.femto.ui.home.components.PanelVisibility
import io.github.seijikohara.femto.ui.home.components.WEATHER_CARD_TAG
import io.github.seijikohara.femto.ui.home.components.sampleInfoSnapshot
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Where the info card goes among the cards (FloatingCardColumn): nowhere with its setting off; with nothing sent, its
 * empty state; in the place of its slot, the card there stepping aside, at the height of the card beside it; across
 * the column's width when it is the pair's only card, for either driver side.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class InfoCardPlacementTest {
    @get:Rule
    val rule = createComposeRule()

    private fun setDashboard(
        panels: PanelVisibility = PanelVisibility(info = true),
        info: InfoPanelSnapshot = sampleInfoSnapshot(),
        driverSide: DriverSide = DriverSide.RIGHT,
    ) {
        rule.setContent {
            FemtoTheme {
                TestDashboard(
                    uiState = DashboardFixtures.state.copy(info = info),
                    panels = panels,
                    driverSide = driverSide,
                    clock = DashboardFixtures.fixedClock,
                    mapSurface = { _, _ -> Box(Modifier.fillMaxSize()) },
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun no_info_card_with_its_setting_off() {
        setDashboard(panels = PanelVisibility(info = false))
        rule.onNodeWithTag(INFO_CARD_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun info_card_shows_its_empty_state_without_data() {
        setDashboard(info = InfoPanelSnapshot.Empty)
        rule.onNodeWithText(stringRes(R.string.info_empty)).assertIsDisplayed()
    }

    @Test
    fun info_card_takes_the_weather_cards_place_by_default() {
        setDashboard()
        rule.onNodeWithTag(WEATHER_CARD_TAG, useUnmergedTree = true).assertDoesNotExist()
        val calendar = rule.unmergedBoundsOf(CALENDAR_CARD_TAG)
        val info = rule.unmergedBoundsOf(INFO_CARD_TAG)
        assertEquals(calendar.top, info.top)
        assertEquals(calendar.height, info.height)
        assertTrue(info.left >= calendar.right, "info card $info is not after the calendar $calendar")
    }

    @Test
    fun info_card_takes_the_calendars_place_when_set_to_lead() {
        setDashboard(panels = PanelVisibility(info = true, infoSlot = InfoCardSlot.LEADING))
        rule.onNodeWithTag(CALENDAR_CARD_TAG, useUnmergedTree = true).assertDoesNotExist()
        val weather = rule.unmergedBoundsOf(WEATHER_CARD_TAG)
        val info = rule.unmergedBoundsOf(INFO_CARD_TAG)
        assertEquals(weather.top, info.top)
        assertEquals(weather.height, info.height)
        assertTrue(info.right <= weather.left, "info card $info is not before the weather card $weather")
    }

    @Test
    fun info_card_alone_takes_the_whole_width() {
        setDashboard(panels = PanelVisibility(calendar = false, weather = false, info = true))
        assertAloneOverMusic()
    }

    // A left-hand driver mirrors the pair (calendarTrailing); a lone card takes the whole width all the same.
    @Test
    fun info_card_alone_takes_the_whole_width_for_a_left_hand_driver() {
        setDashboard(
            panels = PanelVisibility(calendar = false, weather = false, info = true, infoSlot = InfoCardSlot.LEADING),
            driverSide = DriverSide.LEFT,
        )
        assertAloneOverMusic()
    }

    private fun assertAloneOverMusic() {
        val info = rule.unmergedBoundsOf(INFO_CARD_TAG)
        val music = rule.unmergedBoundsOf(MUSIC_CARD_TAG)
        assertEquals(music.left, info.left)
        assertEquals(music.width, info.width)
        assertTrue(info.bottom <= music.top, "info card $info is not over the music card $music")
    }
}
