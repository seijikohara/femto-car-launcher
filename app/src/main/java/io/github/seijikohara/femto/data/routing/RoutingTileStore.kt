package io.github.seijikohara.femto.data.routing

import android.content.Context
import android.os.storage.StorageManager
import androidx.core.content.getSystemService
import io.github.seijikohara.femto.data.common.allOrNull
import io.github.seijikohara.femto.data.common.download.ProbeResult
import io.github.seijikohara.femto.data.common.download.RemoteFile
import io.github.seijikohara.femto.data.common.download.RemoteFileApi
import io.github.seijikohara.femto.data.common.download.RemoteFileFeed
import io.github.seijikohara.femto.data.common.download.RevalidationResult
import io.github.seijikohara.femto.data.common.download.TransferResult
import io.github.seijikohara.femto.data.common.download.allocatableBytesOrZero
import io.github.seijikohara.femto.data.common.download.downloadHttpClient
import io.github.seijikohara.femto.data.common.download.hasRoomFor
import io.github.seijikohara.femto.data.common.femtoUserAgent
import io.github.seijikohara.femto.data.common.syncToDisk
import io.github.seijikohara.femto.data.common.writeAtomically
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Where brouter.de publishes the routing data of the whole world, one `<tile>.rd5` file per 5° tile. */
internal const val ROUTING_TILE_HOST_PREFIX = "https://brouter.de/brouter/segments4/"

/** brouter.de rebuilds the routing data once a week, so a tile is checked against the server at most that often. */
internal const val ROUTING_TILE_CHECK_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000

private const val ROUTING_DIR = "routing"
private const val SEGMENTS_DIR = "segments"
private const val RECORDS_DIR = "records"
private const val DOWNLOADS_DIR = "downloads"
private const val TILE_SUFFIX = ".rd5"
private const val PART_SUFFIX = ".rd5.part"
private const val RECORD_SUFFIX = ".json"

private val TileNamePattern = Regex("[EW]\\d{1,3}_[NS]\\d{1,2}")

private val RecordJson = Json { ignoreUnknownKeys = true }

/** What the store knows about one tile beside its data file. */
@Serializable
internal data class RoutingTileRecord(
    /** The installed file as the server described it; null when the server has no file for the tile (open sea). */
    val file: RemoteFile?,
    /** When the server last answered for the tile. */
    val checkedAtEpochMs: Long,
)

internal data class InstalledRoutingTile(
    val name: String,
    val sizeBytes: Long,
    /** The Last-Modified of the installed file, when the server sent one. */
    val dataDateEpochMs: Long?,
    val checkedAtEpochMs: Long?,
)

internal enum class TileFetchResult {
    INSTALLED,

    /** The server has no file for the tile: no road crosses it, and a route does without it. */
    NO_DATA,

    /** No answer, or one that ended early; a part is kept for a resume. */
    NETWORK_FAILED,

    /**
     * The rest of the tile would not leave the free space the system keeps. A part of the file announced first stays
     * for a resume; a part of a larger file the server sent instead is gone.
     */
    NO_SPACE,

    /** A file could not be written, and what the download wrote is gone: a disk that filled up must not stay full. */
    STORAGE_FAILED,
}

internal enum class TileRefreshResult {
    NOT_INSTALLED,

    /** Checked within the last [ROUTING_TILE_CHECK_INTERVAL_MS]; nothing was asked. */
    NOT_DUE,

    /** The server still has the installed file, or has none any more and the installed one stays. */
    UNCHANGED,
    UPDATED,
    NETWORK_FAILED,

    /** The newer file would not leave the free space the system keeps; the installed tile stays. */
    NO_SPACE,
    STORAGE_FAILED,
}

/** What a [RoutingTileStore.check] of an installed tile found; it downloads nothing. */
internal sealed interface TileCheckResult {
    data object NotInstalled : TileCheckResult

    /** Checked within the last [ROUTING_TILE_CHECK_INTERVAL_MS]; nothing was asked. */
    data object NotDue : TileCheckResult

    /** The server still has the installed file, or has none any more and the installed one stays; the check counts. */
    data object Unchanged : TileCheckResult

    /** The server has another file of [sizeBytes]; the check does not count, so a [RoutingTileStore.refresh] fetches it. */
    data class Changed(
        val sizeBytes: Long,
    ) : TileCheckResult

    /** No answer; the check does not count, and the installed tile stays. */
    data object Unavailable : TileCheckResult
}

/**
 * The routing tiles on the device, and their downloads from brouter.de.
 *
 * A tile is installed when its `.rd5` file is in [segmentDir], which holds nothing else: the engine reads that
 * directory, and a download reaches it only by a rename once the part has the size the server announced. A record
 * beside each tile keeps what the server said about it, so a later check can ask with a conditional request; a record
 * without a file marks a tile the server has none for, which is not asked again until it is due.
 *
 * Each tile has its own [Mutex], so a download of one tile, which can take minutes for 100 MB, holds up no other: a
 * fetch, refresh or delete waits only for an operation on the same tile. [deleteAll] waits for the operations under way
 * to end and holds new ones back until it is done. A download starts only when the rest of its file leaves the free
 * space the system keeps, with what the other running downloads still have to write counted as taken. The constructor
 * stays injectable for JVM tests; production wiring goes through [get].
 */
internal class RoutingTileStore(
    private val root: File,
    private val feed: RemoteFileFeed,
    /** The bytes the volume of [root] can still allocate. */
    private val freeBytes: () -> Long,
    private val hostPrefix: String = ROUTING_TILE_HOST_PREFIX,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    // Never pruned: the names are the 5° tiles of the earth, at most 72 × 36 of them.
    private val tileLocks = ConcurrentHashMap<String, Mutex>()

    // A tile operation counts itself in [running] through [door]; deleteAll holds the door while it waits for none.
    private val door = Mutex()
    private val running = MutableStateFlow(0)

    // What each running download still has to write, by tile name, kept current by the transport's progress reports.
    private val claimedBytes = ConcurrentHashMap<String, Long>()

    // Orders the room checks, so two downloads cannot both claim the same free bytes.
    private val claimLock = Mutex()

    // Counts the tile operations that have ended, so [installed] reads the directory again after each.
    private val revision = MutableStateFlow(0L)

    /** The directory the engine reads the tiles from. */
    val segmentDir: File get() = File(root, SEGMENTS_DIR)

    /** The installed tiles, as [installedTiles] lists them, read again whenever a tile operation of this store ends. */
    val installed: Flow<List<InstalledRoutingTile>> = revision.map { installedTiles() }

    private val recordsDir get() = File(root, RECORDS_DIR)
    private val downloadsDir get() = File(root, DOWNLOADS_DIR)

    /**
     * Make sure the tile [name] is installed, downloading it when it is not; an installed tile asks nothing. A download
     * reports the bytes the part holds so far and the file's size through [onProgress].
     */
    suspend fun fetch(
        name: String,
        onProgress: (receivedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): TileFetchResult =
        guarded(name) {
            val record = recordOrNull(name)
            when {
                dataFile(name).isFile -> TileFetchResult.INSTALLED
                record != null && record.file == null && !record.isDue() -> TileFetchResult.NO_DATA
                else -> download(name, onProgress)
            }
        }

    /**
     * The bytes a [fetch] of each of [names] would download, as the server announces them, so the driver sees the size
     * before anything is fetched: an installed tile and one known to have no data count nothing, and so does one the
     * server answers it has none for. Null when the server could not say for one of them. Nothing is stored: the
     * [fetch] that follows asks again.
     */
    suspend fun downloadSizeBytes(names: List<String>): Long? =
        missingTiles(names)
            .map { name ->
                when (val probe = feed.probe(tileUrl(name))) {
                    is ProbeResult.Found -> probe.file.sizeBytes
                    ProbeResult.Gone -> 0L
                    ProbeResult.SizeUnknown, ProbeResult.Unavailable -> null
                }
            }.allOrNull()
            ?.sum()

    /**
     * Check an installed tile against the server when its last check is [ROUTING_TILE_CHECK_INTERVAL_MS] old, and
     * replace it when the server has a newer file. The installed file stays in place until the new one is whole. A
     * download reports its progress through [onProgress], as a [fetch] does.
     */
    suspend fun refresh(
        name: String,
        onProgress: (receivedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): TileRefreshResult =
        guarded(name) {
            when (val due = dueCheck(name)) {
                DueCheck.NotInstalled -> TileRefreshResult.NOT_INSTALLED
                DueCheck.NotDue -> TileRefreshResult.NOT_DUE
                is DueCheck.Due -> revalidate(name, due.kept, onProgress)
            }
        }

    /**
     * Ask the server, as [refresh] does, whether it has a newer file for an installed tile whose check is due, but
     * download nothing: a route shows the size of a newer file before it is fetched, like the size of a missing one.
     */
    suspend fun check(name: String): TileCheckResult =
        guarded(name) {
            when (val due = dueCheck(name)) {
                DueCheck.NotInstalled -> {
                    TileCheckResult.NotInstalled
                }

                DueCheck.NotDue -> {
                    TileCheckResult.NotDue
                }

                is DueCheck.Due -> {
                    when (val check = feed.revalidate(tileUrl(name), due.kept)) {
                        RevalidationResult.NotModified, RevalidationResult.Gone -> {
                            stampChecked(name, due.kept)
                            TileCheckResult.Unchanged
                        }

                        is RevalidationResult.Changed -> {
                            TileCheckResult.Changed(check.file.sizeBytes)
                        }

                        RevalidationResult.Unavailable -> {
                            TileCheckResult.Unavailable
                        }
                    }
                }
            }
        }

    /**
     * Count an installed tile whose check is due as checked now, without asking the server: the driver chose to route
     * with it rather than fetch the newer file a [check] found, so the question comes back a week later, not on the
     * next route. False when the tile is not installed or its check is not due.
     */
    suspend fun markChecked(name: String): Boolean =
        guarded(name) {
            when (val due = dueCheck(name)) {
                is DueCheck.Due -> stampChecked(name, due.kept)
                DueCheck.NotInstalled, DueCheck.NotDue -> false
            }
        }

    /** The names among [names] that are neither installed nor known to have no data. */
    suspend fun missingTiles(names: List<String>): List<String> =
        withContext(ioDispatcher) {
            names.filter { name ->
                requireTileName(name)
                !dataFile(name).isFile && !hasNoData(name)
            }
        }

    /** The names among [names] not known to have no data, installed or not; a name that is no tile name stays. */
    suspend fun withoutNoData(names: List<String>): List<String> =
        withContext(ioDispatcher) { names.filterNot { TileNamePattern.matches(it) && hasNoData(it) } }

    /** The installed tiles, by name. */
    suspend fun installedTiles(): List<InstalledRoutingTile> =
        withContext(ioDispatcher) {
            segmentDir
                .listFiles { file -> file.isFile && file.name.endsWith(TILE_SUFFIX) }
                .orEmpty()
                .map { file -> file.name.removeSuffix(TILE_SUFFIX) }
                .filter(TileNamePattern::matches)
                .sorted()
                .map { name ->
                    val record = recordOrNull(name)
                    InstalledRoutingTile(
                        name = name,
                        sizeBytes = dataFile(name).length(),
                        dataDateEpochMs = record?.file?.lastModifiedEpochMs,
                        checkedAtEpochMs = record?.checkedAtEpochMs,
                    )
                }
        }

    /** Remove the tile [name], its record, and any part of it, once an operation on the same tile has ended. */
    suspend fun delete(name: String) {
        guarded(name) {
            listOf(dataFile(name), recordFile(name), partFile(name), pendingFile(name)).forEach(File::delete)
        }
    }

    /** Remove every tile, record and part, once the tile operations under way have ended; new ones wait for it. */
    suspend fun deleteAll() {
        door.withLock {
            running.first { it == 0 }
            try {
                withContext(ioDispatcher) {
                    listOf(segmentDir, recordsDir, downloadsDir).forEach(File::deleteRecursively)
                }
            } finally {
                revision.update { it + 1 }
            }
        }
    }

    private suspend fun <T> guarded(
        name: String,
        block: suspend () -> T,
    ): T {
        requireTileName(name)
        door.withLock { running.update { it + 1 } }
        return try {
            tileLocks.computeIfAbsent(name) { Mutex() }.withLock { withContext(ioDispatcher) { block() } }
        } finally {
            running.update { it - 1 }
            revision.update { it + 1 }
        }
    }

    // A tile installed without a record has nothing to send back and is compared by a plain look.
    private fun dueCheck(name: String): DueCheck {
        val data = dataFile(name)
        val record = recordOrNull(name)?.takeIf { it.file != null }
        return when {
            !data.isFile -> DueCheck.NotInstalled
            record != null && !record.isDue() -> DueCheck.NotDue
            else -> DueCheck.Due(kept = record?.file ?: RemoteFile(data.length(), null, null))
        }
    }

    private sealed interface DueCheck {
        data object NotInstalled : DueCheck

        data object NotDue : DueCheck

        data class Due(
            val kept: RemoteFile,
        ) : DueCheck
    }

    private suspend fun revalidate(
        name: String,
        kept: RemoteFile,
        onProgress: (receivedBytes: Long, totalBytes: Long) -> Unit,
    ): TileRefreshResult =
        when (val check = feed.revalidate(tileUrl(name), kept)) {
            // A tile the server no longer has keeps routing on the installed copy.
            RevalidationResult.NotModified, RevalidationResult.Gone -> {
                stampChecked(name, kept)
                TileRefreshResult.UNCHANGED
            }

            is RevalidationResult.Changed -> {
                when (install(name, check.file, onProgress)) {
                    TileFetchResult.INSTALLED -> {
                        TileRefreshResult.UPDATED
                    }

                    // Gone by the time of the download: the installed tile stays, checked now, as after a 304.
                    TileFetchResult.NO_DATA -> {
                        stampChecked(name, kept)
                        TileRefreshResult.UNCHANGED
                    }

                    TileFetchResult.NETWORK_FAILED -> {
                        TileRefreshResult.NETWORK_FAILED
                    }

                    TileFetchResult.NO_SPACE -> {
                        TileRefreshResult.NO_SPACE
                    }

                    TileFetchResult.STORAGE_FAILED -> {
                        TileRefreshResult.STORAGE_FAILED
                    }
                }
            }

            RevalidationResult.Unavailable -> {
                TileRefreshResult.NETWORK_FAILED
            }
        }

    private suspend fun download(
        name: String,
        onProgress: (receivedBytes: Long, totalBytes: Long) -> Unit,
    ): TileFetchResult =
        when (val probe = feed.probe(tileUrl(name))) {
            is ProbeResult.Found -> install(name, probe.file, onProgress)
            ProbeResult.Gone -> TileFetchResult.NO_DATA.also { stampChecked(name, null) }
            ProbeResult.SizeUnknown, ProbeResult.Unavailable -> TileFetchResult.NETWORK_FAILED
        }

    // The part is resumed only when the pending record says it holds the start of [file]: the bytes of another file
    // would precede the new file's tail. A file the server sends instead replaces the part, which goes before the
    // record of the new file is stored, so a process that dies in between leaves no old bytes beside that record.
    private suspend fun install(
        name: String,
        file: RemoteFile,
        onProgress: (receivedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): TileFetchResult {
        val part = partFile(name)
        val ready = pendingOrNull(name) == file || (part.deletedOrAbsent() && writePending(name, file))
        return try {
            when {
                !ready -> TileFetchResult.STORAGE_FAILED
                !claimRoom(name, file.sizeBytes - part.length()) -> TileFetchResult.NO_SPACE
                else -> transfer(name, file, onProgress)
            }
        } finally {
            claimedBytes.remove(name)
        }
    }

    private suspend fun transfer(
        name: String,
        file: RemoteFile,
        onProgress: (receivedBytes: Long, totalBytes: Long) -> Unit,
    ): TileFetchResult {
        val part = partFile(name)
        // Why onRestart declined the file the server sent instead, for the refusal the transport reports next.
        var refusal = TileFetchResult.STORAGE_FAILED
        val result =
            feed.download(
                url = tileUrl(name),
                part = part,
                expected = file,
                // The old part goes once the new file is accepted, so its length counts as free.
                onRestart = { sent ->
                    if (claimRoom(name, sent.sizeBytes, freedBytes = part.length())) {
                        part.deletedOrAbsent() && writePending(name, sent)
                    } else {
                        refusal = TileFetchResult.NO_SPACE
                        false
                    }
                },
                onProgress = { receivedBytes, totalBytes ->
                    claimedBytes[name] = totalBytes - receivedBytes
                    onProgress(receivedBytes, totalBytes)
                },
            )
        return when (result) {
            is TransferResult.Complete -> {
                commit(name, result.file)
            }

            TransferResult.Interrupted, TransferResult.Unavailable -> {
                TileFetchResult.NETWORK_FAILED
            }

            // A full disk must not stay full until the next fetch: the trip log and the settings write to it too.
            TransferResult.StorageFailed -> {
                discardDownload(name)
                TileFetchResult.STORAGE_FAILED
            }

            // The transport has deleted the part; its record describes nothing now.
            is TransferResult.Refused -> {
                discardDownload(name)
                refusal
            }

            TransferResult.Gone -> {
                pendingFile(name).delete()
                // An installed tile stays; only a tile never installed is marked as having no data.
                if (!dataFile(name).isFile) stampChecked(name, null)
                TileFetchResult.NO_DATA
            }
        }
    }

    // True when [bytes] more leave the free space the system keeps, with what the other running downloads still have
    // to write counted as taken; the claim then stands for [name] until its install ends.
    private suspend fun claimRoom(
        name: String,
        bytes: Long,
        freedBytes: Long = 0,
    ): Boolean =
        claimLock.withLock {
            val claimedByOthers = claimedBytes.filterKeys { it != name }.values.sum()
            hasRoomFor(bytes + claimedByOthers, freeBytes() + freedBytes)
                .also { fits -> if (fits) claimedBytes[name] = bytes }
        }

    // The engine reads every .rd5 in the directory, so only a whole file of the announced size is renamed into it,
    // synced first: a head unit stops by losing power, and a rename can reach the disk before the bytes it names.
    private fun commit(
        name: String,
        file: RemoteFile,
    ): TileFetchResult {
        val part = partFile(name)
        val data = dataFile(name)
        val committed =
            part.length() == file.sizeBytes &&
                part.syncToDisk() &&
                (segmentDir.isDirectory || segmentDir.mkdirs()) &&
                part.renameTo(data)
        if (!committed) part.delete()
        pendingFile(name).delete()
        return if (committed) {
            // A tile whose record could not be written still routes; its next check compares it by a plain look.
            stampChecked(name, file)
            TileFetchResult.INSTALLED
        } else {
            TileFetchResult.STORAGE_FAILED
        }
    }

    private fun discardDownload(name: String) = listOf(partFile(name), pendingFile(name)).forEach(File::delete)

    private fun RoutingTileRecord.isDue(): Boolean = isCheckDue(checkedAtEpochMs, clock())

    private fun hasNoData(name: String): Boolean = recordOrNull(name)?.let { it.file == null } == true

    private fun tileUrl(name: String) = hostPrefix + name + TILE_SUFFIX

    private fun dataFile(name: String) = File(segmentDir, name + TILE_SUFFIX)

    private fun recordFile(name: String) = File(recordsDir, name + RECORD_SUFFIX)

    private fun partFile(name: String) = File(downloadsDir, name + PART_SUFFIX)

    private fun pendingFile(name: String) = File(downloadsDir, name + RECORD_SUFFIX)

    private fun recordOrNull(name: String): RoutingTileRecord? =
        recordFile(name).decodedOrNull(RoutingTileRecord.serializer())

    private fun pendingOrNull(name: String): RemoteFile? = pendingFile(name).decodedOrNull(RemoteFile.serializer())

    // A record counts the tile as checked now, by [clock]: the clock [isDue] compares against, whose guard for a clock
    // set back holds only while every record is dated by it.
    private fun stampChecked(
        name: String,
        file: RemoteFile?,
    ): Boolean =
        writeAtomically(
            recordFile(name),
            RecordJson.encodeToString(RoutingTileRecord.serializer(), RoutingTileRecord(file, clock())).toByteArray(),
        )

    private fun writePending(
        name: String,
        file: RemoteFile,
    ): Boolean =
        writeAtomically(pendingFile(name), RecordJson.encodeToString(RemoteFile.serializer(), file).toByteArray())

    companion object {
        @Volatile
        private var instance: RoutingTileStore? = null

        // Construction touches no file and opens no connection.
        fun get(context: Context): RoutingTileStore =
            instance ?: synchronized(this) {
                instance ?: context.applicationContext
                    .let { app ->
                        val noBackupDir = app.noBackupFilesDir
                        val storage = app.getSystemService<StorageManager>()
                        RoutingTileStore(
                            root = routingDir(app),
                            feed =
                                RemoteFileApi(
                                    downloadHttpClient(),
                                    femtoUserAgent,
                                    hostPrefix = ROUTING_TILE_HOST_PREFIX,
                                ),
                            freeBytes = { storage?.allocatableBytesOrZero(noBackupDir) ?: 0L },
                        )
                    }.also { instance = it }
            }
    }
}

/** The routing data's home: outside backup, since a tile is up to 100 MB and can be fetched again. */
internal fun routingDir(app: Context): File = File(app.noBackupFilesDir, ROUTING_DIR)

private fun requireTileName(name: String) = require(TileNamePattern.matches(name)) { "not a routing tile name: $name" }

private fun File.deletedOrAbsent(): Boolean = delete() || !exists()

// A record that cannot be read counts as none: the tile is then fetched or checked again, which rewrites it.
private fun <T> File.decodedOrNull(serializer: KSerializer<T>): T? =
    takeIf { it.isFile }?.let { file ->
        runCatching { RecordJson.decodeFromString(serializer, file.readText()) }.getOrNull()
    }
