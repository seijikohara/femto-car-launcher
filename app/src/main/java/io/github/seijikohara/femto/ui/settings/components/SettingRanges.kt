package io.github.seijikohara.femto.ui.settings.components

/**
 * The bounds of the Settings sliders, in the unit each setting stores. One object rather than a constant per section,
 * so SettingRangesDocsTest can hold the website's settings page to the same values the sliders use.
 */
internal object SettingRanges {
    const val MIN_GLASS_BLUR = 0
    const val MAX_GLASS_BLUR = 40
    const val MIN_GLASS_OPACITY = 0
    const val MAX_GLASS_OPACITY = 100
    const val MIN_GLASS_SHADOW_INTENSITY = 0
    const val MAX_GLASS_SHADOW_INTENSITY = 100
    const val MIN_GLASS_SHADOW_SIZE = 0
    const val MAX_GLASS_SHADOW_SIZE = 24

    // Font-adjustment slider bounds. Size in sp; weight as a tier step (each step
    // shifts the three Bold Minimal weight tiers by 100); letter spacing in
    // hundredths of an em (-2 = -0.02em, 10 = 0.10em).
    const val MIN_FONT_SIZE = 14
    const val MAX_FONT_SIZE = 20
    const val MIN_FONT_WEIGHT_STEP = -2
    const val MAX_FONT_WEIGHT_STEP = 2
    const val MIN_FONT_SPACING = -2
    const val MAX_FONT_SPACING = 10

    const val MIN_MAP_TILT = 0
    const val MAX_MAP_TILT = 60
    const val MIN_MAP_MARKER_POS = 0
    const val MAX_MAP_MARKER_POS = 100

    const val LOCATION_INTERVAL_STEP_MS = 250L
    const val MIN_LOCATION_INTERVAL_STEPS = 1
    const val MAX_LOCATION_INTERVAL_STEPS = 8
    const val MIN_LOCATION_MIN_DISTANCE = 0
    const val MAX_LOCATION_MIN_DISTANCE = 25
}
