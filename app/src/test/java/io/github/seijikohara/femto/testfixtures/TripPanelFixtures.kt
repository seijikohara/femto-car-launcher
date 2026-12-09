package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.location.TrackPointEntity
import io.github.seijikohara.femto.ui.home.components.TripGeometry
import io.github.seijikohara.femto.ui.home.components.TripListItem
import io.github.seijikohara.femto.ui.home.components.TripScenePalette
import io.github.seijikohara.femto.ui.home.components.TripSelection
import io.github.seijikohara.femto.ui.home.components.TripVizUiState
import io.github.seijikohara.femto.ui.home.components.TripWireframe
import kotlin.math.sin

/**
 * A climbing S-curve of 60 points: the speed sweeps its range, the track weaves east and west as it heads north, and the
 * altitude rises 2.5 m a point from 20 m to 167.5 m. It exercises the speed gradient, the elevation curtain and the grid
 * in one deterministic trip, for the trip panel's and the flyover's tests. The time only places the points; it does not
 * change the picture.
 */
internal fun climbingSCurveTrip(
    tripId: Long = 0L,
    startMs: Long = 0L,
    stepMs: Long = 1_000L,
): List<TrackPointEntity> =
    (0 until 60).map { i ->
        fakeTrackPoint(
            tripId = tripId,
            timeMs = startMs + i * stepMs,
            latitude = 35.6580 + i * 0.0004,
            longitude = 139.7016 + 0.0008 * sin(i * 0.25),
            speedMps = 6f + 10f * (0.5f + 0.5f * sin(i * 0.4f)),
            altitudeM = 20.0 + i * 2.5,
        )
    }

/** The trip panel's state with [trip] selected, loaded and drawn in [palette]; [trips] fills its trip selector. */
internal fun selectedTripUiState(
    trip: List<TrackPointEntity>,
    palette: TripScenePalette,
    tripId: Long,
    trips: List<TripListItem> = emptyList(),
): TripVizUiState {
    val geometry = requireNotNull(TripGeometry.from(trip))
    return TripVizUiState(
        loading = false,
        trips = trips,
        selectedTripId = tripId,
        selection =
            TripSelection(
                tripId = tripId,
                wireframe = TripWireframe.build(geometry, palette),
                stats = geometry.stats,
                geometry = geometry,
            ),
    )
}
