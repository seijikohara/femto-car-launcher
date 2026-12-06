package io.github.seijikohara.femto.data.common

import android.system.Os
import android.system.OsConstants
import android.util.Log
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile

private const val TAG = "AtomicFiles"

/** The suffix of the temporary file [writeAtomically] writes beside its target; a sweep may delete any it finds. */
internal const val ATOMIC_WRITE_TEMP_SUFFIX = ".tmp"

/** Return the temporary file a write beside this target goes through before its rename into place. */
internal fun File.atomicTempSibling(): File = File(parentFile, name + ATOMIC_WRITE_TEMP_SUFFIX)

/**
 * Replace [target] with [bytes] whole or not at all, and report whether it was replaced.
 *
 * A temp file plus a rename makes the target whole or absent, never half-written. The sync before the rename keeps a
 * power cut (how a head unit stops) from leaving a renamed but empty file, the directory sync after it
 * ([renameDurablyTo]) keeps the power cut from undoing the rename, and a temp file that a failed write leaves goes at
 * once.
 */
internal fun writeAtomically(
    target: File,
    bytes: ByteArray,
): Boolean = writeAtomicallyCatching(target, bytes).isSuccess

/**
 * Replace [target] with [bytes] as [writeAtomically] does, and return the cause of a failure for the caller's log. A
 * rename that fails throws nothing, so its failure carries an [IOException] naming the two files. [directorySync]
 * flushes the renamed entry; a failure there does not fail the write.
 */
internal fun writeAtomicallyCatching(
    target: File,
    bytes: ByteArray,
    directorySync: DirectorySync = PlatformDirectorySync,
): Result<Unit> {
    val temp = target.atomicTempSibling()
    return runCatching {
        target.parentFile?.mkdirs()
        FileOutputStream(temp).use { output ->
            output.write(bytes)
            output.fd.sync()
        }
        if (!temp.renameDurablyTo(target, directorySync)) {
            throw IOException("${temp.name} not renamed to ${target.name}")
        }
    }.onFailure { temp.delete() }
}

/** Flush a directory's entries to the disk. A seam, so a JVM test can watch the call or make it fail. */
internal fun interface DirectorySync {
    fun sync(dir: File)
}

/** The platform's directory sync: fsync(2) on a read-only descriptor of the directory. */
internal val PlatformDirectorySync =
    DirectorySync { dir ->
        Os.open(dir.path, OsConstants.O_RDONLY, 0).let { descriptor ->
            try {
                Os.fsync(descriptor)
            } finally {
                Os.close(descriptor)
            }
        }
    }

/**
 * Rename this file to [target], then flush [target]'s directory, and report whether the rename succeeded.
 *
 * A rename lives in the directory's entries, which reach the disk on their own schedule: a head unit that loses power
 * at ignition off can come back without a rename that had already returned. The flush closes that window. The file is
 * in place once the rename returns, so a failed flush only logs.
 */
internal fun File.renameDurablyTo(
    target: File,
    directorySync: DirectorySync = PlatformDirectorySync,
): Boolean =
    renameTo(target).also { renamed ->
        if (renamed) {
            target.absoluteFile.parentFile?.let { dir ->
                runCatching { directorySync.sync(dir) }
                    .onFailure { Log.w(TAG, "directory not synced after a rename: ${it.javaClass.simpleName}") }
            }
        }
    }

/**
 * Flush the file's bytes to the disk without truncating it; false for a missing file or a failed sync.
 *
 * A rename can reach the disk before the bytes it names, so a downloaded file is synced before it is renamed into
 * place.
 */
internal fun File.syncToDisk(): Boolean = syncToDiskCatching().isSuccess

/**
 * Flush the file's bytes to the disk as [syncToDisk] does, and return the cause of a failure for the caller's log; a
 * missing file fails with a [FileNotFoundException].
 */
internal fun File.syncToDiskCatching(): Result<Unit> =
    if (isFile) {
        runCatching { RandomAccessFile(this, "rw").use { it.fd.sync() } }
    } else {
        Result.failure(FileNotFoundException(name))
    }
