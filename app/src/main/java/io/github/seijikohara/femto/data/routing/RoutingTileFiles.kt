package io.github.seijikohara.femto.data.routing

import android.content.Context
import android.util.Log
import io.github.seijikohara.femto.data.common.LenientJson
import io.github.seijikohara.femto.data.common.download.RemoteFile
import io.github.seijikohara.femto.data.common.writeAtomicallyCatching
import kotlinx.serialization.KSerializer
import java.io.File

private const val TAG = "RoutingTileFiles"

private const val ROUTING_DIR = "routing"
private const val SEGMENTS_DIR = "segments"
private const val RECORDS_DIR = "records"
private const val DOWNLOADS_DIR = "downloads"
internal const val TILE_SUFFIX = ".rd5"
private const val PART_SUFFIX = ".rd5.part"
private const val RECORD_SUFFIX = ".json"

/**
 * The routing data's files under [root]: the tiles, the record beside each, and the parts and pending records of
 * downloads. Every name here is on the device's disk, so a rename strands the tiles an earlier build installed. The
 * store calls this under its own locks; nothing here takes one.
 */
internal class RoutingTileFiles(
    private val root: File,
    private val clock: () -> Long,
) {
    val segmentDir: File get() = File(root, SEGMENTS_DIR)

    val recordsDir get() = File(root, RECORDS_DIR)
    val downloadsDir get() = File(root, DOWNLOADS_DIR)

    fun dataFile(name: String) = File(segmentDir, name + TILE_SUFFIX)

    fun recordFile(name: String) = File(recordsDir, name + RECORD_SUFFIX)

    fun partFile(name: String) = File(downloadsDir, name + PART_SUFFIX)

    fun pendingFile(name: String) = File(downloadsDir, name + RECORD_SUFFIX)

    fun recordOrNull(name: String): RoutingTileRecord? = recordFile(name).decodedOrNull(RoutingTileRecord.serializer())

    fun pendingOrNull(name: String): RemoteFile? = pendingFile(name).decodedOrNull(RemoteFile.serializer())

    // A record counts the tile as checked now, by [clock]: the clock [isDue] compares against, whose guard for a clock
    // set back holds only while every record is dated by it.
    fun stampChecked(
        name: String,
        file: RemoteFile?,
    ): Boolean =
        writeAtomicallyCatching(
            recordFile(name),
            LenientJson.encodeToString(RoutingTileRecord.serializer(), RoutingTileRecord(file, clock())).toByteArray(),
        ).onFailure { Log.w(TAG, "tile record not written: ${it.javaClass.simpleName}") }
            .isSuccess

    fun writePending(
        name: String,
        file: RemoteFile,
    ): Boolean =
        writeAtomicallyCatching(
            pendingFile(name),
            LenientJson.encodeToString(RemoteFile.serializer(), file).toByteArray(),
        ).onFailure { Log.w(TAG, "pending tile record not written: ${it.javaClass.simpleName}") }
            .isSuccess

    fun discardDownload(name: String) = listOf(partFile(name), pendingFile(name)).forEach(File::delete)
}

/** The routing data's home: outside backup, since a tile is up to 100 MB and can be fetched again. */
internal fun routingDir(app: Context): File = File(app.noBackupFilesDir, ROUTING_DIR)

internal fun File.deletedOrAbsent(): Boolean = delete() || !exists()

// A record that cannot be read counts as none: the tile is then fetched or checked again, which rewrites it.
private fun <T> File.decodedOrNull(serializer: KSerializer<T>): T? =
    takeIf { it.isFile }?.let { file ->
        runCatching { LenientJson.decodeFromString(serializer, file.readText()) }
            .onFailure { Log.w(TAG, "unreadable tile record ignored: ${it.javaClass.simpleName}") }
            .getOrNull()
    }
