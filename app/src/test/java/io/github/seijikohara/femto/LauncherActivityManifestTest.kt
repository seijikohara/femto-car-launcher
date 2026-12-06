package io.github.seijikohara.femto

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Manifest facts the launcher's behaviour depends on, pinned where a reader can
 * see why they matter.
 *
 * A night-mode change is a configuration change, and an Activity that does not
 * declare it is destroyed and rebuilt: the dashboard blanks, the map WebView is
 * torn down and re-created, and the relaunch comes back through the splash — so
 * the theme looks like it changed *after* the launcher finished starting, which
 * is what a driver reported. Declaring `uiMode` keeps the content on screen and
 * lets Compose recompose the theme in place.
 *
 * The launch attributes travel with it: `singleTask` plus the HOME category is
 * what makes this a launcher at all (`AGENTS.md#launcher-behavior`), and
 * dropping either would change what the HOME button does.
 */
@RunWith(RobolectricTestRunner::class)
class LauncherActivityManifestTest {
    private val activityInfo: ActivityInfo
        get() =
            ApplicationProvider
                .getApplicationContext<android.content.Context>()
                .let { context ->
                    context.packageManager.getActivityInfo(
                        ComponentName(context, MainActivity::class.java),
                        0,
                    )
                }

    @Test
    fun `a night mode change is handled without recreating the activity`() {
        assertTrue(
            activityInfo.configChanges and ActivityInfo.CONFIG_UI_MODE != 0,
            "MainActivity does not declare uiMode in configChanges, so a light/dark " +
                "flip relaunches the launcher through the splash",
        )
    }

    @Test
    fun `the launcher keeps a single task`() {
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TASK, activityInfo.launchMode)
    }

    @Test
    fun `the launcher answers both the HOME and the LAUNCHER category`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val resolving =
            listOf(Intent.CATEGORY_HOME, Intent.CATEGORY_LAUNCHER).associateWith { category ->
                context.packageManager
                    .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)
                    .any { it.activityInfo.name == MainActivity::class.java.name }
            }
        assertEquals(mapOf(Intent.CATEGORY_HOME to true, Intent.CATEGORY_LAUNCHER to true), resolving)
    }

    @Test
    fun `the launcher declares its state not needed`() {
        assertTrue(activityInfo.flags and ActivityInfo.FLAG_STATE_NOT_NEEDED != 0)
    }

    // media3-exoplayer's own manifest asks for WAKE_LOCK: left to its
    // defaults, the player enables a local wake lock for its stuck-playback
    // detection. The video window opts out (WAKE_MODE_NONE), and the audit log
    // in .claude/rules/permissions.md lists every permission the APK requests,
    // so the manifest removes the merged entry instead of growing the list.
    @Test
    fun `no library merges in the wake lock permission`() {
        val requested =
            ApplicationProvider
                .getApplicationContext<android.content.Context>()
                .let { context ->
                    context.packageManager
                        .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
                        .requestedPermissions
                        .orEmpty()
                        .toList()
                }
        assertFalse(android.Manifest.permission.WAKE_LOCK in requested, "WAKE_LOCK merged in: $requested")
    }
}
