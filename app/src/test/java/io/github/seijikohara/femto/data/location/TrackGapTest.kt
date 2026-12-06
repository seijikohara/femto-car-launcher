package io.github.seijikohara.femto.data.location

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackGapTest {
    // The window is 60 s (MAX_GAP_SECONDS); a gap of exactly the window still joins the track.
    @Test
    fun `stamps exactly the gap window apart are not a gap`() {
        assertFalse(isTrackGap(previousTimeMs = 1_000L, timeMs = 61_000L))
    }

    @Test
    fun `stamps one millisecond past the gap window are a gap`() {
        assertTrue(isTrackGap(previousTimeMs = 1_000L, timeMs = 61_001L))
    }
}
