package io.github.seijikohara.femto.ui.home.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.commit
import io.github.seijikohara.femto.testfixtures.countOf
import io.github.seijikohara.femto.testfixtures.finishTransitions
import io.github.seijikohara.femto.testfixtures.settleAndHoldClock
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * The locate button's look and the transport's play / pause glyph dissolve on their boolean: mid-dissolve both looks
 * are composed, afterwards only the new one, and with motion off the switch is immediate. Each component takes its tier
 * from the theme. No settled frame shows a dissolve, so the clock is held and each assertion picks its frame.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class GlyphDissolveTest {
    @get:Rule
    val rule = createComposeRule()

    private var flag by mutableStateOf(true)

    private fun setComponent(
        motionTier: MotionTier,
        content: @Composable (Boolean) -> Unit,
    ) {
        rule.setContent { FemtoTheme(motionTier = motionTier) { content(flag) } }
        rule.settleAndHoldClock()
    }

    private fun setLocate(motionTier: MotionTier = MotionTier.STANDARD) =
        setComponent(motionTier) { following ->
            MapControlColumn(
                showLocate = true,
                following = following,
                onLocate = {},
                onZoomIn = {},
                onZoomOut = {},
                hazeState = rememberHazeState(),
                glassConfig = GlassConfig(),
            )
        }

    private fun setTransport(motionTier: MotionTier = MotionTier.STANDARD) =
        setComponent(motionTier) { playing -> TransportRow(isPlaying = playing, onCommand = {}) }

    private fun locateLooks() =
        rule.countOf(hasTestTag(LOCATE_FOLLOWING_TAG)) to rule.countOf(hasTestTag(LOCATE_DETACHED_TAG))

    private fun transportGlyphs() =
        rule.countOf(hasTestTag(PAUSE_GLYPH_TAG)) to rule.countOf(hasTestTag(PLAY_GLYPH_TAG))

    @Test
    fun `the locate button dissolves from its following look to its detached look`() {
        setLocate()

        rule.commit { flag = !flag }
        val midDissolve = locateLooks()
        rule.finishTransitions()

        assertEquals(listOf(1 to 1, 0 to 1), listOf(midDissolve, locateLooks()))
    }

    @Test
    fun `with motion off the locate button switches its look at once`() {
        setLocate(MotionTier.OFF)

        rule.commit { flag = !flag }

        assertEquals(0 to 1, locateLooks())
    }

    @Test
    fun `the transport dissolves from pause to play as playback stops`() {
        setTransport()

        rule.commit { flag = !flag }
        val midDissolve = transportGlyphs()
        rule.finishTransitions()

        assertEquals(listOf(1 to 1, 0 to 1), listOf(midDissolve, transportGlyphs()))
    }

    @Test
    fun `with motion off the transport switches its glyph at once`() {
        setTransport(MotionTier.OFF)

        rule.commit { flag = !flag }

        assertEquals(0 to 1, transportGlyphs())
    }
}
