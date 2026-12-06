package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.testfixtures.fakeAddress
import io.github.seijikohara.femto.testfixtures.fakeNowPlaying
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.ui.home.HomeUiState
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test

class DashboardScaffoldTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun renders_all_panels_when_data_is_present() {
        // location = null keeps the map pane on its static fallback, so the test
        // exercises the scaffold layout without standing up a MapLibre GL surface.
        // The clock overlay self-times from the wall clock, so the dashboard has
        // no deterministic time string to assert; the map fallback, weather,
        // music, and dock panels carry the stable assertions instead.
        val uiState =
            HomeUiState.Initial.copy(
                location = null,
                address = fakeAddress(),
                weather = fakeWeatherSnapshot(),
                musicState = MusicCardState.Playing(fakeNowPlaying()),
            )
        rule.setContent {
            FemtoTheme {
                DashboardScaffold(
                    uiState = uiState,
                    settings = PreviewDashboardSettings,
                    onAction = {},
                )
            }
        }
        rule.onNodeWithText("Map unavailable").assertIsDisplayed()
        rule.onNodeWithText("Headlights").assertIsDisplayed()
        rule.onNodeWithContentDescription("Apps").assertIsDisplayed()
    }

    @Test
    fun tapping_outside_an_open_panel_dismisses_it() {
        val uiState =
            HomeUiState.Initial.copy(
                location = null,
                weather = fakeWeatherSnapshot(),
                musicState = MusicCardState.Playing(fakeNowPlaying()),
            )
        rule.setContent {
            FemtoTheme(motionTier = MotionTier.OFF) {
                DashboardScaffold(
                    uiState = uiState,
                    settings = PreviewDashboardSettings,
                    onAction = {},
                )
            }
        }
        rule.onNodeWithContentDescription("Open full-screen weather").performClick()
        rule.onNodeWithContentDescription("Collapse").assertIsDisplayed()
        // A tap on the margin ring outside the panel dismisses it. The mid-left
        // screen edge sits inside the ring on every orientation: the panel is
        // inset by the outer padding, and the cards/dock live on other edges.
        rule.onRoot().performTouchInput { click(Offset(5f, height / 2f)) }
        rule.onNodeWithContentDescription("Collapse").assertDoesNotExist()
    }
}
