package io.github.seijikohara.femto.ui.home.components

import android.location.Location
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CarriedBearingTest {
    private fun fix(
        bearing: Float?,
        speed: Float?,
    ) = Location("test").apply {
        bearing?.let { this.bearing = it }
        speed?.let { this.speed = it }
    }

    @Test
    fun `a moving fix's bearing is pushed and remembered`() {
        val holder = floatArrayOf(10f)
        assertEquals(90f, fix(bearing = 90f, speed = 5f).carriedBearing(holder), 0f)
        assertEquals(90f, holder[0], 0f)
    }

    @Test
    fun `a fix slower than the hold speed keeps the last moving bearing`() {
        val holder = floatArrayOf(90f)
        assertEquals(90f, fix(bearing = 200f, speed = BEARING_HOLD_SPEED_MS / 2).carriedBearing(holder), 0f)
        assertEquals(90f, holder[0], 0f)
    }

    @Test
    fun `a fix without bearing keeps the last bearing`() {
        val holder = floatArrayOf(45f)
        assertEquals(45f, fix(bearing = null, speed = 10f).carriedBearing(holder), 0f)
    }

    @Test
    fun `a fix without speed still trusts its bearing`() {
        val holder = floatArrayOf(45f)
        assertEquals(120f, fix(bearing = 120f, speed = null).carriedBearing(holder), 0f)
    }
}
