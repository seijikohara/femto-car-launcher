package io.github.seijikohara.femto

import android.Manifest
import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import kotlin.test.assertEquals

/**
 * The notification grant the trip notification needs is asked for once per process, while the setting is on and
 * location is granted, and once more after the user turns the setting off and on. The launcher asks for location only
 * in onCreate, so the location grant lands on a fresh Activity and controller. The notification grant is missing
 * throughout.
 */
@RunWith(RobolectricTestRunner::class)
class BackgroundRangingControllerTest {
    private val enabled = MutableStateFlow(true)
    private val launcher = RecordingLauncher()

    // The test's own process: the process-wide latch would carry asks from one test to the next.
    private val askLatch = NotificationAskLatch()

    // A rotation, or the Activity a cold start creates around the location dialog.
    @Test
    fun `a new activity asks once after the location grant and the next one asks nothing`() {
        val first = startActivity()
        grantLocation()
        val second = recreate(first)
        recreate(second)

        assertEquals(listOf(NOTIFICATION_REQUEST), launcher.requests)
    }

    @Test
    fun `returns to the foreground ask nothing more`() {
        grantLocation()
        val activity = startActivity()
        repeat(3) { returnToForeground(activity) }

        assertEquals(listOf(NOTIFICATION_REQUEST), launcher.requests)
    }

    @Test
    fun `turning the setting off and on again asks once more`() {
        grantLocation()
        val activity = startActivity()
        enabled.value = false
        idle()
        enabled.value = true
        idle()
        returnToForeground(activity)

        assertEquals(listOf(NOTIFICATION_REQUEST, NOTIFICATION_REQUEST), launcher.requests)
    }

    @Test
    fun `the location grant asks nothing once the setting is off`() {
        val activity = startActivity()
        enabled.value = false
        idle()
        grantLocation()
        recreate(activity)

        assertEquals(emptyList(), launcher.requests)
    }

    private fun startActivity(): ActivityController<ComponentActivity> =
        Robolectric.buildActivity(ComponentActivity::class.java).also { activity ->
            activity.create()
            BackgroundRangingController(activity.get(), launcher, { enabled }, askLatch).observeBackgroundRanging()
            activity.start().resume()
            idle()
        }

    private fun recreate(activity: ActivityController<ComponentActivity>): ActivityController<ComponentActivity> {
        activity.pause().stop().destroy()
        idle()
        return startActivity()
    }

    private fun returnToForeground(activity: ActivityController<ComponentActivity>) {
        activity.pause().stop()
        idle()
        activity.start().resume()
        idle()
    }

    private fun grantLocation() =
        shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    // Records each permission request instead of showing the system dialog.
    private class RecordingLauncher : ActivityResultLauncher<Array<String>>() {
        val requests = mutableListOf<List<String>>()

        override fun launch(
            input: Array<String>,
            options: ActivityOptionsCompat?,
        ) {
            requests += input.toList()
        }

        override fun unregister() = Unit

        override val contract: ActivityResultContract<Array<String>, *> =
            ActivityResultContracts.RequestMultiplePermissions()
    }

    private companion object {
        val NOTIFICATION_REQUEST = listOf(Manifest.permission.POST_NOTIFICATIONS)
    }
}
