package io.github.seijikohara.femto.data.update

import android.util.Log
import io.github.seijikohara.femto.data.common.writeAtomicallyCatching
import java.io.File
import java.security.MessageDigest

// The staged download: the APK and the manifest it was verified against, side
// by side so the system reclaims them together. Fixed names — the manifest's
// asset name is remote input and never becomes a path.
private const val STAGED_APK = "update.apk"
private const val STAGED_MANIFEST = "update.json"

/**
 * The updater's staged download in [dir]: the APK, the manifest it was
 * verified against, and the integrity gate between them. The class takes no
 * lock and assumes nothing about the thread. [UpdateRepository] holds its
 * staging lock only around the download and its verification and around the
 * deletion after a discard, so a download never finds a file a discard is
 * about to delete.
 */
internal class StagedUpdate(
    private val dir: File,
) {
    val apk = File(dir, STAGED_APK)
    private val stagedManifest = File(dir, STAGED_MANIFEST)

    // The manifest first, then the APK's size; the hash waits for the hand-off.
    fun holds(manifest: UpdateManifest): Boolean = manifestOrNull() == manifest && apk.hasSizeOf(manifest)

    fun hasApkSizedFor(manifest: UpdateManifest): Boolean = apk.hasSizeOf(manifest)

    fun apkMatches(manifest: UpdateManifest): Boolean = apk.matches(manifest)

    fun manifestOrNull(): UpdateManifest? =
        stagedManifest.takeIf { it.isFile }?.let { file ->
            runCatching { parseUpdateManifest(file.readText()) }
                .onFailure { Log.w(UPDATE_REPOSITORY_TAG, "staged manifest unreadable", it) }
                .getOrNull()
        }

    // Written only once the APK verified: while the APK stays it vouches for
    // it, and if the system trims the APK it still carries the offer across a
    // restart. A failed write costs only that restore. Written whole or not at
    // all: a manifest torn by a power cut would read as unreadable, and the
    // next start would delete the verified APK it vouches for.
    fun writeManifest(manifest: UpdateManifest) {
        writeAtomicallyCatching(stagedManifest, manifest.toJson().toByteArray())
            .onFailure { Log.w(UPDATE_REPOSITORY_TAG, "staging the manifest failed", it) }
    }

    // Everything under [dir] belongs to the staged download, a
    // transfer's leftover part file included.
    fun clear() {
        dir.deleteRecursively()
    }

    // The staged APK and any transfer leftover go; the manifest stays, so the
    // offer outlives the file.
    fun clearApk() {
        dir.listFiles()?.filterNot { it == stagedManifest }?.forEach { it.deleteRecursively() }
    }
}

private fun File.hasSizeOf(manifest: UpdateManifest): Boolean = isFile && length() == manifest.apk.size

// Size first: a mismatch there settles it without reading ~45 MB. A file that
// cannot be read counts as a mismatch, so the gate fails closed.
private fun File.matches(manifest: UpdateManifest): Boolean =
    hasSizeOf(manifest) &&
        runCatching { sha256Hex() }
            .onFailure { Log.w(UPDATE_REPOSITORY_TAG, "staged APK unreadable: ${it.javaClass.simpleName}") }
            .getOrNull() == manifest.apk.sha256

private fun File.sha256Hex(): String =
    MessageDigest
        .getInstance("SHA-256")
        .apply {
            inputStream().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                generateSequence { input.read(buffer).takeIf { it != -1 } }.forEach { update(buffer, 0, it) }
            }
        }.digest()
        .toHexString()
