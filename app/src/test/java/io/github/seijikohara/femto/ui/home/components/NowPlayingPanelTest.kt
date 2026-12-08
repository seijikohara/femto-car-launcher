package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.music.MusicCommand
import io.github.seijikohara.femto.data.music.NowPlaying
import io.github.seijikohara.femto.data.music.QueueEntry
import io.github.seijikohara.femto.data.music.RepeatMode
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.FAKE_MUSIC_APP_NAME
import io.github.seijikohara.femto.testfixtures.FAKE_MUSIC_PACKAGE
import io.github.seijikohara.femto.testfixtures.fakeNowPlaying
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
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
 * The full-screen player's taps and capability gates: collapse and open-the-app dispatch, the seek surface exists only
 * with the seek capability, shuffle and repeat show only with their capabilities and dispatch and expose their toggle
 * state, and the queue shows and dispatches only with the skip-to-item capability. The goldens in
 * `NowPlayingPanelScreenshotTest` pin the metadata, the album switch and the bare panel's pixels.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class NowPlayingPanelTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun collapse_button_invokes_onClose() {
        var closed = false
        rule.setContent {
            FemtoTheme {
                NowPlayingPanel(
                    nowPlaying = fakeNowPlaying(),
                    onCommand = {},
                    onLaunchSource = {},
                    onClose = { closed = true },
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.music_collapse_player)).performClickAndSettle(rule)
        assertTrue(closed)
    }

    @Test
    fun open_source_button_launches_the_session_package() {
        var launched: String? = null
        setPanel(fakeNowPlaying(appLabel = FAKE_MUSIC_APP_NAME), onLaunchSource = { launched = it })
        rule
            .onNodeWithContentDescription(stringRes(R.string.music_open_source, FAKE_MUSIC_APP_NAME))
            .performClickAndSettle(rule)
        assertEquals(FAKE_MUSIC_PACKAGE, launched)
    }

    @Test
    fun open_source_button_names_the_music_app_when_the_app_has_no_known_name() {
        setPanel(fakeNowPlaying(appLabel = null))
        rule.onNodeWithContentDescription(stringRes(R.string.music_open_music_app)).assertExists()
    }

    @Test
    fun top_bar_names_the_app_by_its_installed_name() {
        setPanel(fakeNowPlaying(appLabel = FAKE_MUSIC_APP_NAME))
        rule.onNodeWithText(FAKE_MUSIC_APP_NAME, substring = true, ignoreCase = true).assertExists()
    }

    @Test
    fun top_bar_reads_now_playing_when_the_app_has_no_known_name() {
        setPanel(fakeNowPlaying(appLabel = null))
        rule.onNodeWithText(stringRes(R.string.music_now_playing), substring = true, ignoreCase = true).assertExists()
    }

    @Test
    fun seek_gesture_surface_is_absent_without_the_capability() {
        rule.setContent {
            FemtoTheme {
                NowPlayingPanel(
                    nowPlaying = fakeNowPlaying(canSeek = false),
                    onCommand = {},
                    onLaunchSource = {},
                    onClose = {},
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.music_seek)).assertDoesNotExist()
    }

    @Test
    fun seek_gesture_surface_is_present_with_the_capability() {
        rule.setContent {
            FemtoTheme {
                NowPlayingPanel(
                    nowPlaying = fakeNowPlaying(canSeek = true),
                    onCommand = {},
                    onLaunchSource = {},
                    onClose = {},
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.music_seek)).assertIsDisplayed()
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
        rule.onNodeWithContentDescription(stringRes(R.string.music_shuffle)).assertDoesNotExist()
        rule.onNodeWithContentDescription(stringRes(R.string.music_repeat)).assertDoesNotExist()
    }

    @Test
    fun shuffle_tap_dispatches_ToggleShuffle() {
        val commands = mutableListOf<MusicCommand>()
        rule.setContent {
            FemtoTheme {
                NowPlayingPanel(
                    nowPlaying = fakeNowPlaying(canShuffle = true, canRepeat = true),
                    onCommand = { commands += it },
                    onLaunchSource = {},
                    onClose = {},
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.music_shuffle)).performClickAndSettle(rule)
        rule.onNodeWithContentDescription(stringRes(R.string.music_repeat)).performClickAndSettle(rule)
        assertEquals(listOf<MusicCommand>(MusicCommand.ToggleShuffle, MusicCommand.CycleRepeat), commands)
    }

    @Test
    fun shuffle_and_repeat_expose_their_toggle_state() {
        rule.setContent {
            FemtoTheme {
                NowPlayingPanel(
                    nowPlaying = fakeNowPlaying(
                        canShuffle = true,
                        canRepeat = true,
                        shuffleOn = false,
                        repeatMode = RepeatMode.ONE,
                    ),
                    onCommand = {},
                    onLaunchSource = {},
                    onClose = {},
                )
            }
        }
        rule.onNodeWithContentDescription(stringRes(R.string.music_shuffle)).assertIsOff()
        rule
            .onNodeWithContentDescription(stringRes(R.string.music_repeat))
            .assertIsOn()
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.StateDescription,
                    stringRes(R.string.music_repeat_one),
                ),
            )
    }

    @Test
    fun queue_is_hidden_without_the_capability_even_when_populated() {
        rule.setContent {
            FemtoTheme {
                NowPlayingPanel(
                    nowPlaying =
                        fakeNowPlaying(
                            canSkipToQueueItem = false,
                            queue = listOf(QueueEntry(1L, "Next Track", null)),
                        ),
                    onCommand = {},
                    onLaunchSource = {},
                    onClose = {},
                )
            }
        }
        rule.onNodeWithText("Next Track").assertDoesNotExist()
    }

    @Test
    fun queue_entry_tap_dispatches_SkipToQueueItem() {
        val commands = mutableListOf<MusicCommand>()
        rule.setContent {
            FemtoTheme {
                NowPlayingPanel(
                    nowPlaying =
                        fakeNowPlaying(
                            canSkipToQueueItem = true,
                            queue = listOf(QueueEntry(42L, "Next Track", "The Wayfinders")),
                        ),
                    onCommand = { commands += it },
                    onLaunchSource = {},
                    onClose = {},
                )
            }
        }
        rule.onNodeWithText("Next Track").performClickAndSettle(rule)
        assertEquals(listOf<MusicCommand>(MusicCommand.SkipToQueueItem(42L)), commands)
    }

    private fun setPanel(
        nowPlaying: NowPlaying,
        onLaunchSource: (String) -> Unit = {},
    ) = rule.setContent {
        FemtoTheme {
            NowPlayingPanel(
                nowPlaying = nowPlaying,
                onCommand = {},
                onLaunchSource = onLaunchSource,
                onClose = {},
            )
        }
    }
}
