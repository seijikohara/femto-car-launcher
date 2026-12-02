package io.github.seijikohara.femto.data.routing

import android.util.Log
import io.github.seijikohara.femto.data.common.download.RemoteFile
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog
import java.io.FileNotFoundException
import kotlin.test.assertEquals

// Robolectric only for ShadowLog: the plain JVM stubs android.util.Log. A root
// that is a regular file makes every record write fail to open its file.
@RunWith(RobolectricTestRunner::class)
class RoutingTileFilesTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `a tile record that cannot be written is logged with its exception class`() {
        RoutingTileFiles(tempFolder.newFile("routing")) { 0L }.stampChecked(TILE_NAME, null)

        assertEquals(listOf(warning("tile record not written")), routingTileFilesLog())
    }

    @Test
    fun `a pending tile record that cannot be written is logged with its exception class`() {
        RoutingTileFiles(tempFolder.newFile("routing")) { 0L }.writePending(TILE_NAME, PendingFile)

        assertEquals(listOf(warning("pending tile record not written")), routingTileFilesLog())
    }
}

private const val TILE_NAME = "E5_N45"

private val PendingFile = RemoteFile(sizeBytes = 1, etag = null, lastModifiedEpochMs = null)

// The class only: no throwable whose message could quote the path.
private fun warning(text: String) = Triple(Log.WARN, "$text: ${FileNotFoundException::class.java.simpleName}", null)

private fun routingTileFilesLog() =
    ShadowLog.getLogsForTag("RoutingTileFiles").map { Triple(it.type, it.msg, it.throwable) }
