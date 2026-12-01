package io.github.seijikohara.femto.data.map.offline

import kotlinx.coroutines.flow.StateFlow

/**
 * Narrow port for the saved-regions repository the sheet drives. The factory binds it to
 * [OfflineRegionRepository]; tests substitute an in-memory fake. [start], [resume] and [cancel] return before the
 * state changes: the sheet follows [state], never a value read right after one of them.
 */
internal interface OfflineRegionsPort {
    val state: StateFlow<OfflineRegionsState>

    suspend fun load()

    suspend fun catalog(
        longitude: Double?,
        latitude: Double?,
    ): RegionCatalogResult

    suspend fun offer(region: CatalogRegion): RegionOffer

    fun start(offer: RegionOffer.Ready)

    fun resume()

    fun cancel()

    suspend fun delete(regionId: String)
}
