package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.music.MusicCommand
import io.github.seijikohara.femto.data.music.NowPlaying
import io.github.seijikohara.femto.data.music.SPECTRUM_BAND_COUNT
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.FAKE_MUSIC_APP_NAME
import io.github.seijikohara.femto.testfixtures.FAKE_TRACK_ALBUM
import io.github.seijikohara.femto.testfixtures.MainLooperDrainRule
import io.github.seijikohara.femto.testfixtures.endIdle
import io.github.seijikohara.femto.testfixtures.fakeNowPlaying
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The music card's own taps and switches: a transport button keeps its tap from the card's open-the-app tap, with and
 * without the spectrum behind it, the connect and nothing-playing states dispatch their calls, and the album line
 * shows unless the album switch drops it. The art and eyebrow taps are `MusicCardLastPlayedClickTest`; the goldens pin the pixels.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class MusicCardTest {
    // The spectrum's frame loop runs until its bars settle.
    @get:Rule(order = 0)
    val mainLooperDrainRule = MainLooperDrainRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    @Test
    fun tapping_a_transport_control_does_not_launch_the_source() {
        var launched: String? = null
        var command: MusicCommand? = null
        rule.setContent {
            FemtoTheme {
                MusicCard(
                    state = MusicCardState.Playing(fakeNowPlaying()),
                    onCommand = { command = it },
                    onConnect = {},
                    onLaunchSource = { launched = it },
                    onExpand = {},
                    onPlay = {},
                    onResume = {},
                )
            }
        }
        // The transport button consumes its tap, so the card-wide launch must not fire.
        rule.onNodeWithContentDescription(stringRes(R.string.music_play_pause)).performClickAndSettle(rule)
        assertEquals(MusicCommand.PlayPause, command)
        assertEquals(null, launched)
    }

    @Test
    fun spectrum_background_does_not_intercept_transport_taps() {
        var command: MusicCommand? = null
        // A non-null spectrum drives SpectrumBackground's withFrameNanos loop,
        // which runs a frame at a time until the bars reach the fixture's static
        // levels and then parks until the next distinct capture. The clock is
        // held so the tap lands while the loop still waits for its frames;
        // endIdle() then runs the frames until the loop parks, so the test ends
        // with no frame pending.
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FemtoTheme {
                MusicCard(
                    state = MusicCardState.Playing(fakeNowPlaying()),
                    onCommand = { command = it },
                    onConnect = {},
                    onLaunchSource = {},
                    onExpand = {},
                    onPlay = {},
                    onResume = {},
                    spectrum = MutableStateFlow(FloatArray(SPECTRUM_BAND_COUNT) { 0.6f }),
                )
            }
        }
        // The spectrum canvas overlays the transport strip's bounds; the
        // buttons draw above it and must keep receiving their taps.
        rule.onNodeWithContentDescription(stringRes(R.string.music_play_pause)).assertIsDisplayed().performClick()
        assertEquals(MusicCommand.PlayPause, command)
        rule.endIdle()
    }

    @Test
    fun renders_connect_cta_and_dispatches_when_permission_missing() {
        var tapped = false
        rule.setContent {
            FemtoTheme {
                MusicCard(
                    state = MusicCardState.NeedsPermission,
                    onCommand = {},
                    onConnect = { tapped = true },
                    onLaunchSource = {},
                    onExpand = {},
                    onPlay = {},
                    onResume = {},
                )
            }
        }
        rule
            .onNodeWithText(stringRes(R.string.music_connect_cta))
            .assertIsDisplayed()
            .performClickAndSettle(rule)
        assertTrue(tapped)
    }

    @Test
    fun tapping_the_empty_state_invokes_onPlay() {
        var played = false
        rule.setContent {
            FemtoTheme {
                MusicCard(
                    state = MusicCardState.NoActiveSession,
                    onCommand = {},
                    onConnect = {},
                    onLaunchSource = {},
                    onExpand = {},
                    onPlay = { played = true },
                    onResume = {},
                )
            }
        }
        rule.onNodeWithText(stringRes(R.string.music_nothing_playing)).performClickAndSettle(rule)
        assertTrue(played)
    }

    @Test
    fun renders_album_when_present() {
        rule.setContent {
            FemtoTheme {
                MusicCard(
                    state = MusicCardState.Playing(fakeNowPlaying(album = FAKE_TRACK_ALBUM)),
                    onCommand = {},
                    onConnect = {},
                    onLaunchSource = {},
                    onExpand = {},
                    onPlay = {},
                    onResume = {},
                )
            }
        }
        rule.onNodeWithText(FAKE_TRACK_ALBUM).assertIsDisplayed()
    }

    @Test
    fun hides_album_when_musicShowAlbum_false() {
        rule.setContent {
            FemtoTheme {
                MusicCard(
                    state = MusicCardState.Playing(fakeNowPlaying(album = FAKE_TRACK_ALBUM)),
                    onCommand = {},
                    onConnect = {},
                    onLaunchSource = {},
                    onExpand = {},
                    onPlay = {},
                    onResume = {},
                    showAlbum = false,
                )
            }
        }
        rule.onNodeWithText(FAKE_TRACK_ALBUM).assertDoesNotExist()
    }

    @Test
    fun eyebrow_names_the_app_by_its_installed_name() {
        setPlayingCard(fakeNowPlaying(appLabel = FAKE_MUSIC_APP_NAME))

        rule.onNodeWithText(FAKE_MUSIC_APP_NAME.uppercase(), useUnmergedTree = true).assertExists()
    }

    @Test
    fun open_action_names_the_app_by_its_installed_name() {
        setPlayingCard(fakeNowPlaying(appLabel = FAKE_MUSIC_APP_NAME))

        rule.onNode(hasClickLabel(stringRes(R.string.music_open_source, FAKE_MUSIC_APP_NAME))).assertExists()
    }

    @Test
    fun eyebrow_reads_now_playing_when_the_app_has_no_known_name() {
        setPlayingCard(fakeNowPlaying(appLabel = null))

        rule.onNodeWithText(stringRes(R.string.music_now_playing).uppercase(), useUnmergedTree = true).assertExists()
    }

    @Test
    fun open_action_names_the_music_app_when_the_app_has_no_known_name() {
        setPlayingCard(fakeNowPlaying(appLabel = null))

        rule.onNode(hasClickLabel(stringRes(R.string.music_open_music_app))).assertExists()
    }

    private fun setPlayingCard(nowPlaying: NowPlaying) =
        rule.setContent {
            FemtoTheme {
                MusicCard(
                    state = MusicCardState.Playing(nowPlaying),
                    onCommand = {},
                    onConnect = {},
                    onLaunchSource = {},
                    onExpand = {},
                    onPlay = {},
                    onResume = {},
                )
            }
        }

    // The card-wide open-the-app tap is announced by its click label, not a content description.
    private fun hasClickLabel(label: String) =
        SemanticsMatcher("has the click label \"$label\"") { node ->
            node.config.getOrNull(SemanticsActions.OnClick)?.label == label
        }
}
