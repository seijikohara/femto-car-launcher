package io.github.seijikohara.femto.data.map.offline

import io.github.seijikohara.femto.testfixtures.FakeRegionFeed
import io.github.seijikohara.femto.testfixtures.sampleRegionIndex
import io.github.seijikohara.femto.testfixtures.sampleShortbreadSizes
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class RegionIndexCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val feed = FakeRegionFeed()

    // A getter: the rule creates its folder only once each test starts.
    private val indexCache: File get() = File(folder.root, "cache/offline_map/index-v1.json")

    private fun TestScope.cache(): RegionIndexCache =
        RegionIndexCache(feed, indexCache, { sampleShortbreadSizes() }, StandardTestDispatcher(testScheduler))

    @Test
    fun `the catalogue falls back to the cached index when the network fails`() =
        runTest {
            val cache = cache()
            assertNotNull(cache.catalogOrNull())
            feed.indexAvailable = false

            val catalog = assertNotNull(cache.catalogOrNull())

            assertNotNull(catalog.regionOrNull("kanto"))
            assertEquals(2, feed.indexEtags.size)
        }

    @Test
    fun `the catalogue is unavailable without a cache and without a network`() =
        runTest {
            feed.indexAvailable = false

            assertNull(cache().catalogOrNull())
        }

    @Test
    fun `the cached index is revalidated with its etag only while the file exists`() =
        runTest {
            val cache = cache()
            cache.catalogOrNull()
            cache.catalogOrNull()
            indexCache.delete()

            assertNotNull(cache.catalogOrNull())
            assertEquals(listOf(null, FakeRegionFeed.INDEX_ETAG, null), feed.indexEtags)
        }

    @Test
    fun `an index without an etag drops the one stored before`() =
        runTest {
            val cache = cache()
            cache.catalogOrNull()
            feed.indexEtag = null
            cache.catalogOrNull()

            cache.catalogOrNull()

            assertEquals(listOf(null, FakeRegionFeed.INDEX_ETAG, null), feed.indexEtags)
        }

    @Test
    fun `a cached index that does not parse is fetched again without its etag`() =
        runTest {
            feed.indexBody = "not an index".toByteArray()
            val cache = cache()
            assertNull(cache.catalogOrNull())
            feed.indexBody = sampleRegionIndex()

            assertNotNull(cache.catalogOrNull())
            assertEquals(listOf<String?>(null, null), feed.indexEtags)
        }
}
