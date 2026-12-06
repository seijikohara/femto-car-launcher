package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import io.github.seijikohara.femto.testfixtures.fakeNowPlaying
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test

class NowPlayingPanelTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun renders_full_metadata() {
        rule.setContent {
            FemtoTheme {
                NowPlayingPanel(
                    nowPlaying = fakeNowPlaying(),
                    onCommand = {},
                    onLaunchSource = {},
                    onClose = {},
                )
            }
        }
        rule.onNodeWithText("Headlights").assertIsDisplayed()
        rule.onNodeWithText("The Static Drive").assertIsDisplayed()
        rule.onNodeWithText("Late Shift").assertIsDisplayed()
    }

    @Test
    fun hides_album_when_showAlbum_false() {
        rule.setContent {
            FemtoTheme {
                NowPlayingPanel(
                    nowPlaying = fakeNowPlaying(),
                    onCommand = {},
                    onLaunchSource = {},
                    onClose = {},
                    showAlbum = false,
                )
            }
        }
        rule.onNodeWithText("Headlights").assertIsDisplayed()
        rule.onNodeWithText("Late Shift").assertDoesNotExist()
    }

    @Test
    fun shuffle_and_repeat_are_hidden_without_capabilities() {
        rule.setContent {
            FemtoTheme {
                NowPlayingPanel(
                    nowPlaying = fakeNowPlaying(canShuffle = false, canRepeat = false),
                    onCommand = {},
                    onLaunchSource = {},
                    onClose = {},
                )
            }
        }
        rule.onNodeWithContentDescription("Shuffle").assertDoesNotExist()
        rule.onNodeWithContentDescription("Repeat").assertDoesNotExist()
    }
}
