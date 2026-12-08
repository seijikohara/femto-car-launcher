package io.github.seijikohara.femto

import android.Manifest
import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.data.system.SystemPermissionSignals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import kotlin.test.assertEquals

/**
 * A grant the user makes in the system Settings app reaches the launcher as a refresh, whether Settings covered the
 * launcher (a stop and a start) or sat beside it in split screen (no stop, only a return to the top resumed state).
 */
@RunWith(RobolectricTestRunner::class)
class GrantWatchingActivityTest {
    private var refreshes = 0

    // Main-looper collection, so each idle() delivers the refreshes emitted before it.
    private val collector =
        CoroutineScope(Dispatchers.Main).apply {
            launch { SystemPermissionSignals.refreshes.collect { refreshes++ } }
        }

    private val activity: ActivityController<WatchingActivity> =
        Robolectric.buildActivity(WatchingActivity::class.java).setup().also { idle() }

    @After
    fun tearDown() {
        activity.pause().stop().destroy()
        collector.cancel()
        idle()
    }

    @Test
    fun `a grant made beside the launcher refreshes when the launcher is top again`() {
        activity.topActivityResumed(false)
        grantLocation()
        activity.topActivityResumed(true)
        idle()

        assertEquals(1, refreshes)
    }

    @Test
    fun `a grant made over the launcher refreshes when the launcher starts again`() {
        activity.pause().stop()
        grantLocation()
        activity.start().resume()
        idle()

        assertEquals(1, refreshes)
    }

    @Test
    fun `a return to the top without a grant refreshes nothing`() {
        activity.topActivityResumed(false)
        activity.topActivityResumed(true)
        idle()

        assertEquals(0, refreshes)
    }

    private fun grantLocation() =
        shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    // Robolectric instantiates it by reflection.
    class WatchingActivity : GrantWatchingActivity()
}
