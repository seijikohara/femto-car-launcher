package io.github.seijikohara.femto.data.map.offline

import io.github.seijikohara.femto.data.common.HttpClients
import io.github.seijikohara.femto.data.common.atomicTempSibling
import io.github.seijikohara.femto.testfixtures.CANCEL_WAIT_MS
import io.github.seijikohara.femto.testfixtures.FakeRegionFeed
import io.github.seijikohara.femto.testfixtures.STALLED_BODY_LENGTH
import io.github.seijikohara.femto.testfixtures.STALLED_SENT_BYTES
import io.github.seijikohara.femto.testfixtures.StalledBodyServer
import io.github.seijikohara.femto.testfixtures.TEST_USER_AGENT
import io.github.seijikohara.femto.testfixtures.digitBytes
import io.github.seijikohara.femto.testfixtures.regionIndexCache
import io.github.seijikohara.femto.testfixtures.sampleRegionIndex
import io.github.seijikohara.femto.testfixtures.sampleShortbreadSizes
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RegionIndexCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val feed = FakeRegionFeed()

    private fun TestScope.cache(): RegionIndexCache =
        RegionIndexCache(
            feed,
            regionIndexCache(folder),
            { sampleShortbreadSizes() },
            StandardTestDispatcher(testScheduler),
        )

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
            regionIndexCache(folder).delete()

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

    // Real threads and real time: the fetch holds the lock while it waits on a stalled body, which lasts the client's
    // whole read timeout, and a reader asks meanwhile.
    @Test
    fun `a reader gets the cached index at once while a fetch waits on a stalled body`() {
        val sent = digitBytes(STALLED_SENT_BYTES)
        StalledBodyServer(bodyLength = STALLED_BODY_LENGTH.toLong(), sentBytes = sent).use { stalled ->
            val indexFile =
                regionIndexCache(folder).apply {
                    parentFile?.mkdirs()
                    writeBytes(sampleRegionIndex())
                }
            val api =
                RegionFeedApi(
                    client = HttpClients.download,
                    userAgent = TEST_USER_AGENT,
                    hostPrefix = stalled.url("/"),
                    indexUrl = stalled.url("/index-v1.json"),
                )
            val cache = RegionIndexCache(api, indexFile, { sampleShortbreadSizes() }, Dispatchers.IO)
            val staging = indexFile.atomicTempSibling()

            runBlocking {
                val fetch = launch(Dispatchers.IO) { cache.catalogOrNull() }
                withTimeout(CANCEL_WAIT_MS) { while (staging.length() < sent.size) delay(POLL_MS) }

                val catalog = withTimeout(QUICK_ANSWER_MS) { cache.catalogOrNull() }

                assertNotNull(catalog?.regionOrNull("kanto"))
                // Ends the stalled read, so the fetch falls back to the cached copy and returns.
                stalled.close()
                fetch.join()
            }
        }
    }

    // Without a cached copy nothing can answer at once, so the reader waits for the fetch under way, as before. Each
    // call runs undispatched to its first wait, on an unconfined file dispatcher: the fetch to the gate, the reader to
    // the lock.
    @Test
    fun `a reader without a cached index waits for the fetch under way`() =
        runTest {
            val cache =
                RegionIndexCache(feed, regionIndexCache(folder), { sampleShortbreadSizes() }, Dispatchers.Unconfined)
            val gate = feed.gateIndex()
            val fetch = async(start = CoroutineStart.UNDISPATCHED) { cache.catalogOrNull() }
            val reader = async(start = CoroutineStart.UNDISPATCHED) { cache.catalogOrNull() }
            val waitedForTheFetch = !reader.isCompleted

            gate.complete(Unit)

            assertNotNull(fetch.await())
            assertNotNull(reader.await())
            assertTrue(waitedForTheFetch)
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

// Far below the client's 10 s read timeout, which a reader held behind the stalled fetch would wait out.
private const val QUICK_ANSWER_MS = 2_000L

private const val POLL_MS = 10L
