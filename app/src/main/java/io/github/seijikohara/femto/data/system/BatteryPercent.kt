package io.github.seijikohara.femto.data.system

import android.content.Intent
import android.os.BatteryManager

/**
 * Read the charge of an `ACTION_BATTERY_CHANGED` intent as a percent, or null when the intent
 * carries no usable reading (no level, or a scale that is not positive). The dock and the
 * diagnostics report both print this value, so the two never disagree on a scale other than 100.
 */
internal fun Intent.batteryPercentOrNull(): Int? {
    val level = getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    // Null when the reading is unavailable; clamp the valid value here
    // so this SSOT is the only place the 0..100 range is enforced.
    return if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else null
}
