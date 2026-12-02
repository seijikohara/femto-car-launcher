package io.github.seijikohara.femto.data.routing

import io.github.seijikohara.femto.data.common.download.RemoteFile
import kotlinx.serialization.Serializable

/** What the store knows about one tile beside its data file. */
@Serializable
internal data class RoutingTileRecord(
    /** The installed file as the server described it; null when the server has no file for the tile (open sea). */
    val file: RemoteFile?,
    /** When the server last answered for the tile. */
    val checkedAtEpochMs: Long,
)

internal data class InstalledRoutingTile(
    val name: String,
    val sizeBytes: Long,
    /** The Last-Modified of the installed file, when the server sent one. */
    val dataDateEpochMs: Long?,
    val checkedAtEpochMs: Long?,
)

internal enum class TileFetchResult {
    INSTALLED,

    /** The server has no file for the tile: no road crosses it, and a route does without it. */
    NO_DATA,

    /** No answer, or one that ended early; a part is kept for a resume. */
    NETWORK_FAILED,

    /**
     * The rest of the tile would not leave the free space the system keeps. A part of the file announced first stays
     * for a resume; a part of a larger file the server sent instead is gone.
     */
    NO_SPACE,

    /** A file could not be written, and what the download wrote is gone: a disk that filled up must not stay full. */
    STORAGE_FAILED,
}

internal enum class TileRefreshResult {
    NOT_INSTALLED,

    /** Checked within the last [ROUTING_TILE_CHECK_INTERVAL_MS]; nothing was asked. */
    NOT_DUE,

    /** The server still has the installed file, or has none any more and the installed one stays. */
    UNCHANGED,
    UPDATED,
    NETWORK_FAILED,

    /** The newer file would not leave the free space the system keeps; the installed tile stays. */
    NO_SPACE,
    STORAGE_FAILED,
}

/** What a [RoutingTileStore.check] of an installed tile found; it downloads nothing. */
internal sealed interface TileCheckResult {
    data object NotInstalled : TileCheckResult

    /** Checked within the last [ROUTING_TILE_CHECK_INTERVAL_MS]; nothing was asked. */
    data object NotDue : TileCheckResult

    /** The server still has the installed file, or has none any more and the installed one stays; the check counts. */
    data object Unchanged : TileCheckResult

    /** The server has another file of [sizeBytes]; the check does not count, so a [RoutingTileStore.refresh] fetches it. */
    data class Changed(
        val sizeBytes: Long,
    ) : TileCheckResult

    /** No answer; the check does not count, and the installed tile stays. */
    data object Unavailable : TileCheckResult
}
