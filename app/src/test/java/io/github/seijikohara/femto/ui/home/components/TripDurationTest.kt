package io.github.seijikohara.femto.ui.home.components

import org.junit.Assert.assertEquals
import org.junit.Test

class TripDurationTest {
    @Test
    fun `fifty-nine seconds stay in seconds`() {
        assertEquals(TripDuration(hours = 0, minutes = 0, seconds = 59), tripDurationOf(59_000L))
    }

    @Test
    fun `the last millisecond of a second is dropped`() {
        assertEquals(TripDuration(hours = 0, minutes = 0, seconds = 59), tripDurationOf(59_999L))
    }

    @Test
    fun `sixty seconds become one minute`() {
        assertEquals(TripDuration(hours = 0, minutes = 1, seconds = 0), tripDurationOf(60_000L))
    }

    @Test
    fun `one second short of an hour stays in minutes`() {
        assertEquals(TripDuration(hours = 0, minutes = 59, seconds = 59), tripDurationOf(3_599_000L))
    }

    @Test
    fun `thirty-six hundred seconds become one hour`() {
        assertEquals(TripDuration(hours = 1, minutes = 0, seconds = 0), tripDurationOf(3_600_000L))
    }

    @Test
    fun `a negative length reads as zero`() {
        assertEquals(TripDuration(hours = 0, minutes = 0, seconds = 0), tripDurationOf(-5_000L))
    }
}
