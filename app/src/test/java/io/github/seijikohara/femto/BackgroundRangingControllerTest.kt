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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals

/**
 * The notification grant the trip notification needs is asked for when the user turns background ranging on, never
 * at a return to the foreground: the collection restarts at each one. The notification grant is missing throughout.
 */
@RunWith(RobolectricTestRunner::class)
class BackgroundRangingControllerTest {
    private val enabled = MutableStateFlow(true)
    private val launcher = RecordingLauncher()
    private val activity = Robolectric.buildActivity(ComponentActivity::class.java)

    @Before
    fun setUp() {
        activity.create()
        BackgroundRangingController(activity.get(), launcher) { enabled }.observeBackgroundRanging()
    }

    @Test
    fun `returns to the foreground with the setting on ask nothing`() {
        grantLocation()
        activity.start().resume()
        idle()
        returnToForeground()
        returnToForeground()

        assertEquals(emptyList(), launcher.requests)
    }

    @Test
    fun `turning the setting on asks once`() {
        grantLocation()
        enabled.value = false
        activity.start().resume()
        idle()

        enabled.value = true
        idle()
        returnToForeground()

        assertEquals(listOf(listOf(Manifest.permission.POST_NOTIFICATIONS)), launcher.requests)
    }

    // The settings toggle does not require location: the ask waits for the
    // grant, then comes once.
    @Test
    fun `turning the setting on without location asks once location is granted`() {
        enabled.value = false
        activity.start().resume()
        idle()
        enabled.value = true
        idle()
        assertEquals(emptyList(), launcher.requests, "asked before location was granted")

        grantLocation()
        returnToForeground()
        returnToForeground()
        returnToForeground()

        assertEquals(listOf(listOf(Manifest.permission.POST_NOTIFICATIONS)), launcher.requests)
    }

    private fun grantLocation() =
        shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun returnToForeground() {
        activity.pause().stop()
        idle()
        activity.start().resume()
        idle()
    }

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
}
