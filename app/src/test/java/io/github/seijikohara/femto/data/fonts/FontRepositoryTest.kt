package io.github.seijikohara.femto.data.fonts

import io.github.seijikohara.femto.testfixtures.CANCEL_WAIT_MS
import io.github.seijikohara.femto.testfixtures.FakeFontFaceStore
import io.github.seijikohara.femto.testfixtures.FakeFontSelectionStore
import io.github.seijikohara.femto.testfixtures.fontRepository
import io.github.seijikohara.femto.testfixtures.loopbackUrl
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FontRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `choosing a family downloads it and evicts the dropped family`() =
        runTest {
            val cache = FakeFontFaceStore().apply { preload("Old Face") }
            val repository =
                fontRepository(
                    catalogFile(),
                    cache,
                    FakeFontSelectionStore(FontSelection(latin = FontSource.GoogleFonts("Old Face"))),
                )
            runCurrent()

            repository.choose(FontSlot.LATIN, FontSource.GoogleFonts("New Face"))
            runCurrent()

            assertEquals(listOf("New Face"), cache.downloads)
            assertFalse(cache.isCached("Old Face"))
            assertNotNull(repository.resolved.value.latin)
        }

    @Test
    fun `eviction never runs while a download is still in flight`() =
        runTest {
            val cache = FakeFontFaceStore()
            val repository = fontRepository(catalogFile(), cache)
            val gate = cache.gateDownload("Slow Face")
            repository.choose(FontSlot.LATIN, FontSource.GoogleFonts("Slow Face"))
            runCurrent()
            assertEquals(setOf("Slow Face"), repository.downloading.value)

            // A fast re-selection cancels the resolve pass mid-download; the
            // switch pass must not evict until the in-flight write has finished.
            repository.choose(FontSlot.LATIN, FontSource.GoogleFonts("Other Face"))
            runCurrent()
            assertTrue(cache.evictions.none { (keep, _) -> "Other Face" in keep })

            gate.complete(Unit)
            runCurrent()
            assertTrue(cache.evictions.any { (keep, _) -> "Other Face" in keep })
            assertFalse(cache.isCached("Slow Face"))
            assertEquals(emptySet(), repository.downloading.value)
        }

    @Test
    fun `restart loads the catalog from disk when the network is unavailable`() =
        runTest {
            val families = listOf(GoogleFontFamily("Inter", "Sans Serif", listOf("latin"), popularity = 1))
            catalogFile().writeText(Json.encodeToString(ListSerializer(GoogleFontFamily.serializer()), families))
            val repository = fontRepository(catalogFile(), FakeFontFaceStore())

            repository.ensureCatalog()
            val loaded = repository.catalog.first { it is CatalogState.Loaded }

            assertEquals(families, (loaded as CatalogState.Loaded).families)
        }

    @Test
    fun `restart serves a cached selection without re-downloading`() =
        runTest {
            val cache = FakeFontFaceStore().apply { preload("Inter") }
            val repository =
                fontRepository(
                    catalogFile(),
                    cache,
                    FakeFontSelectionStore(FontSelection(latin = FontSource.GoogleFonts("Inter"))),
                )

            val resolved = repository.resolved.first { it.latin != null }

            assertEquals(cache.cachedFontOrNull("Inter"), resolved.latin)
            assertTrue(cache.downloads.isEmpty())
        }

    @Test
    fun `a failed download adds the family to downloadFailed`() =
        runTest {
            val cache = FakeFontFaceStore().apply { failing += "Inter" }
            val repository = fontRepository(catalogFile(), cache)

            repository.choose(FontSlot.LATIN, FontSource.GoogleFonts("Inter"))
            runCurrent()

            assertEquals(setOf("Inter"), repository.downloadFailed.value)
            assertNull(repository.resolved.value.latin)
        }

    @Test
    fun `re-choosing the failed family retries and a success clears downloadFailed`() =
        runTest {
            val cache = FakeFontFaceStore().apply { failing += "Inter" }
            val repository = fontRepository(catalogFile(), cache)
            repository.choose(FontSlot.LATIN, FontSource.GoogleFonts("Inter"))
            runCurrent()
            cache.failing.clear()

            // The persisted selection does not change, so without the retry
            // trigger this second choose would never reach a new resolve pass.
            repository.choose(FontSlot.LATIN, FontSource.GoogleFonts("Inter"))
            runCurrent()

            assertEquals(listOf("Inter", "Inter"), cache.downloads)
            assertEquals(emptySet(), repository.downloadFailed.value)
            assertNotNull(repository.resolved.value.latin)
        }

    @Test
    fun `choosing a different family clears the stale downloadFailed entry`() =
        runTest {
            val cache = FakeFontFaceStore().apply { failing += "Inter" }
            val repository = fontRepository(catalogFile(), cache)
            repository.choose(FontSlot.LATIN, FontSource.GoogleFonts("Inter"))
            runCurrent()

            repository.choose(FontSlot.LATIN, FontSource.GoogleFonts("Roboto"))
            runCurrent()

            assertEquals(emptySet(), repository.downloadFailed.value)
        }

    @Test
    fun `a system font selection resolves straight from disk with no download`() =
        runTest {
            val installed =
                SystemFontFamily(
                    familyName = "Roboto Condensed",
                    files = listOf(File("/system/fonts/RobotoCondensed-Regular.ttf")),
                    supportsLatin = true,
                    supportsCjk = false,
                )
            val cache = FakeFontFaceStore()
            val repository =
                fontRepository(
                    catalogFile(),
                    cache,
                    FakeFontSelectionStore(FontSelection(latin = FontSource.SystemFont("Roboto Condensed"))),
                    systemFontSource = SystemFontSource { listOf(installed) },
                )
            runCurrent()

            val resolved = assertIs<CachedFont.Static>(repository.resolved.value.latin)

            assertEquals(mapOf(400 to installed.files.single()), resolved.fileByWeight)
            assertTrue(cache.downloads.isEmpty())
            assertEquals(emptySet(), repository.downloading.value)
        }

    @Test
    fun `a system font selection that disappears from the catalog falls back to the system font`() =
        runTest {
            val repository =
                fontRepository(
                    catalogFile(),
                    FakeFontFaceStore(),
                    FakeFontSelectionStore(FontSelection(latin = FontSource.SystemFont("Ghost Face"))),
                    systemFontSource = SystemFontSource { emptyList() },
                )
            runCurrent()

            assertNull(repository.resolved.value.latin)
        }

    @Test
    fun `a system font family with italic files resolves to the upright file per weight regardless of file order`() =
        runTest {
            val regular = File("/system/fonts/Roboto-Regular.ttf")
            val italic = File("/system/fonts/Roboto-Italic.ttf")
            val bold = File("/system/fonts/Roboto-Bold.ttf")
            val boldItalic = File("/system/fonts/Roboto-BoldItalic.ttf")

            // weightFromFileName has no italic token, so Regular/Italic both guess
            // 400 and Bold/BoldItalic both guess 700 — associateBy is
            // last-write-wins, so without the upright filter the resolved file for
            // a weight would depend on enumeration order. Assert both orderings so
            // neither can hide the bug.
            listOf(
                listOf(italic, regular, boldItalic, bold),
                listOf(regular, italic, bold, boldItalic),
            ).forEach { fileOrder ->
                val installed = SystemFontFamily("Roboto", fileOrder, supportsLatin = true, supportsCjk = false)
                val repository =
                    fontRepository(
                        catalogFile(),
                        FakeFontFaceStore(),
                        FakeFontSelectionStore(FontSelection(latin = FontSource.SystemFont("Roboto"))),
                        systemFontSource = SystemFontSource { listOf(installed) },
                    )
                runCurrent()

                val resolved = assertIs<CachedFont.Static>(repository.resolved.value.latin)

                assertEquals(regular, resolved.fileByWeight[400])
                assertEquals(bold, resolved.fileByWeight[700])
            }
        }

    @Test
    fun `an italic-only system font family has no upright file and falls back to the system font`() =
        runTest {
            val installed =
                SystemFontFamily(
                    familyName = "Handwriting Italic",
                    files = listOf(File("/system/fonts/HandwritingItalic-Italic.ttf")),
                    supportsLatin = true,
                    supportsCjk = false,
                )
            val repository =
                fontRepository(
                    catalogFile(),
                    FakeFontFaceStore(),
                    FakeFontSelectionStore(FontSelection(latin = FontSource.SystemFont("Handwriting Italic"))),
                    systemFontSource = SystemFontSource { listOf(installed) },
                )
            runCurrent()

            assertNull(repository.resolved.value.latin)
        }

    @Test
    fun `a system font selection is excluded from Google cache eviction`() =
        runTest {
            val cache = FakeFontFaceStore().apply { preload("Inter") }
            val repository =
                fontRepository(
                    catalogFile(),
                    cache,
                    FakeFontSelectionStore(
                        FontSelection(
                            latin = FontSource.SystemFont("Roboto Condensed"),
                            cjk = FontSource.GoogleFonts("Inter"),
                        ),
                    ),
                    systemFontSource = SystemFontSource {
                        listOf(
                            SystemFontFamily("Roboto Condensed", emptyList(), true, false),
                        )
                    },
                )
            runCurrent()

            // The eviction "keep" set is Google-only: a system font family name
            // must never appear there, since evictExcept only ever operates
            // inside filesDir/google_fonts/ and has no directory for it anyway.
            assertTrue(cache.evictions.all { (keep, _) -> "Roboto Condensed" !in keep })
            assertTrue(cache.evictions.any { (keep, _) -> keep == setOf("Inter") })
        }

    @Test
    fun `resolvedOnce settles for the default system selection`() =
        runTest {
            val repository = fontRepository(catalogFile(), FakeFontFaceStore())

            runCurrent()

            assertTrue(repository.resolvedOnce.value)
        }

    @Test
    fun `resolvedOnce settles even when the download fails`() =
        runTest {
            val cache = FakeFontFaceStore().apply { failing += "Inter" }
            val repository =
                fontRepository(
                    catalogFile(),
                    cache,
                    FakeFontSelectionStore(FontSelection(latin = FontSource.GoogleFonts("Inter"))),
                )

            runCurrent()

            // A failed resolve still settles: the fallback IS the first frame's
            // real typeface, and the splash must not wait for a retry.
            assertTrue(repository.resolvedOnce.value)
        }

    @Test
    fun `resolvedOnce waits for enumeration when a system font is selected`() =
        runTest {
            val enumerated = CompletableDeferred<List<SystemFontFamily>>()
            val repository =
                fontRepository(
                    catalogFile(),
                    FakeFontFaceStore(),
                    FakeFontSelectionStore(FontSelection(latin = FontSource.SystemFont("Roboto"))),
                    systemFontSource = SystemFontSource { enumerated.await() },
                )

            runCurrent()
            // Resolved against a not-yet-enumerated catalog the slot would fall
            // back now and swap a moment later; the signal must hold for that.
            assertFalse(repository.resolvedOnce.value)

            enumerated.complete(emptyList())
            runCurrent()
            // Enumeration landing (even empty) makes the fallback final.
            assertTrue(repository.resolvedOnce.value)
        }

    @Test
    fun `a pass the cache fails falls back to the system font and the next choice resolves`() =
        runTest {
            val cache = FakeFontFaceStore().apply { failNextLookup(SecurityException("cache unreadable")) }
            val repository =
                fontRepository(
                    catalogFile(),
                    cache,
                    FakeFontSelectionStore(FontSelection(latin = FontSource.GoogleFonts("Inter"))),
                )
            runCurrent()

            assertEquals(ResolvedFonts.System, repository.resolved.value)
            assertTrue(repository.resolvedOnce.value)

            repository.choose(FontSlot.LATIN, FontSource.GoogleFonts("Roboto"))
            runCurrent()

            assertNotNull(repository.resolved.value.latin)
        }

    @Test
    fun `a failed installed font scan lists none and the pipeline still resolves`() =
        runTest {
            val repository =
                fontRepository(
                    catalogFile(),
                    FakeFontFaceStore(),
                    FakeFontSelectionStore(FontSelection(latin = FontSource.SystemFont("Roboto"))),
                    systemFontSource = SystemFontSource { throw SecurityException("fonts unreadable") },
                )
            runCurrent()

            // The selection waits for the scan; a failed scan must still count as finished.
            assertTrue(repository.resolvedOnce.value)
            assertEquals(emptyList(), repository.systemFonts.value)
            assertNull(repository.resolved.value.latin)

            repository.choose(FontSlot.LATIN, FontSource.GoogleFonts("Inter"))
            runCurrent()

            assertNotNull(repository.resolved.value.latin)
        }

    @Test
    fun `each retry of a failed family runs a new pass`() =
        runTest {
            val cache = FakeFontFaceStore().apply { failing += "Inter" }
            val repository =
                fontRepository(
                    catalogFile(),
                    cache,
                    FakeFontSelectionStore(FontSelection(latin = FontSource.GoogleFonts("Inter"))),
                )
            runCurrent()

            repeat(2) {
                repository.choose(FontSlot.LATIN, FontSource.GoogleFonts("Inter"))
                runCurrent()
            }

            assertEquals(listOf("Inter", "Inter", "Inter"), cache.downloads)
        }

    // Real threads over the real cache: the font file request blocks on the server while the scan lands.
    @Test
    fun `the installed font scan landing does not restart a Google font download`() {
        val planRequests = AtomicInteger()
        val fileRequests = AtomicInteger()
        val fileRequested = CountDownLatch(1)
        val releaseFile = CountDownLatch(1)
        val server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    when (request.path) {
                        "/download/list?family=Inter" -> {
                            planRequests.incrementAndGet()
                            MockResponse().setBody(variableManifest(server.loopbackUrl("/vf.ttf")))
                        }

                        "/vf.ttf" -> {
                            fileRequests.incrementAndGet()
                            fileRequested.countDown()
                            releaseFile.await(CANCEL_WAIT_MS, TimeUnit.MILLISECONDS)
                            MockResponse().setBody("not really a ttf")
                        }

                        else -> {
                            MockResponse().setResponseCode(404)
                        }
                    }
            }
        server.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val scan = CompletableDeferred<List<SystemFontFamily>>()
            val api = GoogleFontsApi(OkHttpClient(), server.loopbackUrl("/"), ioDispatcher = Dispatchers.IO)
            val repository =
                FontRepository(
                    api = FontCatalogSource { null },
                    cache = FontCache(tempFolder.newFolder("google_fonts"), api, Dispatchers.IO).asFaceStore(),
                    preferences = FakeFontSelectionStore(FontSelection(latin = FontSource.GoogleFonts("Inter"))),
                    systemFontSource = SystemFontSource { scan.await() },
                    catalogFile = catalogFile(),
                    scope = scope,
                    ioDispatcher = Dispatchers.IO,
                )
            assertTrue(fileRequested.await(CANCEL_WAIT_MS, TimeUnit.MILLISECONDS))

            scan.complete(listOf(SystemFontFamily("Roboto", emptyList(), supportsLatin = true, supportsCjk = false)))
            val resolved =
                runBlocking {
                    withTimeout(CANCEL_WAIT_MS) { repository.systemFonts.first { it.isNotEmpty() } }
                    // A restarted pass would ask for the plan again at once; give it the time to.
                    withTimeoutOrNull(RESTART_WAIT_MS) { while (planRequests.get() < 2) delay(10) }
                    releaseFile.countDown()
                    withTimeout(CANCEL_WAIT_MS) { repository.resolved.first { it.latin != null } }
                }

            assertEquals(1, planRequests.get())
            assertEquals(1, fileRequests.get())
            assertIs<CachedFont.Variable>(resolved.latin)
        } finally {
            releaseFile.countDown()
            scope.cancel()
            server.shutdown()
        }
    }

    private fun variableManifest(fileUrl: String): String =
        """{"manifest": {"fileRefs": [{"filename": "Inter-VariableFont_wght.ttf", "url": "$fileUrl"}]}}"""

    private fun catalogFile(): File = File(tempFolder.root, "catalog.json")

    private companion object {
        // How long, in real time, the scan test waits for a restarted pass to ask for the plan again.
        const val RESTART_WAIT_MS = 1_000L
    }
}
