package io.github.seijikohara.femto.ui.home.components

import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.test.assertEquals

/**
 * Decision table for [playbackFraction], the share of the track the progress
 * line and the seek bar fill: the plain ratio inside the track, clamped at
 * both ends, and an empty line while the duration is unknown.
 */
@RunWith(Parameterized::class)
internal class PlaybackFractionTest(
    private val positionMs: Long,
    private val durationMs: Long,
    private val expected: Float,
) {
    @Test
    fun `maps the position to the filled share of the track`() {
        assertEquals(expected, playbackFraction(positionMs = positionMs, durationMs = durationMs))
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "position={0} duration={1} -> {2}")
        fun cases(): List<Array<Any>> =
            listOf(
                // The mid case.
                arrayOf(30_000L, 120_000L, 0.25f),
                // Zero duration: nothing to fill.
                arrayOf(5_000L, 0L, 0f),
                // An unknown duration, reported as a negative value.
                arrayOf(5_000L, -1L, 0f),
                // A position past the end fills the line, no further.
                arrayOf(150_000L, 120_000L, 1f),
                // A negative position leaves the line empty.
                arrayOf(-2_000L, 120_000L, 0f),
            )
    }
}
