package io.github.seijikohara.femto.data.common

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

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
}
