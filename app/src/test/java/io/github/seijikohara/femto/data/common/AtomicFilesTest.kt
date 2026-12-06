package io.github.seijikohara.femto.data.common

import android.util.Log
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

// Robolectric only for ShadowLog: the plain JVM stubs android.util.Log. The platform directory sync is not exercised
// here, because Robolectric's shadow of open(2) cannot open a directory.
@RunWith(RobolectricTestRunner::class)
class AtomicFilesTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    // A sweep finds a write's leftover by this name, so the name must not drift.
    @Test
    fun `the temporary file sits beside its target with the tmp suffix`() {
        val dir = File("offline_map")

        assertEquals(File(dir, "index-v1.json.tmp"), File(dir, "index-v1.json").atomicTempSibling())
    }

    // A parent that is a regular file makes the temp file impossible to open.
    @Test
    fun `a write that cannot open its temp file hands back the cause`() {
        val target = File(tempFolder.newFile("not-a-dir"), "update.json")

        val result = writeAtomicallyCatching(target, byteArrayOf(1))

        assertIs<FileNotFoundException>(result.exceptionOrNull())
    }

    // A non-empty directory at the target refuses the rename, which throws nothing of its own.
    @Test
    fun `a rename that fails hands back an IOException and removes the temp file`() {
        val target = tempFolder.newFolder("update.json").apply { File(this, "child").writeText("x") }

        val result = writeAtomicallyCatching(target, byteArrayOf(1))

        assertIs<IOException>(result.exceptionOrNull())
        assertFalse(target.atomicTempSibling().exists())
    }

    // The target must already stand in the directory when it is flushed, or the flush would not carry the rename.
    @Test
    fun `a write flushes the target's directory after the rename`() {
        val dir = tempFolder.newFolder("update")
        val target = File(dir, "update.json")
        val flushed = mutableListOf<Pair<File, Boolean>>()

        writeAtomicallyCatching(target, byteArrayOf(1), directorySync = { flushed += it to target.isFile })

        assertEquals(listOf(dir to true), flushed)
    }

    @Test
    fun `a rename that fails flushes no directory`() {
        val target = tempFolder.newFolder("update.json").apply { File(this, "child").writeText("x") }
        val flushed = mutableListOf<File>()

        writeAtomicallyCatching(target, byteArrayOf(1), directorySync = { flushed += it })

        assertEquals(emptyList(), flushed)
    }

    // The file is in place once the rename returns; only the flush of its entry failed.
    @Test
    fun `a directory flush that fails still reports the write as done`() {
        val target = File(tempFolder.newFolder("update"), "update.json")

        val result = writeAtomicallyCatching(target, byteArrayOf(7), directorySync = { throw IOException("EIO") })

        assertTrue(result.isSuccess)
        assertEquals(listOf<Byte>(7), target.readBytes().toList())
    }

    @Test
    fun `a directory flush that fails is logged with its exception class`() {
        val target = File(tempFolder.newFolder("update"), "update.json")

        writeAtomicallyCatching(target, byteArrayOf(7), directorySync = { throw IOException("EIO") })

        assertEquals(
            // The class only: no throwable whose message could quote the path.
            listOf(Triple(Log.WARN, "directory not synced after a rename: IOException", null)),
            ShadowLog.getLogsForTag("AtomicFiles").map { Triple(it.type, it.msg, it.throwable) },
        )
    }
}
