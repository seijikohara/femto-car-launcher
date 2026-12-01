package io.github.seijikohara.femto.data.update

import io.github.seijikohara.femto.testfixtures.FakeApkBody
import io.github.seijikohara.femto.testfixtures.fakeUpdateManifest
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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
}
