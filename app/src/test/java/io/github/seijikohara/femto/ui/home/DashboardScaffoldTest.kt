package io.github.seijikohara.femto.ui.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.FAKE_TRACK_TITLE
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.testfixtures.fakeNowPlaying
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.home.components.PanelVisibility
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The dashboard shell: the panel visibility flags drop the info pane while the map and the dock stay, and a card's
 * panel opens from the card and collapses back to it. `LocationReading.NoPermission` keeps the map on its static
 * fallback, as in [PanelDismissTest].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class DashboardScaffoldTest {
    @get:Rule
    val rule = createComposeRule()

    private val uiState =
        HomeUiState.Initial.copy(
            locationReading = LocationReading.NoPermission,
            weather = fakeWeatherSnapshot(),
            musicState = MusicCardState.Playing(fakeNowPlaying()),
        )

    @Test
    fun hides_info_panels_disabled_by_visibility_flags() {
        // Disabling every info-pane panel drops the whole info pane, so none of
        // their content renders while the map and dock stay put.
        rule.setContent {
            FemtoTheme {
                TestDashboard(
                    uiState = uiState,
                    panels = PanelVisibility(calendar = false, weather = false, music = false),
                )
            }
        }
        rule.onNodeWithText(FAKE_TRACK_TITLE).assertDoesNotExist()
        rule.onNodeWithText(stringRes(R.string.map_unavailable)).assertIsDisplayed()
        rule.onNodeWithContentDescription(stringRes(R.string.nav_apps)).assertIsDisplayed()
    }

    // Before the sources speak, the dashboard cannot tell a missing grant from a
    // slow source: a cold start must not ask a user who granted everything.
    @Test
    fun the_initial_state_shows_neither_grant_prompt() {
        rule.setContent {
            FemtoTheme {
                TestDashboard(uiState = HomeUiState.Initial)
            }
        }
        rule.onNodeWithText(stringRes(R.string.map_unavailable)).assertDoesNotExist()
        rule.onNodeWithText(stringRes(R.string.map_permission_cta)).assertDoesNotExist()
        rule.onNodeWithText(stringRes(R.string.music_connect_cta)).assertDoesNotExist()
    }

    // After a head-unit reboot the first fix can take minutes; the map must not
    // ask for a grant the user gave.
    @Test
    fun a_granted_location_without_a_fix_shows_no_grant_prompt() {
        rule.setContent {
            FemtoTheme {
                TestDashboard(uiState = uiState.copy(locationReading = LocationReading.Searching))
            }
        }
        rule.onNodeWithText(stringRes(R.string.map_waiting_for_fix)).assertIsDisplayed()
        rule.onNodeWithText(stringRes(R.string.map_permission_cta)).assertDoesNotExist()
    }

    @Test
    fun a_missing_location_grant_shows_the_grant_prompt() {
        rule.setContent {
            FemtoTheme {
                TestDashboard(uiState = uiState.copy(locationReading = LocationReading.NoPermission))
            }
        }
        rule.onNodeWithText(stringRes(R.string.map_permission_cta)).assertIsDisplayed()
    }

    @Test
    fun expanding_the_weather_card_opens_the_panel_and_collapsing_returns_to_the_card() {
        // MotionTier.OFF makes maximize/minimize instant, so the panel's presence is
        // deterministic without waiting on enter/exit animations.
        rule.setContent {
            FemtoTheme(motionTier = MotionTier.OFF) {
                TestDashboard(uiState = uiState)
            }
        }
        val collapse = stringRes(R.string.panel_collapse)
        // No panel is open yet, so the shared Collapse affordance (panel_collapse) is absent.
        rule.onNodeWithContentDescription(collapse).assertDoesNotExist()
        // The weather card's whole body is the maximize affordance (weather_expand);
        // tapping it opens the full-screen weather panel, whose top bar shows Collapse.
        rule.onNodeWithContentDescription(stringRes(R.string.weather_expand)).performClickAndSettle(rule)
        rule.onNodeWithContentDescription(collapse).assertIsDisplayed()
        // Collapsing returns to the card: the panel and its Collapse affordance are gone.
        rule.onNodeWithContentDescription(collapse).performClickAndSettle(rule)
        rule.onNodeWithContentDescription(collapse).assertDoesNotExist()
    }
}
