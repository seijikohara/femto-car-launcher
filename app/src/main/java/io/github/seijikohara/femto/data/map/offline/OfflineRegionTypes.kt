package io.github.seijikohara.femto.data.map.offline

import io.github.seijikohara.femto.data.common.download.RemoteFile

internal data class SavedRegion(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    /** The Last-Modified of the file the region was saved from. */
    val dataDateEpochMs: Long?,
    val savedAtEpochMs: Long,
)

internal enum class RegionDownloadPhase { RUNNING, VERIFYING, PAUSED, FAILED }

internal enum class RegionDownloadFailure { NETWORK, STORAGE, NO_SPACE, OVER_LIMIT, GONE, CORRUPT }

internal data class RegionDownload(
    val regionId: String,
    val name: String,
    val receivedBytes: Long,
    val totalBytes: Long,
    val phase: RegionDownloadPhase,
    /** Why a download is paused or failed; null while it runs, and for one restored after a restart. */
    val failure: RegionDownloadFailure? = null,
)

internal data class OfflineRegionsState(
    val loaded: Boolean = false,
    /** By name, case-insensitive. */
    val saved: List<SavedRegion> = emptyList(),
    val download: RegionDownload? = null,
    val usedBytes: Long = 0,
    val freeBytes: Long = 0,
)

internal sealed interface RegionCatalogResult {
    data class Loaded(
        val catalog: RegionCatalog,
        /** The smallest region with a file around the position, unless it or a region above it is saved. */
        val suggestedId: String?,
    ) : RegionCatalogResult

    data object Unavailable : RegionCatalogResult
}

/** What saving one region would take, judged when it is asked for. */
internal sealed interface RegionOffer {
    data class Ready(
        val region: CatalogRegion,
        val file: RemoteFile,
        val usedAfterBytes: Long,
        val limitBytes: Long?,
        val freeBytes: Long,
        /** The place that answered with [file], which the download fetches from. */
        val fileUrl: String = region.fileUrl,
    ) : RegionOffer

    data class OverLimit(
        val region: CatalogRegion,
        val sizeBytes: Long,
        val overByBytes: Long,
        val limitBytes: Long,
    ) : RegionOffer

    data class NoSpace(
        val region: CatalogRegion,
        val sizeBytes: Long,
        val freeBytes: Long,
    ) : RegionOffer

    data class Unavailable(
        val region: CatalogRegion,
        val reason: Reason,
    ) : RegionOffer {
        enum class Reason { NETWORK, GONE, SIZE_UNKNOWN, BUSY, ALREADY_SAVED }
    }
}
