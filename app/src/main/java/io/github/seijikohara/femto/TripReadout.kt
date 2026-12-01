package io.github.seijikohara.femto

import io.github.seijikohara.femto.data.location.TripState
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.distanceLabel
import io.github.seijikohara.femto.ui.locale.label
import io.github.seijikohara.femto.ui.locale.odometerText
import io.github.seijikohara.femto.ui.locale.speedValue

/**
 * Display-ready trip strings for the background-ranging notification. The numbers
 * come from [speedValue] and [odometerText], the formatters the on-screen speed
 * readout and the trip panel also call, so the notification and the dashboard
 * never disagree on units or rounding. This bridge type lives at the app root
 * (not under `data/`) because it composes the `ui/locale` formatting SSOT, which
 * `data/` may not import.
 */
internal data class TripReadout(
    val speed: String,
    val distance: String,
    val averageSpeed: String,
)

/** Format the running trip metrics for [speedUnit] (km/h + km, or mph + mi). */
internal fun TripState.tripReadout(speedUnit: SpeedUnit): TripReadout =
    TripReadout(
        speed = formatSpeed(currentSpeedMs, speedUnit),
        distance = formatDistance(distanceMeters, speedUnit),
        averageSpeed = formatSpeed(avgSpeedMs, speedUnit),
    )

private fun formatSpeed(
    metersPerSecond: Double,
    speedUnit: SpeedUnit,
): String = "${speedUnit.speedValue(metersPerSecond.toFloat())} ${speedUnit.label()}"

private fun formatDistance(
    meters: Double,
    speedUnit: SpeedUnit,
): String = "${speedUnit.odometerText(meters)} ${speedUnit.distanceLabel()}"
