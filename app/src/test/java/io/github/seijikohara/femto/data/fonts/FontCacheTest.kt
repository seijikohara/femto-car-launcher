package io.github.seijikohara.femto.data.fonts

import io.github.seijikohara.femto.testfixtures.loopbackUrl
import kotlinx.coroutines.CoroutineDispatcher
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
    fun `cached reads static weights keyed by weight`() {
        File(root, "roboto").mkdirs()
        File(root, "roboto/w400.ttf").writeText("ttf")
        File(root, "roboto/w700.ttf").writeText("ttf")
        val cached = cache.cachedFontOrNull("Roboto")
        assertTrue(cached is CachedFont.Static)
        assertEquals(setOf(400, 700), cached.fileByWeight.keys)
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

    private fun cacheOn(ioDispatcher: CoroutineDispatcher): FontCache =
        FontCache(
            root,
            GoogleFontsApi(OkHttpClient(), metadataBaseUrl = server.loopbackUrl("/"), ioDispatcher = ioDispatcher),
            ioDispatcher,
        )

    private fun manifest(vararg files: Pair<String, String>): String =
        files.joinToString(prefix = """{"manifest": {"fileRefs": [""", postfix = "]}}") { (name, path) ->
            """{"filename": "$name", "url": "${server.loopbackUrl(path)}"}"""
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
