package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.testfixtures.fakeNowPlaying
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test

class MusicCardTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun renders_track_artist_and_transport_when_playing() {
        rule.setContent {
            FemtoTheme {
                MusicCard(
                    state = MusicCardState.Playing(fakeNowPlaying()),
                    onCommand = {},
                    onConnect = {},
                    onLaunchSource = {},
                    onExpand = {},
                    onPlay = {},
                    onResume = {},
                )
            }
        }
        rule.onNodeWithText("Headlights").assertIsDisplayed()
        rule.onNodeWithText("The Static Drive", substring = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Play / pause").assertIsDisplayed()
    }

    @Test
    fun renders_album_when_present() {
        rule.setContent {
            FemtoTheme {
                MusicCard(
                    state = MusicCardState.Playing(fakeNowPlaying(album = "Late Shift")),
                    onCommand = {},
                    onConnect = {},
                    onLaunchSource = {},
                    onExpand = {},
                    onPlay = {},
                    onResume = {},
                )
            }
        }
        rule.onNodeWithText("Late Shift").assertIsDisplayed()
    }

    @Test
    fun renders_nothing_playing_placeholder_when_no_active_session() {
        rule.setContent {
            FemtoTheme {
                MusicCard(
                    state = MusicCardState.NoActiveSession,
                    onCommand = {},
                    onConnect = {},
                    onLaunchSource = {},
                    onExpand = {},
                    onPlay = {},
                    onResume = {},
                )
            }
        }
        rule.onNodeWithText("Nothing is playing").assertIsDisplayed()
    }
}
