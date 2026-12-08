package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.location.TripSummaryRow

/** One trip's summary row as the track log reports it, for the trip flyover's tests. */
internal fun fakeTripSummary(
    tripId: Long,
    pointCount: Int,
    startMs: Long = 0L,
): TripSummaryRow =
    TripSummaryRow(
        tripId = tripId,
        startMs = startMs,
        endMs = startMs + pointCount * 1_000L,
        pointCount = pointCount,
        minLat = 35.0,
        maxLat = 36.0,
        minLon = 139.0,
        maxLon = 140.0,
        minAltitude = 20.0,
        maxAltitude = 60.0,
    )
