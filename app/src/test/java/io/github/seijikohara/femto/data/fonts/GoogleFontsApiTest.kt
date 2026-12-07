package io.github.seijikohara.femto.data.fonts

import io.github.seijikohara.femto.data.common.DirectorySync
import io.github.seijikohara.femto.data.common.PlatformDirectorySync
import io.github.seijikohara.femto.data.common.syncToDiskCatching
import io.github.seijikohara.femto.testfixtures.CallRecorder
import io.github.seijikohara.femto.testfixtures.STALLED_BODY_LENGTH
import io.github.seijikohara.femto.testfixtures.STALLED_SENT_BYTES
import io.github.seijikohara.femto.testfixtures.StalledBodyServer
import io.github.seijikohara.femto.testfixtures.cancelOnceReady
import io.github.seijikohara.femto.testfixtures.digitBytes
import io.github.seijikohara.femto.testfixtures.loopbackUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GoogleFontsApiTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val server = MockWebServer()

    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        client = OkHttpClient()
    }

    @Test
    fun `parses the catalog sorted by popularity`() =
        runTest {
            server.enqueue(MockResponse().setBody(CATALOG_BODY))

            val catalog = newApi().catalog()

            assertEquals(listOf("Roboto", "Lobster"), catalog?.map { it.family })
        }

    @Test
    fun `strips the xssi prefix from a guarded response`() =
        runTest {
            server.enqueue(MockResponse().setBody(")]}'\n$CATALOG_BODY"))

            val catalog = newApi().catalog()

            assertEquals(2, catalog?.size)
        }

    @Test
    fun `returns null on a malformed catalog body`() =
        runTest {
            server.enqueue(MockResponse().setBody("{ not json"))

            assertNull(newApi().catalog())
        }

    @Test
    fun `returns null on a catalog http error`() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(500))

            assertNull(newApi().catalog())
        }

    @Test
    fun `plan prefers the upright variable font over static weights`() =
        runTest {
            server.enqueue(MockResponse().setBody(MANIFEST_BODY))

            val plan = newApi().plan("Roboto")

            assertTrue(plan is FontDownloadPlan.Variable)
            assertEquals("https://fonts.example/vf.ttf", plan.url)
        }

    @Test
    fun `plan falls back to static weights without a variable font`() =
        runTest {
            server.enqueue(MockResponse().setBody(STATIC_MANIFEST_BODY))

            val plan = newApi().plan("Roboto")

            assertTrue(plan is FontDownloadPlan.Static)
            assertEquals(setOf(400, 700), plan.urlByWeight.keys)
        }

    @Test
    fun `plan returns null on a malformed manifest body`() =
        runTest {
            server.enqueue(MockResponse().setBody("<html>not json</html>"))

            assertNull(newApi().plan("Roboto"))
        }

    @Test
    fun `downloadTo writes the target and leaves no part file`() =
        runTest {
            server.enqueue(MockResponse().setBody(FONT_BYTES))
            val target = File(tempFolder.root, "roboto/variable.ttf")

            assertTrue(newApi().downloadTo(server.loopbackUrl("/vf.ttf"), target))

            assertEquals(FONT_BYTES, target.readText())
            assertFalse(File(target.parentFile, "variable.ttf.part").exists())
        }

    // The part must still stand under its own name when it is flushed, or the rename could reach the disk first.
    @Test
    fun `downloadTo flushes the part before renaming it into place`() =
        runTest {
            server.enqueue(MockResponse().setBody(FONT_BYTES))
            val target = File(tempFolder.root, "roboto/variable.ttf")
            val part = File(target.parentFile, "variable.ttf.part")
            val flushed = mutableListOf<Triple<File, String, Boolean>>()
            val recordFlush: (File) -> Result<Unit> = { file ->
                flushed += Triple(file, file.readText(), target.exists())
                Result.success(Unit)
            }

            newApi(syncFile = recordFlush).downloadTo(server.loopbackUrl("/vf.ttf"), target)

            assertEquals(listOf(Triple(part, FONT_BYTES, false)), flushed)
        }

    // A variable font writes no completeness marker, so this flush alone carries its rename.
    @Test
    fun `downloadTo flushes the family directory after the rename`() =
        runTest {
            server.enqueue(MockResponse().setBody(FONT_BYTES))
            val target = File(tempFolder.root, "roboto/variable.ttf")
            val flushed = mutableListOf<Pair<File, Boolean>>()

            newApi(directorySync = { flushed += it to target.isFile }).downloadTo(server.loopbackUrl("/vf.ttf"), target)

            assertEquals(listOf(target.parentFile to true), flushed)
        }

    @Test
    fun `downloadTo keeps a part it could not flush out of place`() =
        runTest {
            server.enqueue(MockResponse().setBody(FONT_BYTES))
            val target = File(tempFolder.root, "roboto/variable.ttf")

            val downloaded =
                newApi(
                    syncFile = { Result.failure(IOException("EIO")) },
                ).downloadTo(server.loopbackUrl("/vf.ttf"), target)

            assertFalse(downloaded)
            assertFalse(target.exists())
            assertFalse(File(target.parentFile, "variable.ttf.part").exists())
        }

    @Test
    fun `downloadTo returns false and writes nothing on an http error`() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(500))
            val target = File(tempFolder.root, "roboto/variable.ttf")

            assertFalse(newApi().downloadTo(server.loopbackUrl("/vf.ttf"), target))

            assertEquals(
                emptyList(),
                tempFolder.root
                    .listFiles()
                    .orEmpty()
                    .toList(),
            )
        }

    // Real threads: the read blocks on a stalled body while the cancel arrives from another thread.
    @Test
    fun `a cancel during a stalled body cancels the call and leaves neither the target nor a part file`() {
        val sent = digitBytes(STALLED_SENT_BYTES)
        StalledBodyServer(bodyLength = STALLED_BODY_LENGTH.toLong(), sentBytes = sent).use { stalled ->
            val recorder = CallRecorder()
            val api = GoogleFontsApi(recorder.client, metadataBaseUrl = stalled.url("/"), ioDispatcher = Dispatchers.IO)
            val target = File(tempFolder.root, "roboto/variable.ttf")
            val part = File(target.parentFile, "variable.ttf.part")

            val outcome =
                cancelOnceReady(ready = { part.length() == sent.size.toLong() }) {
                    api.downloadTo(stalled.url("/vf.ttf"), target)
                }

            assertIs<CancellationException>(outcome.exceptionOrNull())
            assertTrue(recorder.calls.single().isCanceled())
            assertFalse(target.exists())
            assertFalse(part.exists())
        }
    }

    private fun TestScope.newApi(
        syncFile: (File) -> Result<Unit> = File::syncToDiskCatching,
        directorySync: DirectorySync = PlatformDirectorySync,
    ): GoogleFontsApi =
        GoogleFontsApi(
            client,
            metadataBaseUrl = server.loopbackUrl("/"),
            ioDispatcher = StandardTestDispatcher(testScheduler),
            syncFile = syncFile,
            directorySync = directorySync,
        )

    private companion object {
        const val FONT_BYTES = "not really a ttf"

        const val CATALOG_BODY = """
            {
              "familyMetadataList": [
                {"family": "Lobster", "category": "Display", "subsets": ["latin"], "popularity": 42},
                {"family": "Roboto", "category": "Sans Serif", "subsets": ["latin"], "popularity": 1}
              ]
            }
        """

        // The italic variable font precedes the upright one so the plan's
        // italic exclusion is exercised, not just the VariableFont match.
        const val MANIFEST_BODY = """
            {
              "manifest": {
                "fileRefs": [
                  {"filename": "Roboto-Italic-VariableFont_wght.ttf", "url": "https://fonts.example/italic-vf.ttf"},
                  {"filename": "Roboto-VariableFont_wght.ttf", "url": "https://fonts.example/vf.ttf"},
                  {"filename": "Roboto-Regular.ttf", "url": "https://fonts.example/regular.ttf"},
                  {"filename": "Roboto-Bold.ttf", "url": "https://fonts.example/bold.ttf"}
                ]
              }
            }
        """

        const val STATIC_MANIFEST_BODY = """
            {
              "manifest": {
                "fileRefs": [
                  {"filename": "Roboto-Regular.ttf", "url": "https://fonts.example/regular.ttf"},
                  {"filename": "Roboto-Bold.ttf", "url": "https://fonts.example/bold.ttf"},
                  {"filename": "Roboto-BoldItalic.ttf", "url": "https://fonts.example/bold-italic.ttf"}
                ]
              }
            }
        """
    }
}
