package io.github.seijikohara.femto.data.fonts

import android.util.Log
import io.github.seijikohara.femto.data.common.DirectorySync
import io.github.seijikohara.femto.data.common.LenientJson
import io.github.seijikohara.femto.data.common.PlatformDirectorySync
import io.github.seijikohara.femto.data.common.await
import io.github.seijikohara.femto.data.common.awaitUse
import io.github.seijikohara.femto.data.common.download.copyChunks
import io.github.seijikohara.femto.data.common.renameDurablyTo
import io.github.seijikohara.femto.data.common.syncToDiskCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "GoogleFontsApi"

private const val METADATA_PATH = "/metadata/fonts"

private const val DOWNLOAD_LIST_PATH = "/download/list"

// Google's metadata endpoints guard JSON responses with an XSSI prefix
// (`)]}'`) on some routes and omit it on others. Strip it defensively so both
// `/metadata/fonts` (no prefix) and `/download/list` (prefixed) decode.
private fun stripXssiPrefix(body: String): String = body.removePrefix(")]}'").trimStart()

/**
 * Read-only client for the public Google Fonts catalog and font files. Needs no
 * API key and no Google Play Services: the catalog comes from the public
 * metadata route and the typeface files download straight from `fonts.gstatic`,
 * so the launcher works on head units that lack Play Services.
 */
internal class GoogleFontsApi(
    private val client: OkHttpClient,
    // `fonts.google.com` serves the catalog + per-family file manifest; the TTF
    // bytes live on `fonts.gstatic.com` (URLs come from the manifest itself).
    private val metadataBaseUrl: String,
    private val ioDispatcher: CoroutineDispatcher,
    // Flushes a downloaded part before its rename; a seam, so a JVM test can watch the call or make it fail.
    private val syncFile: (File) -> Result<Unit> = File::syncToDiskCatching,
    // Flushes the family directory after the rename; a seam, so a JVM test can watch the call.
    private val directorySync: DirectorySync = PlatformDirectorySync,
) {
    private fun apiUrl(path: String): String = metadataBaseUrl.trimEnd('/') + path

    /** Fetch the full catalog (~1.9k families), popularity-sorted. */
    suspend fun catalog(): List<GoogleFontFamily>? =
        withContext(ioDispatcher) {
            runCatching {
                val request = Request.Builder().url(apiUrl(METADATA_PATH)).build()
                client.newCall(request).await().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "catalog HTTP ${response.code}")
                        return@use null
                    }
                    response.body.string().let { body ->
                        LenientJson
                            .decodeFromString<CatalogResponse>(stripXssiPrefix(body))
                            .familyMetadataList
                            .sortedBy { it.popularity }
                    }
                }
            }.onFailure {
                // runCatching also traps cancellation; rethrow so a cancelled
                // call propagates instead of logging as a phantom outage
                // (matches ReverseGeocoderRepository).
                if (it is CancellationException) throw it
                Log.w(TAG, "catalog failed", it)
            }.getOrNull()
        }

    /**
     * Resolve the best single download for [family]: the upright variable font
     * when one exists (one file spanning every weight, full CJK coverage), else
     * the static weights. Returns null when the manifest cannot be read.
     */
    suspend fun plan(family: String): FontDownloadPlan? =
        withContext(ioDispatcher) {
            runCatching {
                val encoded = family.replace(" ", "%20")
                val request =
                    Request.Builder().url(apiUrl(DOWNLOAD_LIST_PATH) + "?family=$encoded").build()
                client.newCall(request).await().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "manifest HTTP ${response.code} for $family")
                        return@use null
                    }
                    response.body.string().let { body ->
                        LenientJson
                            .decodeFromString<DownloadListResponse>(stripXssiPrefix(body))
                            .manifest
                            .fileRefs
                            .let(::planFrom)
                    }
                }
            }.onFailure {
                if (it is CancellationException) throw it
                Log.w(TAG, "manifest failed for $family", it)
            }.getOrNull()
        }

    /** Download [url] into [target], replacing any partial file. Returns success. */
    suspend fun downloadTo(
        url: String,
        target: File,
    ): Boolean =
        withContext(ioDispatcher) {
            // Stream to a temp file then atomically rename so a crash mid-download
            // never leaves a truncated TTF that Typeface loading would reject.
            val tmp = File(target.parentFile, target.name + ".part")
            runCatching {
                val request = Request.Builder().url(url).build()
                client.newCall(request).awaitUse { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "download HTTP ${response.code} for $url")
                        return@awaitUse false
                    }
                    val body = response.body
                    target.parentFile?.mkdirs()
                    // In chunks, so a superseded download stops at a cancel instead of
                    // streaming the whole family on.
                    tmp.outputStream().use { out ->
                        body.byteStream().use { it.copyChunks(out, limit = Long.MAX_VALUE) }
                    }
                    // Synced first: a head unit stops by losing power, and a rename can
                    // reach the disk before the bytes it names, leaving an empty weight
                    // file that the cache's completeness marker would vouch for.
                    val synced =
                        syncFile(tmp)
                            .onFailure { Log.w(TAG, "${tmp.name} not synced: ${it.javaClass.simpleName}") }
                            .isSuccess
                    // A silently ignored rename failure would report success while the
                    // target never appears, sending the caller into an endless
                    // re-download loop with no log trail. The directory is flushed after
                    // the rename: a variable font writes no completeness marker whose
                    // own flush would carry it, so a power cut could otherwise undo it.
                    synced &&
                        tmp.renameDurablyTo(target, directorySync).also { renamed ->
                            if (!renamed) Log.w(TAG, "rename to ${target.name} failed for $url")
                        }
                }
            }
                // The part never outlives the call: renamed into place on success,
                // removed after a failed rename, a failure or a cancel.
                .also { tmp.delete() }
                .onFailure {
                    if (it is CancellationException) throw it
                    Log.w(TAG, "download failed for $url", it)
                }.getOrDefault(false)
        }

    private fun planFrom(refs: List<FileRef>): FontDownloadPlan? {
        val ttf = refs.filter { it.filename.endsWith(".ttf", ignoreCase = true) }
        // Prefer the upright variable font: a single file carries every weight and
        // the complete glyph set, which is essential for CJK faces the CSS API
        // would otherwise split into hundreds of unicode-range chunks.
        ttf
            .firstOrNull { it.filename.contains("VariableFont") && isUprightFileName(it.filename) }
            ?.let { return FontDownloadPlan.Variable(it.url) }
        // No variable font: collect the upright static weights we render at.
        val statics =
            StaticWeightSuffix.entries
                .mapNotNull { suffix ->
                    ttf
                        .filter { isUprightFileName(it.filename) }
                        .firstOrNull { it.filename.endsWith("-${suffix.token}.ttf") }
                        ?.let { suffix.weight to it.url }
                }.toMap()
        return statics.takeIf { it.isNotEmpty() }?.let(FontDownloadPlan::Static)
    }

    @Serializable
    private data class CatalogResponse(
        val familyMetadataList: List<GoogleFontFamily> = emptyList(),
    )

    @Serializable
    private data class DownloadListResponse(
        val manifest: Manifest = Manifest(),
    )

    @Serializable
    private data class Manifest(
        val fileRefs: List<FileRef> = emptyList(),
    )

    @Serializable
    private data class FileRef(
        val filename: String = "",
        val url: String = "",
    )
}

/**
 * What to fetch for a family. [Variable] is one URL covering every weight via
 * the `wght` axis; [Static] is a weight-keyed set of single-weight files.
 */
internal sealed interface FontDownloadPlan {
    data class Variable(
        val url: String,
    ) : FontDownloadPlan

    data class Static(
        val urlByWeight: Map<Int, String>,
    ) : FontDownloadPlan
}

// Upright static-weight filename suffixes Google uses, mapped to CSS weights.
// Internal (not private): SystemFontCatalog's weightFromFileName reuses this
// same token set to guess a weight for an installed font file, so the two
// filename-based weight heuristics in data/fonts share one token table.
internal enum class StaticWeightSuffix(
    val token: String,
    val weight: Int,
) {
    THIN("Thin", 100),
    EXTRA_LIGHT("ExtraLight", 200),
    LIGHT("Light", 300),
    REGULAR("Regular", 400),
    MEDIUM("Medium", 500),
    SEMI_BOLD("SemiBold", 600),
    BOLD("Bold", 700),
    EXTRA_BOLD("ExtraBold", 800),
    BLACK("Black", 900),
}

// Filename tokens marking a slanted style. Internal (not private): the same
// filename-based italic exclusion is needed by FontRepository's
// resolveSystemFont (an installed family's weight map must not let an
// "-Italic.ttf" / "-Oblique.ttf" file win a weight slot from its upright
// sibling), so both filename-based italic exclusions in data/fonts share one
// token set instead of duplicating "italic" / "oblique" string literals.
internal val ItalicTokens = setOf("italic", "oblique")

/** True when [fileName] contains none of [ItalicTokens] — an upright style. */
internal fun isUprightFileName(fileName: String): Boolean =
    ItalicTokens.none { fileName.contains(it, ignoreCase = true) }
