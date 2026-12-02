package io.github.seijikohara.femto.data.system

import android.content.Intent
import android.os.BatteryManager
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class BatteryPercentTest {
    @Test
    fun `a level over a scale of 100 is the percent`() {
        assertEquals(57, batteryIntent(level = 57, scale = 100).batteryPercentOrNull())
    }

    @Test
    fun `a level over another scale is scaled with integer division`() {
        assertEquals(50, batteryIntent(level = 100, scale = 200).batteryPercentOrNull())
        assertEquals(33, batteryIntent(level = 1, scale = 3).batteryPercentOrNull())
    }

    @Test
    fun `the ends of the scale read 0 and 100`() {
        assertEquals(0, batteryIntent(level = 0, scale = 100).batteryPercentOrNull())
        assertEquals(100, batteryIntent(level = 100, scale = 100).batteryPercentOrNull())
    }

    @Test
    fun `a missing level is null`() {
        assertNull(batteryIntent(level = null, scale = 100).batteryPercentOrNull())
    }

    @Test
    fun `a negative level is null`() {
        assertNull(batteryIntent(level = -5, scale = 100).batteryPercentOrNull())
    }

    @Test
    fun `a level above the scale is capped at 100`() {
        assertEquals(100, batteryIntent(level = 120, scale = 100).batteryPercentOrNull())
    }

    @Test
    fun `a scale of zero is null`() {
        assertNull(batteryIntent(level = 50, scale = 0).batteryPercentOrNull())
    }

    @Test
    fun `a negative scale is null`() {
        assertNull(batteryIntent(level = 50, scale = -100).batteryPercentOrNull())
    }

    @Test
    fun `a missing scale is null`() {
        assertNull(batteryIntent(level = 50, scale = null).batteryPercentOrNull())
    }

    private fun batteryIntent(
        level: Int?,
        scale: Int?,
    ): Intent =
        Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            level?.let { putExtra(BatteryManager.EXTRA_LEVEL, it) }
            scale?.let { putExtra(BatteryManager.EXTRA_SCALE, it) }
        }
}
