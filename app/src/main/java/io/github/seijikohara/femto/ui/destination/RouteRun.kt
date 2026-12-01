package io.github.seijikohara.femto.ui.destination

import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.routing.RouteConditions
import io.github.seijikohara.femto.data.routing.RoutePoint
import io.github.seijikohara.femto.data.routing.TileFetchResult
import io.github.seijikohara.femto.data.routing.TileRefreshResult

internal data class RouteEnds(
    val origin: RoutePoint,
    val destination: RoutePoint,
    val conditions: RouteConditions,
)

// What a confirmed download fetches: missing tiles, and installed tiles the
// server has rebuilt.
internal data class TileDownload(
    val fetch: List<String> = emptyList(),
    val refresh: List<String> = emptyList(),
)

// Why a tile's fetch stops the route, or null when the route goes on: the tile
// is installed, or the server has none for it and the route does without.
internal fun TileFetchResult.failureOrNull(): RouteFailure? =
    when (this) {
        TileFetchResult.INSTALLED, TileFetchResult.NO_DATA -> null
        TileFetchResult.NO_SPACE -> RouteFailure.NO_SPACE
        TileFetchResult.NETWORK_FAILED, TileFetchResult.STORAGE_FAILED -> RouteFailure.DOWNLOAD_FAILED
    }

// Missing data the server sizes at nothing (tiles without data) needs no word,
// so only newer data left means an update the driver may decline.
internal fun downloadKind(
    missingBytes: Long,
    hasNewer: Boolean,
): RouteDownload =
    when {
        !hasNewer -> RouteDownload.MISSING
        missingBytes == 0L -> RouteDownload.NEWER
        else -> RouteDownload.MISSING_AND_NEWER
    }

// Whether a rebuilt tile's replacement failed, leaving the installed tile in
// place: replaced, unchanged, or no longer due or installed is no failure.
internal fun TileRefreshResult.failed(): Boolean =
    when (this) {
        TileRefreshResult.UPDATED,
        TileRefreshResult.UNCHANGED,
        TileRefreshResult.NOT_DUE,
        TileRefreshResult.NOT_INSTALLED,
        -> false

        TileRefreshResult.NETWORK_FAILED, TileRefreshResult.NO_SPACE, TileRefreshResult.STORAGE_FAILED -> true
    }

internal fun PlaceTarget.Point.toRoutePoint(): RoutePoint = RoutePoint(latitude = latitude, longitude = longitude)
