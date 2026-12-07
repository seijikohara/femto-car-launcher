package io.github.seijikohara.femto.data.fonts

import io.github.seijikohara.femto.testfixtures.STALLED_BODY_LENGTH
import io.github.seijikohara.femto.testfixtures.STALLED_SENT_BYTES
import io.github.seijikohara.femto.testfixtures.StalledBodyServer
import io.github.seijikohara.femto.testfixtures.cancelOnceReady
import io.github.seijikohara.femto.testfixtures.loopbackUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

// cachedFontOrNull() and evictExcept() are pure filesystem operations that never reach the
// server, so their API's dispatcher is never used; the ensure() cases drive the real download
// path against the server on the test scheduler.
class FontCacheTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer

    private val root: File get() = tempFolder.root
    private val cache: FontCache get() = cacheOn(StandardTestDispatcher())

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `cached returns null for an absent family`() {
        assertNull(cache.cachedFontOrNull("Roboto"))
    }

    @Test
    fun `cached reads a variable font directory`() {
        File(root, "roboto").mkdirs()
        File(root, "roboto/variable.ttf").writeText("ttf")
        assertTrue(cache.cachedFontOrNull("Roboto") is CachedFont.Variable)
    }

    @Test
    fun `cached reads a complete static family keyed by weight`() {
        File(root, "roboto").mkdirs()
        File(root, "roboto/w400.ttf").writeText("ttf")
        File(root, "roboto/w700.ttf").writeText("ttf")
        File(root, "roboto/complete").writeText("400\n700")
        val cached = cache.cachedFontOrNull("Roboto")
        assertTrue(cached is CachedFont.Static)
        assertEquals(setOf(400, 700), cached.fileByWeight.keys)
    }

    // The marker outlives a weight file the system or the user removed; the family is incomplete again.
    @Test
    fun `cached returns null for a marked static family that lost a weight`() {
        File(root, "roboto").mkdirs()
        File(root, "roboto/w400.ttf").writeText("ttf")
        File(root, "roboto/complete").writeText("400\n700")

        assertNull(cache.cachedFontOrNull("Roboto"))
    }

    // Real threads: the bold file stalls mid-body until the pass downloading it is cancelled, as a
    // superseding resolve pass cancels it.
    @Test
    fun `a static family whose download was cut short is not served as complete`() {
        val sent = ByteArray(STALLED_SENT_BYTES)
        StalledBodyServer(bodyLength = STALLED_BODY_LENGTH.toLong(), sentBytes = sent).use { stalled ->
            val regular = "Roboto-Regular.ttf" to server.loopbackUrl("/regular.ttf")
            val bold = "Roboto-Bold.ttf" to stalled.url("/bold.ttf")
            server.dispatcher =
                routes(
                    MANIFEST_PATH to MockResponse().setBody(manifestOfUrls(regular, bold)),
                    "/regular.ttf" to MockResponse().setBody(FONT_BYTES),
                )
            val cache = cacheOn(Dispatchers.IO)

            val boldPart = File(root, "roboto/w700.ttf.part")

            val outcome =
                cancelOnceReady(ready = { boldPart.length() == sent.size.toLong() }) { cache.ensure("Roboto") }

            assertIs<CancellationException>(outcome.exceptionOrNull())
            assertTrue(File(root, "roboto/w400.ttf").isFile)
            assertNull(cache.cachedFontOrNull("Roboto"))
        }
    }

    @Test
    fun `ensure completes a cut-short static family by downloading only the missing weights`() =
        runTest {
            File(root, "roboto").mkdirs()
            File(root, "roboto/w400.ttf").writeText(FONT_BYTES)
            server.dispatcher = staticRoutes()
            val cache = cacheOn(StandardTestDispatcher(testScheduler))

            val font = cache.ensure("Roboto")

            assertEquals(listOf(MANIFEST_PATH, "/bold.ttf"), server.requestPaths())
            assertEquals(staticRoboto(400, 700), font)
            assertEquals(font, cache.cachedFontOrNull("Roboto"))
        }

    @Test
    fun `a static family downloaded whole is served from the cache`() =
        runTest {
            server.dispatcher = staticRoutes()
            val cache = cacheOn(StandardTestDispatcher(testScheduler))

            cache.ensure("Roboto")

            assertEquals(staticRoboto(400, 700), cache.cachedFontOrNull("Roboto"))
        }

    // A cache from a release that wrote no marker downloads once more: one manifest request, which
    // finds every weight present, marks the family, and fetches no file.
    @Test
    fun `an unmarked complete static family is marked by a manifest request without a file download`() =
        runTest {
            File(root, "roboto").mkdirs()
            File(root, "roboto/w400.ttf").writeText(FONT_BYTES)
            File(root, "roboto/w700.ttf").writeText(FONT_BYTES)
            server.dispatcher = staticRoutes()
            val cache = cacheOn(StandardTestDispatcher(testScheduler))

            val font = cache.ensure("Roboto")

            assertEquals(listOf(MANIFEST_PATH), server.requestPaths())
            assertEquals(staticRoboto(400, 700), font)
            assertEquals(font, cache.cachedFontOrNull("Roboto"))
        }

    // Offline, the weights on disk still beat the system font until a pass with a network completes them.
    @Test
    fun `ensure serves the static weights on disk when the plan is unreachable`() =
        runTest {
            File(root, "roboto").mkdirs()
            File(root, "roboto/w400.ttf").writeText(FONT_BYTES)
            server.dispatcher = routes()

            val font = cacheOn(StandardTestDispatcher(testScheduler)).ensure("Roboto")

            assertEquals(staticRoboto(400), font)
        }

    // A plan that has moved to a variable font whose download fails must not drop the static weights an older
    // build left on disk.
    @Test
    fun `ensure serves the static weights on disk when the planned variable download fails`() =
        runTest {
            File(root, "roboto").mkdirs()
            File(root, "roboto/w400.ttf").writeText(FONT_BYTES)
            server.dispatcher =
                routes(
                    MANIFEST_PATH to MockResponse().setBody(manifest("Roboto-VariableFont_wght.ttf" to "/vf.ttf")),
                    "/vf.ttf" to MockResponse().setResponseCode(500),
                )

            val font = cacheOn(StandardTestDispatcher(testScheduler)).ensure("Roboto")

            assertEquals(staticRoboto(400), font)
        }

    @Test
    fun `cached returns null for a marked static family with an empty weight file`() {
        File(root, "roboto").mkdirs()
        File(root, "roboto/w400.ttf").writeText("ttf")
        File(root, "roboto/w700.ttf").writeText("")
        File(root, "roboto/complete").writeText("400\n700")

        assertNull(cache.cachedFontOrNull("Roboto"))
    }

    // An older build could rename a weight into place unsynced, and a power cut then leaves it empty.
    @Test
    fun `ensure downloads again a weight file left empty`() =
        runTest {
            File(root, "roboto").mkdirs()
            File(root, "roboto/w400.ttf").writeText(FONT_BYTES)
            File(root, "roboto/w700.ttf").writeText("")
            server.dispatcher = staticRoutes()
            val cache = cacheOn(StandardTestDispatcher(testScheduler))

            cache.ensure("Roboto")

            assertEquals(listOf(MANIFEST_PATH, "/bold.ttf"), server.requestPaths())
            assertEquals(FONT_BYTES, File(root, "roboto/w700.ttf").readText())
        }

    @Test
    fun `evictExcept keeps the retained family and drops the rest`() {
        File(root, "roboto").mkdirs()
        File(root, "roboto/variable.ttf").writeText("ttf")
        File(root, "lobster").mkdirs()
        File(root, "lobster/variable.ttf").writeText("ttf")

        cache.evictExcept(listOf("Roboto"))

        assertTrue(File(root, "roboto").isDirectory)
        assertFalse(File(root, "lobster").exists())
    }

    @Test
    fun `evictExcept spares a protected family outside the keep set`() {
        File(root, "roboto").mkdirs()
        File(root, "roboto/variable.ttf").writeText("ttf")
        File(root, "lobster").mkdirs()
        File(root, "lobster/variable.ttf").writeText("ttf")

        cache.evictExcept(listOf("Roboto"), alsoProtect = listOf("Lobster"))

        assertTrue(File(root, "lobster").isDirectory)
    }

    @Test
    fun `ensure downloads a variable plan into the family directory`() =
        runTest {
            server.dispatcher =
                routes(
                    MANIFEST_PATH to MockResponse().setBody(manifest("Roboto-VariableFont_wght.ttf" to "/vf.ttf")),
                    "/vf.ttf" to MockResponse().setBody(FONT_BYTES),
                )

            val font = cacheOn(StandardTestDispatcher(testScheduler)).ensure("Roboto")

            assertEquals(CachedFont.Variable(File(root, "roboto/variable.ttf")), font)
            assertEquals(FONT_BYTES, File(root, "roboto/variable.ttf").readText())
        }

    @Test
    fun `ensure keeps the static weights that downloaded and drops the one that failed`() =
        runTest {
            server.dispatcher =
                routes(
                    MANIFEST_PATH to
                        MockResponse().setBody(
                            manifest("Roboto-Regular.ttf" to "/regular.ttf", "Roboto-Bold.ttf" to "/bold.ttf"),
                        ),
                    "/regular.ttf" to MockResponse().setBody(FONT_BYTES),
                    "/bold.ttf" to MockResponse().setResponseCode(500),
                )

            val font = cacheOn(StandardTestDispatcher(testScheduler)).ensure("Roboto")

            assertEquals(CachedFont.Static(mapOf(400 to File(root, "roboto/w400.ttf"))), font)
            assertEquals(listOf("w400.ttf"), File(root, "roboto").list().orEmpty().sorted())
        }

    private fun staticRoutes(): Dispatcher =
        routes(
            MANIFEST_PATH to
                MockResponse().setBody(
                    manifest("Roboto-Regular.ttf" to "/regular.ttf", "Roboto-Bold.ttf" to "/bold.ttf"),
                ),
            "/regular.ttf" to MockResponse().setBody(FONT_BYTES),
            "/bold.ttf" to MockResponse().setBody(FONT_BYTES),
        )

    private fun staticRoboto(vararg weights: Int): CachedFont.Static =
        CachedFont.Static(weights.associateWith { File(root, "roboto/w$it.ttf") })

    private fun MockWebServer.requestPaths(): List<String?> = List(requestCount) { takeRequest().path }

    private fun cacheOn(ioDispatcher: CoroutineDispatcher): FontCache =
        FontCache(
            root,
            GoogleFontsApi(OkHttpClient(), metadataBaseUrl = server.loopbackUrl("/"), ioDispatcher = ioDispatcher),
            ioDispatcher,
        )

    private fun manifest(vararg files: Pair<String, String>): String =
        manifestOfUrls(*files.map { (name, path) -> name to server.loopbackUrl(path) }.toTypedArray())

    private fun manifestOfUrls(vararg files: Pair<String, String>): String =
        files.joinToString(prefix = """{"manifest": {"fileRefs": [""", postfix = "]}}") { (name, url) ->
            """{"filename": "$name", "url": "$url"}"""
        }

    private fun routes(vararg responses: Pair<String, MockResponse>): Dispatcher {
        val byPath = responses.toMap()
        return object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                request.path?.let(byPath::get) ?: MockResponse().setResponseCode(404)
        }
    }

    private companion object {
        const val MANIFEST_PATH = "/download/list?family=Roboto"
        const val FONT_BYTES = "not really a ttf"
    }
}
