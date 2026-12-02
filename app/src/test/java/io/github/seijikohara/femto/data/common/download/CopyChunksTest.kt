package io.github.seijikohara.femto.data.common.download

import io.github.seijikohara.femto.testfixtures.digitBytes
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class CopyChunksTest {
    @Test
    fun `a write that fails mid-copy is a storage failure`() =
        runTest {
            // What a full disk (ENOSPC) looks like to the copy loop.
            val fullDisk =
                object : OutputStream() {
                    override fun write(b: Int): Unit = throw IOException("No space left on device")
                }

            assertFailsWith<FileWriteException> {
                digitBytes(100).inputStream().copyChunks(fullDisk, limit = 100)
            }
        }

    @Test
    fun `a read that fails mid-copy stays a network failure`() =
        runTest {
            val droppedConnection =
                object : InputStream() {
                    override fun read(): Int = throw IOException("Connection reset")
                }

            val failure =
                assertFailsWith<IOException> {
                    droppedConnection.copyChunks(ByteArrayOutputStream(), limit = 100)
                }
            assertFalse(failure is FileWriteException)
        }
}
