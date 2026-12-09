package io.github.seijikohara.femto.ui.home.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.fakeNowPlaying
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
 * The media transport and the playback progress keep their left-to-right order in Arabic, a right-to-left language,
 * on the music card and in the full-screen player alike. Material's bidirectionality guidance leaves media playback
 * controls and the media progress unmirrored: they follow the direction of the tape, not the direction of reading.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ar-rEG-" + DashboardGeometries.HEAD_UNIT_853X512)
class MediaControlsRtlTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `the card keeps previous left of next`() {
        showCard()

        assertPreviousLeftOfNext()
    }

    @Test
    fun `the player keeps previous left of next`() {
        showPlayer()

        assertPreviousLeftOfNext()
    }

    @Test
    fun `the card keeps the elapsed time left of the total`() {
        showCard()

        assertElapsedLeftOfTotal()
    }

    @Test
    fun `the player keeps the elapsed time left of the total`() {
        showPlayer()

        assertElapsedLeftOfTotal()
    }

    @Test
    fun `the card's progress fills from the left`() {
        showCard()

        assertFillsFromLeft(rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)))
    }

    @Test
    fun `the player's seek bar fills from the left`() {
        showPlayer()

        assertFillsFromLeft(rule.onNodeWithContentDescription(stringRes(R.string.music_seek)))
    }

    private var layoutDirection: LayoutDirection? = null
    private var fill = Color.Unspecified
    private var track = Color.Unspecified

    private fun showCard() =
        show {
            MusicCard(
                state = MusicCardState.Playing(TRACK),
                onCommand = {},
                onConnect = {},
                onLaunchSource = {},
                onExpand = {},
                onPlay = {},
                onResume = {},
            )
        }

    private fun showPlayer() =
        show {
            NowPlayingPanel(nowPlaying = TRACK, onCommand = {}, onLaunchSource = {}, onClose = {})
        }

    // The layout direction is read back so a locale that fails to turn the layout right to left fails every test
    // instead of passing it on a left-to-right layout.
    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            FemtoTheme {
                layoutDirection = LocalLayoutDirection.current
                fill = MaterialTheme.colorScheme.primary
                track = MaterialTheme.colorScheme.outlineVariant
                content()
            }
        }
        rule.waitForIdle()
        assertEquals(LayoutDirection.Rtl, layoutDirection)
    }

    private fun assertPreviousLeftOfNext() {
        val previous = rule.onNodeWithContentDescription(stringRes(R.string.music_skip_previous)).left()
        val next = rule.onNodeWithContentDescription(stringRes(R.string.music_skip_next)).left()
        assertTrue(previous < next, "previous at $previous, next at $next")
    }

    // The unmerged tree: the card's tap target merges the two times into one node.
    private fun assertElapsedLeftOfTotal() {
        val elapsed = rule.onNodeWithText(ELAPSED, useUnmergedTree = true).left()
        val total = rule.onNodeWithText(TOTAL, useUnmergedTree = true).left()
        assertTrue(elapsed < total, "elapsed at $elapsed, total at $total")
    }

    // The fixture's position is a third of the track: the bar's first tenth is filled and its last tenth is not.
    private fun assertFillsFromLeft(bar: SemanticsNodeInteraction) {
        val pixels = bar.captureToImage().toPixelMap()
        val middle = pixels.height / 2
        val left = pixels[pixels.width / 10, middle]
        val right = pixels[pixels.width * 9 / 10, middle]
        assertTrue(left.isNearer(fill, track) && right.isNearer(track, fill), "left $left, right $right")
    }

    private fun SemanticsNodeInteraction.left() = getUnclippedBoundsInRoot().left

    private fun Color.isNearer(
        color: Color,
        other: Color,
    ): Boolean = distanceTo(color) < distanceTo(other)

    private fun Color.distanceTo(other: Color): Float =
        listOf(red - other.red, green - other.green, blue - other.blue).sumOf { (it * it).toDouble() }.toFloat()

    private companion object {
        // Paused, so the position holds where the fixture puts it.
        val TRACK = fakeNowPlaying(isPlaying = false, canSeek = true)
        val ELAPSED = formatMillis(TRACK.positionMs)
        val TOTAL = formatMillis(TRACK.durationMs)
    }
}
