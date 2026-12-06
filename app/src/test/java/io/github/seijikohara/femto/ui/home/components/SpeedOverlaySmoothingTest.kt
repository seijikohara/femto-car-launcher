package io.github.seijikohara.femto.ui.home.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class SpeedOverlaySmoothingTest {
    @Test
    fun `null previous seeds the estimate with the sample`() {
        assertEquals(12.5f, speedSmoothingStep(previous = null, sampleMs = 12.5f, dtMillis = 250L), 0f)
    }

    @Test
    fun `a stationary sample snaps the estimate straight to zero`() {
        // Below the moving floor the dial must read 0 immediately — no decay tail.
        assertEquals(0f, speedSmoothingStep(previous = 11f, sampleMs = 0.2f, dtMillis = 250L), 0f)
    }

    @Test
    fun `a stationary first sample also reads zero`() {
        assertEquals(0f, speedSmoothingStep(previous = null, sampleMs = 0.1f, dtMillis = 0L), 0f)
    }

    @Test
    fun `a larger dt steps further toward the sample`() {
        val slow = speedSmoothingStep(previous = 0f, sampleMs = 30f, dtMillis = 100L)
        val fast = speedSmoothingStep(previous = 0f, sampleMs = 30f, dtMillis = 1_000L)
        assertTrue("longer elapsed time must respond more: slow=$slow fast=$fast", fast > slow)
    }

    @Test
    fun `zero dt holds the previous estimate`() {
        assertEquals(20f, speedSmoothingStep(previous = 20f, sampleMs = 30f, dtMillis = 0L), 1e-4f)
    }

    @Test
    fun `a backwards dt holds the previous estimate instead of diverging`() {
        // A replayed cached fix carries a boot-clock timestamp behind the
        // basis. The exponential gain is only in (0, 1] for a forward clock;
        // unguarded, a negative dt turns it into a large negative multiplier
        // and the estimate diverges by eight orders of magnitude (issue #351:
        // "spikes to an insane number ... then it retracks the normal speed").
        assertEquals(20f, speedSmoothingStep(previous = 20f, sampleMs = 22f, dtMillis = -6_500L), 0f)
    }

    @Test
    fun `a backwards dt never manufactures a non-finite estimate`() {
        // exp() of a large positive exponent overflows to Infinity, and
        // Infinity * 0 is NaN — which Float.roundToInt() throws on rather than
        // saturating, crashing the composition that renders the hero numeral.
        val estimate = speedSmoothingStep(previous = 20f, sampleMs = 20f, dtMillis = -60_000L)
        assertTrue("estimate $estimate must stay finite", estimate.isFinite())
    }

    @Test
    fun `settles near a steady sample within one second of accumulated time`() {
        // 4 fixes x 250 ms = 1 s ≈ 3 time constants: ≥ 90% of the step covered.
        val settled =
            (1..4).fold(0f) { estimate, _ ->
                speedSmoothingStep(previous = estimate, sampleMs = 30f, dtMillis = 250L)
            }
        assertTrue("estimate $settled should be within 10% of 30 after ~3 tau", settled > 27f)
    }

    @Test
    fun `settle time is cadence independent`() {
        // The same 1 s of real time smooths equally whether it arrives as
        // four 250 ms fixes or one 1000 ms fix (within fp tolerance).
        val chunked =
            (1..4).fold(0f) { estimate, _ ->
                speedSmoothingStep(previous = estimate, sampleMs = 30f, dtMillis = 250L)
            }
        val single = speedSmoothingStep(previous = 0f, sampleMs = 30f, dtMillis = 1_000L)
        assertEquals(single, chunked, 0.01f)
    }

    // Replay [fixes] (each a fix's elapsedRealtimeNanos, or null for no fix, and its speed) through one holder, and
    // return each displayed estimate to four decimals.
    private fun replay(vararg fixes: Pair<Long?, Float>): List<String?> =
        SpeedSmoothState().let { smoother ->
            fixes.map { (nanos, sampleMs) -> smoother.advance(nanos, sampleMs)?.let { "%.4f".format(Locale.ROOT, it) } }
        }

    @Test
    fun `a replayed older fix is skipped and the next fix counts from the newest basis`() {
        // 350 ms is one time constant, so each such step closes 1 - 1/e of the gap to the sample. The 1.1 s fix is
        // replayed from behind the 1.35 s basis, and the repeated 1.7 s fix has a zero dt: both hold the estimate. Had
        // the replay re-anchored the basis, the 1.7 s fix would count 600 ms and show 19.3375.
        assertEquals(
            listOf("10.0000", "16.3212", "16.3212", "18.6466", "18.6466"),
            replay(
                1_000_000_000L to 10f,
                1_350_000_000L to 20f,
                1_100_000_000L to 30f,
                1_700_000_000L to 20f,
                1_700_000_000L to 30f,
            ),
        )
    }

    @Test
    fun `no fix resets the estimate and the next fix seeds it whatever its timestamp`() {
        // The fix after the reset sits behind the old basis, yet it seeds the estimate with its own speed and becomes
        // the basis: the fix one time constant later closes 1 - 1/e of the gap from 20 to 10.
        assertEquals(
            listOf("10.0000", null, "20.0000", "13.6788"),
            replay(
                1_000_000_000L to 10f,
                null to 25f,
                500_000_000L to 20f,
                850_000_000L to 10f,
            ),
        )
    }
}
