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
import io.github.seijikohara.femto.data.system.SystemPermissionSignals
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The notification grant the trip notification needs is asked for once per process, while the setting is on and
 * location is granted, and once more after the user turns the setting off and on. The launcher asks for location only
 * in onCreate, so the location grant lands on a fresh Activity and controller. The notification grant is missing
 * throughout. The ask waits while the startup request for the dashboard permissions is in flight, because Android
 * answers a second request with an empty result and no dialog.
 */
@RunWith(RobolectricTestRunner::class)
class BackgroundRangingControllerTest {
    private val enabled = MutableStateFlow(true)
    private val launcher = RecordingLauncher()

    // The test's own process: the process-wide latch would carry asks from one test to the next.
    private val askLatch = NotificationAskLatch()

    private var dashboardRequestInFlight = false

    // The Activities still alive: their collectors listen to the process-wide refresh signal, so each is destroyed
    // before the next test can emit it.
    private val liveActivities = mutableListOf<ActivityController<ComponentActivity>>()

    @After
    fun destroyLiveActivities() {
        liveActivities.forEach { it.pause().stop().destroy() }
        idle()
    }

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

    @Test
    fun `the ask waits for the dashboard request and follows its result`() {
        grantLocation()
        dashboardRequestInFlight = true
        startActivity()
        val whileInFlight = launcher.requests.toList()
        dashboardRequestInFlight = false
        refresh()

        assertEquals(listOf(emptyList(), listOf(NOTIFICATION_REQUEST)), listOf(whileInFlight, launcher.requests))
    }

    // Android's answer to an overlapping or interrupted request: no dialog reached the user.
    @Test
    fun `an empty notification result lets the next return ask again`() {
        grantLocation()
        val activity = startActivity()
        onNotificationAskResult(emptyMap(), askLatch)
        idle()
        returnToForeground(activity)

        assertEquals(listOf(NOTIFICATION_REQUEST, NOTIFICATION_REQUEST), launcher.requests)
    }

    // An immediate re-ask would loop on a dialog the platform keeps answering empty.
    @Test
    fun `an empty notification result asks nothing at once`() {
        grantLocation()
        startActivity()
        onNotificationAskResult(emptyMap(), askLatch)
        idle()

        assertEquals(listOf(NOTIFICATION_REQUEST), launcher.requests)
    }

    @Test
    fun `a refresh while the setting is on keeps the ask spent`() {
        grantLocation()
        val activity = startActivity()
        refresh()
        returnToForeground(activity)

        assertEquals(listOf(NOTIFICATION_REQUEST), launcher.requests)
    }

    @Test
    fun `a refresh while the setting is on stops no service`() {
        grantLocation()
        startActivity()
        refresh()

        assertNull(shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStoppedService)
    }

    private fun startActivity(): ActivityController<ComponentActivity> =
        Robolectric.buildActivity(ComponentActivity::class.java).also { activity ->
            activity.create()
            BackgroundRangingController(activity.get(), launcher, { dashboardRequestInFlight }, { enabled }, askLatch)
                .observeBackgroundRanging()
            activity.start().resume()
            liveActivities += activity
            idle()
        }

    private fun recreate(activity: ActivityController<ComponentActivity>): ActivityController<ComponentActivity> {
        activity.pause().stop().destroy()
        liveActivities -= activity
        idle()
        return startActivity()
    }

    // What the dashboard result, or a grant found at a start, emits.
    private fun refresh() {
        SystemPermissionSignals.refreshes.tryEmit(Unit)
        idle()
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
