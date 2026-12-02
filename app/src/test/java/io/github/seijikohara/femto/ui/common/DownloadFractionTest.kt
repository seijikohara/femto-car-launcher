package io.github.seijikohara.femto.ui.common

import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.test.assertEquals

/**
 * Decision table for [downloadFraction], the share a download's progress bar fills: empty while the total is
 * unknown, full (no further) for a download that reports more than its total, and a byte of a file larger than an
 * Int can count still a share above zero.
 */
@RunWith(Parameterized::class)
internal class DownloadFractionTest(
    private val receivedBytes: Long,
    private val totalBytes: Long,
    private val expected: Float,
) {
    @Test
    fun `maps the received bytes to the filled share of the bar`() {
        assertEquals(expected, downloadFraction(receivedBytes = receivedBytes, totalBytes = totalBytes))
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "received={0} total={1} -> {2}")
        fun cases(): List<Array<Any>> =
            listOf(
                // No total yet: nothing to fill.
                arrayOf(1_000L, 0L, 0f),
                // More received than announced: the bar is full, no further.
                arrayOf(1_200L, 1_000L, 1f),
                // One byte of 58 GB: 1 / 58e9 survives the Long arithmetic as a share above zero.
                arrayOf(1L, 58_000_000_000L, 1.7241379E-11f),
                // A typical route download part way: 18 MB of 56 MB is 9/28, taken in Double and rounded to Float.
                arrayOf(18_000_000L, 56_000_000L, 0.32142857f),
            )
    }
}
