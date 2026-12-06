package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.testfixtures.fakeNowPlaying
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
    fun keeps_paused_session_on_screen_instead_of_collapsing_to_empty() {
        rule.setContent {
            FemtoTheme {
                MusicCard(
                    state = MusicCardState.Playing(fakeNowPlaying(isPlaying = false)),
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
        rule.onNodeWithContentDescription("Play / pause").assertIsDisplayed()
    }

    @Test
    fun tapping_the_card_dispatches_launch_with_the_source_package() {
        var launched: String? = null
        rule.setContent {
            FemtoTheme {
                MusicCard(
                    state = MusicCardState.Playing(fakeNowPlaying()),
                    onCommand = {},
                    onConnect = {},
                    onLaunchSource = { launched = it },
                    onExpand = {},
                    onPlay = {},
                    onResume = {},
                )
            }
        }
        // The whole card (outside the transport controls) opens the source app.
        // Tapping the title — a non-interactive child — reaches the card's clickable.
        rule.onNodeWithText("Headlights").performClick()
        assertEquals("com.example.music", launched)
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

    @Test
    fun album_art_tap_invokes_onExpand() {
        var expanded = false
        rule.setContent {
            FemtoTheme {
                MusicCard(
                    state = MusicCardState.Playing(fakeNowPlaying()),
                    onCommand = {},
                    onConnect = {},
                    onLaunchSource = {},
                    onExpand = { expanded = true },
                    onPlay = {},
                    onResume = {},
                )
            }
        }
        rule.onNodeWithContentDescription("Open full-screen player").performClick()
        assertTrue(expanded)
    }

    @Test
    fun source_eyebrow_tap_invokes_onExpand() {
        var expanded = false
        rule.setContent {
            FemtoTheme {
                MusicCard(
                    state = MusicCardState.Playing(fakeNowPlaying()),
                    onCommand = {},
                    onConnect = {},
                    onLaunchSource = {},
                    onExpand = { expanded = true },
                    onPlay = {},
                    onResume = {},
                    showArt = false,
                )
            }
        }
        rule.onNodeWithContentDescription("Open the full-screen player").performClick()
        assertTrue(expanded)
    }

    @Test
    fun eyebrow_expand_is_distinct_from_art_expand() {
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
        // Both affordances coexist when art is shown; distinct labels keep each
        // addressable and keep album_art_tap_invokes_onExpand unambiguous.
        rule.onNodeWithContentDescription("Open full-screen player").assertExists()
        rule.onNodeWithContentDescription("Open the full-screen player").assertExists()
    }
}
