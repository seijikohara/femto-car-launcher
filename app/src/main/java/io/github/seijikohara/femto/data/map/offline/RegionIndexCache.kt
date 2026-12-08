package io.github.seijikohara.femto.data.map.offline

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

private const val INDEX_ETAG_SUFFIX = ".etag"

/**
 * The cached region index, revalidated against the host with its ETag; the cached copy stands in when the host
 * does not answer. It shares no file and no state with the saved regions, so it keeps its own lock.
 */
internal class RegionIndexCache(
    private val feed: RegionFeed,
    private val indexCache: File,
    private val sizes: suspend () -> Map<String, Long>,
    private val ioDispatcher: CoroutineDispatcher,
) {
    // The transport writes the index through one temporary file beside it, so two fetches must not overlap.
    private val indexLock = Mutex()

    private val indexEtagFile = indexCache.resolveSibling(indexCache.name + INDEX_ETAG_SUFFIX)

    /**
     * Fetch the region index, revalidated against the cached copy; null when neither yields a catalogue.
     *
     * While another call holds the lock for a fetch, the cached copy answers at once: that fetch holds the lock across
     * its network read, which a stalled connection keeps for the client's whole read timeout. The fetch replaces the
     * cached file by a rename, so a read beside it sees the old copy or the new one, never a mix. Without a cached copy
     * that parses, the call waits for the lock and fetches as before.
     */
    suspend fun catalogOrNull(): RegionCatalog? =
        if (indexLock.tryLock()) {
            try {
                fetchedCatalogOrNull()
            } finally {
                indexLock.unlock()
            }
        } else {
            withContext(ioDispatcher) { cachedCatalogOrNull(sizes()) } ?: indexLock.withLock { fetchedCatalogOrNull() }
        }

    private suspend fun fetchedCatalogOrNull(): RegionCatalog? {
        // Without the cached file a 304 would leave nothing to read, so its ETag goes only with it.
        val etag = withContext(ioDispatcher) { indexEtagFile.takeIf { indexCache.isFile }?.textOrNull() }
        val result = feed.index(indexCache, etag)
        return withContext(ioDispatcher) {
            if (result is IndexResult.Fresh) storeIndexEtag(result.etag)
            // A cached file that does not parse must be fetched whole next time, not revalidated into another 304.
            cachedCatalogOrNull(sizes()).also { if (it == null) indexEtagFile.delete() }
        }
    }

    // An ETag that cannot be stored must not stay behind beside a newer body.
    private fun storeIndexEtag(etag: String?) {
        if (etag == null || runCatching { indexEtagFile.writeText(etag) }.isFailure) indexEtagFile.delete()
    }

    private fun cachedCatalogOrNull(sizes: Map<String, Long>): RegionCatalog? =
        try {
            indexCache.inputStream().buffered().use { regionCatalogOrNull(it, sizes) }
        } catch (_: IOException) {
            null
        }
}

private fun File.textOrNull(): String? = runCatching { readText() }.getOrNull()?.takeIf { it.isNotEmpty() }
