package io.github.seijikohara.femto.data.update

import android.util.Log
import io.github.seijikohara.femto.data.common.atomicTempSibling
import io.github.seijikohara.femto.testfixtures.FakeApkBody
import io.github.seijikohara.femto.testfixtures.fakeUpdateManifest
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.io.FileNotFoundException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Robolectric only for ShadowLog: the plain JVM stubs android.util.Log, and the
// warn lines are what a head-unit report carries.
@RunWith(RobolectricTestRunner::class)
class StagedUpdateTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `an APK of the manifest's size that cannot be read fails the gate`() {
        // The manifest describes these very bytes, so only the failed read can
        // fail the gate.
        val manifest = fakeUpdateManifest(versionCode = 2)
        val staged = StagedUpdate(tempFolder.newFolder("update"))
        staged.apk.writeBytes(FakeApkBody)
        staged.apk.setReadable(false)
        // A runner that reads the file anyway (root) cannot reach the branch.
        assumeTrue(!staged.apk.canRead())
        assertTrue(staged.hasApkSizedFor(manifest))

        assertFalse(staged.apkMatches(manifest))
    }

    // A report then tells an I/O fault from a corrupted download, which the
    // caller's mismatch line alone cannot.
    @Test
    fun `an APK that cannot be read is logged once with its exception class`() {
        val manifest = fakeUpdateManifest(versionCode = 2)
        val staged = StagedUpdate(tempFolder.newFolder("update"))
        staged.apk.writeBytes(FakeApkBody)
        staged.apk.setReadable(false)
        assumeTrue(!staged.apk.canRead())

        staged.apkMatches(manifest)

        assertEquals(
            // The class only: no throwable whose message could quote the path.
            listOf(Triple(Log.WARN, "staged APK unreadable: ${FileNotFoundException::class.java.simpleName}", null)),
            ShadowLog.getLogsForTag(UPDATE_REPOSITORY_TAG).map { Triple(it.type, it.msg, it.throwable) },
        )
    }

    @Test
    fun `a manifest write that fails keeps the previous manifest whole`() {
        val dir = tempFolder.newFolder("update")
        val staged = StagedUpdate(dir).apply { writeManifest(fakeUpdateManifest(versionCode = 2)) }
        dir.blockManifestTempFile()

        staged.writeManifest(fakeUpdateManifest(versionCode = 3))

        assertEquals(fakeUpdateManifest(versionCode = 2), staged.manifestOrNull())
    }

    @Test
    fun `a manifest write that fails with none before leaves none`() {
        val dir = tempFolder.newFolder("update").apply { blockManifestTempFile() }
        val staged = StagedUpdate(dir)

        staged.writeManifest(fakeUpdateManifest(versionCode = 3))

        assertFalse(File(dir, STAGED_MANIFEST_NAME).exists())
    }

    @Test
    fun `a manifest write that fails logs its cause`() {
        val dir = tempFolder.newFolder("update").apply { blockManifestTempFile() }

        StagedUpdate(dir).writeManifest(fakeUpdateManifest(versionCode = 3))

        assertEquals(
            listOf(Triple(Log.WARN, "staging the manifest failed", FileNotFoundException::class.java.simpleName)),
            ShadowLog
                .getLogsForTag(UPDATE_REPOSITORY_TAG)
                .map { Triple(it.type, it.msg, it.throwable?.javaClass?.simpleName) },
        )
    }

    @Test
    fun `clearing the APK removes a temp file a failed write left and keeps the manifest`() {
        val dir = tempFolder.newFolder("update")
        val staged = StagedUpdate(dir).apply { writeManifest(fakeUpdateManifest(versionCode = 2)) }
        dir.blockManifestTempFile()
        staged.writeManifest(fakeUpdateManifest(versionCode = 3))

        staged.clearApk()

        assertEquals(listOf(STAGED_MANIFEST_NAME), dir.list()?.toList())
    }

    @Test
    fun `clearing the staged download removes a temp file a failed write left`() {
        val dir = tempFolder.newFolder("update").apply { blockManifestTempFile() }
        val staged = StagedUpdate(dir).apply { writeManifest(fakeUpdateManifest(versionCode = 3)) }

        staged.clear()

        assertNull(dir.list())
    }
}

private const val STAGED_MANIFEST_NAME = "update.json"

// A non-empty directory where the manifest's temp file goes: the write cannot
// open it, and the delete after the failure cannot remove it, so it stays as a
// write cut short by a power loss would leave it.
private fun File.blockManifestTempFile() {
    File(this, STAGED_MANIFEST_NAME).atomicTempSibling().resolve("blocked").apply {
        parentFile?.mkdirs()
        writeText("x")
    }
}
