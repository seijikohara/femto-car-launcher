package io.github.seijikohara.femto.data.fonts

import android.util.Log
import io.github.seijikohara.femto.data.common.writeAtomically
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "FontCache"

/**
 * A downloaded typeface on disk. [Variable] is one file driving every weight via
 * the `wght` axis; [Static] is a weight-keyed set of single-weight files.
 */
internal sealed interface CachedFont {
    data class Variable(
        val file: File,
    ) : CachedFont

    data class Static(
        val fileByWeight: Map<Int, File>,
    ) : CachedFont
}

// An empty file is missing, not present: a build that renamed a weight into place without syncing it first could
// leave one behind after a power cut, and no typeface loads from it.
private fun File.isUsableWeight(): Boolean = isFile && length() > 0

/**
 * Disk cache for downloaded Google Fonts under `<filesDir>/google_fonts/`.
 *
 * Each family owns one slug directory holding either `variable.ttf` or a set of
 * `w<weight>.ttf` files. The layout lets [cachedFontOrNull] rebuild a family offline on
 * the next launch with no network round-trip, and lets [evictExcept] drop the
 * directories of families the user no longer selects.
 *
 * A static family also holds a `complete` marker listing the weights of the plan that
 * filled it, written only once every one of them is on disk. A pass superseded part-way
 * through a static download leaves some weights and no marker, so the family is not
 * served as whole; the next pass downloads the weights still missing.
 */
internal class FontCache(
    private val root: File,
    private val api: GoogleFontsApi,
    private val ioDispatcher: CoroutineDispatcher,
) {
    /** Return the complete on-disk font for [family] without touching the network. */
    fun cachedFontOrNull(family: String): CachedFont? {
        val dir = dirFor(family)
        if (!dir.isDirectory) return null
        val variable = File(dir, VARIABLE_FILE)
        if (variable.isFile) return CachedFont.Variable(variable)
        return markedWeightsOrNull(dir)
            ?.associateWith { weight -> staticFile(dir, weight) }
            ?.takeIf { fileByWeight -> fileByWeight.values.all { it.isUsableWeight() } }
            ?.let(CachedFont::Static)
    }

    /**
     * Return [family] from cache, downloading it first when absent or incomplete. When
     * neither the plan nor its download comes through, the static weights already on disk
     * still beat the system font, and the next pass completes them; with none, the result
     * is null and the caller falls back to the system font. This also keeps a cache from a
     * release that wrote no marker rendering until a pass with a network marks it, even
     * when the plan now offers a variable font that fails to download.
     */
    suspend fun ensure(family: String): CachedFont? =
        withContext(ioDispatcher) { cachedFontOrNull(family) }
            ?: when (val plan = api.plan(family)) {
                is FontDownloadPlan.Variable -> downloadVariable(family, plan)
                is FontDownloadPlan.Static -> downloadStatic(family, plan)
                null -> null
            }
            ?: withContext(ioDispatcher) { staticsOnDiskOrNull(dirFor(family)) }

    /**
     * Delete the cached directories of every family outside [keep], and outside
     * [alsoProtect]: a guard, kept, for a family whose download could still be
     * writing. FontRepository passes the families it is downloading, which is
     * none in practice: it cancels a superseded resolve pass and joins it, so
     * that pass's download has stopped, before the next pass evicts.
     */
    fun evictExcept(
        keep: Collection<String>,
        alsoProtect: Collection<String> = emptySet(),
    ) {
        val keepDirs = (keep + alsoProtect).map { dirFor(it).name }.toSet()
        root.listFiles().orEmpty().forEach { dir ->
            // A failed delete silently leaks disk on a storage-constrained head
            // unit; the next eviction pass retries, but leave a trail.
            if (dir.isDirectory && dir.name !in keepDirs && !dir.deleteRecursively()) {
                Log.w(TAG, "failed to evict font cache dir ${dir.name}")
            }
        }
    }

    private suspend fun downloadVariable(
        family: String,
        plan: FontDownloadPlan.Variable,
    ): CachedFont? {
        val target = File(dirFor(family), VARIABLE_FILE)
        return CachedFont.Variable(target).takeIf { api.downloadTo(plan.url, target) }
    }

    private suspend fun downloadStatic(
        family: String,
        plan: FontDownloadPlan.Static,
    ): CachedFont? {
        val dir = dirFor(family)
        val files =
            plan.urlByWeight
                .mapNotNull { (weight, url) ->
                    val target = staticFile(dir, weight)
                    // A weight already here arrived whole through a rename, in a pass cut short
                    // before the family was complete; only the missing weights download.
                    val present = withContext(ioDispatcher) { target.isUsableWeight() }
                    (weight to target).takeIf { present || api.downloadTo(url, target) }
                }.toMap()
        if (files.size == plan.urlByWeight.size) withContext(ioDispatcher) { markComplete(dir, plan.urlByWeight.keys) }
        return files.takeIf { it.isNotEmpty() }?.let(CachedFont::Static)
    }

    // Written last, so a marker on disk vouches for every weight it lists. A failed write
    // only costs the next pass a manifest request that finds every weight present.
    private fun markComplete(
        dir: File,
        weights: Set<Int>,
    ) {
        if (!writeAtomically(File(dir, COMPLETE_MARKER), weights.sorted().joinToString("\n").toByteArray())) {
            Log.w(TAG, "failed to mark font cache dir ${dir.name} complete")
        }
    }

    // Null without a marker (a pass cut short, or a cache from a release that wrote none)
    // and for a marker that cannot be read or parsed, which counts as incomplete.
    private fun markedWeightsOrNull(dir: File): List<Int>? =
        File(dir, COMPLETE_MARKER)
            .takeIf { it.isFile }
            ?.let { marker ->
                runCatching { marker.readLines() }
                    .onFailure { Log.w(TAG, "font cache marker unreadable: ${it.javaClass.simpleName}") }
                    .getOrNull()
            }?.map { line -> line.trim().toIntOrNull() ?: return null }
            ?.takeIf { it.isNotEmpty() }

    private fun staticsOnDiskOrNull(dir: File): CachedFont.Static? =
        dir
            .listFiles { file ->
                file.name.startsWith(STATIC_PREFIX) && file.name.endsWith(".ttf") && file.isUsableWeight()
            }.orEmpty()
            .mapNotNull { file ->
                file.name
                    .removePrefix(STATIC_PREFIX)
                    .removeSuffix(".ttf")
                    .toIntOrNull()
                    ?.let { it to file }
            }.toMap()
            .takeIf { it.isNotEmpty() }
            ?.let(CachedFont::Static)

    private fun staticFile(
        dir: File,
        weight: Int,
    ): File = File(dir, "$STATIC_PREFIX$weight.ttf")

    private fun dirFor(family: String): File = File(root, slug(family))

    private fun slug(family: String): String = family.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

    private companion object {
        const val VARIABLE_FILE = "variable.ttf"
        const val STATIC_PREFIX = "w"
        const val COMPLETE_MARKER = "complete"
    }
}
