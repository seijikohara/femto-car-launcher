package io.github.seijikohara.femto.data.common

import kotlin.math.PI

// The route follower (data/routing) and the trip view (ui/home) both project
// coordinates onto a flat local plane; the scale lives in data/ so both can
// import it: data/ may not import ui/. Each keeps its own longitude unwrap:
// the route follower folds a longitude against a fixed origin into -180..180
// (a difference of exactly +180 becomes -180), the trip view unwraps a track
// step by step and keeps +180, so one helper cannot serve both unchanged.

/** The mean earth radius; a local projection only needs the scale of a metre per degree. */
private const val EARTH_RADIUS_METERS = 6_371_008.8

internal const val METERS_PER_DEGREE = EARTH_RADIUS_METERS * PI / 180.0
