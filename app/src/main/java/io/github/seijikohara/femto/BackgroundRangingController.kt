package io.github.seijikohara.femto

import android.Manifest
import android.content.Context
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.seijikohara.femto.data.common.hasPostNotificationsPermission
import io.github.seijikohara.femto.data.common.isGranted
import io.github.seijikohara.femto.data.location.LocationGraph
import io.github.seijikohara.femto.data.location.hasFineLocationPermission
import io.github.seijikohara.femto.data.location.hasLocationPermission
import io.github.seijikohara.femto.data.system.SystemPermissionSignals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Drive [TripTrackingService] from the launcher's [activity]: start or stop it
 * with the background-ranging setting, and ask for the notification grant its
 * ongoing notification needs. [permissionsLauncher] is the Activity's own
 * launcher, registered before the Activity starts, as the platform requires.
 */
internal class BackgroundRangingController(
    private val activity: ComponentActivity,
    private val permissionsLauncher: ActivityResultLauncher<Array<String>>,
    // The persisted opt-in. A function, so the location pipeline is built once
    // the Activity starts rather than in onCreate; tests pass their own flow.
    private val enabledFlow: () -> Flow<Boolean> = { LocationGraph.get(activity).backgroundRangingEnabled },
) {
    // The opt-in as the collection last saw it, or null before the first
    // value. Kept outside repeatOnLifecycle: the collection restarts at every
    // return to the foreground, and its first value there is no change the
    // user made, so only an off-to-on change counts as turning it on.
    private var lastEnabled: Boolean? = null

    // Whether turning the toggle on still owes the notification-grant request.
    // The request waits for the location grant the service needs, so a toggle
    // turned on without it asks once location is granted, at a later start.
    // Kept outside repeatOnLifecycle with lastEnabled, for the same reason.
    private var askPending = false

    /**
     * Start or stop the background-ranging foreground service to track the
     * persisted opt-in toggle. The collection runs only in the STARTED state, so
     * the service is always *started* from the foreground (Android forbids a
     * background foreground-service start); when the launcher backgrounds the
     * collection pauses without stopping a running service, which is the point —
     * the trip keeps accruing behind a navigation app. Returning to the
     * foreground re-asserts the toggle, restarting tracking after any
     * out-of-process stop. The notification grant is asked for once per turn
     * of the toggle to on, as soon as location is granted too; never for a
     * start or a return alone.
     */
    fun observeBackgroundRanging() {
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                enabledFlow().collect { enabled ->
                    if (enabled && lastEnabled == false) askPending = true
                    if (!enabled) askPending = false
                    lastEnabled = enabled
                    // A location-typed foreground service throws on Android 14+ if
                    // started without a location grant, so gate on it. The toggle
                    // then takes effect on the next foreground once the user grants
                    // location, rather than crashing the launcher here.
                    if (enabled && activity.hasLocationPermission()) {
                        if (askPending) {
                            askPending = false
                            ensurePostNotificationsPermission()
                        }
                        startBackgroundRanging()
                    } else if (!enabled) {
                        TripTrackingService.stop(activity)
                    }
                }
            }
        }
    }

    // The platform can still reject a foreground-service start in rare timing
    // windows (e.g. a race with the app leaving the foreground); a failed start
    // must degrade to no background tracking, never crash the launcher.
    private fun startBackgroundRanging() {
        runCatching { TripTrackingService.start(activity) }
            .onFailure { Log.w(MAIN_ACTIVITY_TAG, "background ranging service start rejected", it) }
    }

    // The foreground service runs without it, but the ongoing trip notification
    // only shows once granted. Request at the opt-in point, never at startup.
    // POST_NOTIFICATIONS is a runtime grant at the minSdk-33 floor, so no
    // SDK_INT guard is needed.
    private fun ensurePostNotificationsPermission() {
        if (!activity.hasPostNotificationsPermission()) {
            permissionsLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }
}

/**
 * The runtime permissions the dashboard surfaces depend on, which [requestRuntimePermissions] asks for. The minSdk-33
 * floor makes BLUETOOTH_CONNECT and READ_PHONE_STATE unconditional runtime grants.
 */
internal val DashboardPermissions: List<String> =
    listOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.READ_CALENDAR,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.BLUETOOTH_CONNECT,
    )

/**
 * Every runtime permission the launcher asks for through its permissions launcher: the dashboard's, and the one the
 * trip notification needs ([BackgroundRangingController]).
 */
internal val RequestedRuntimePermissions: List<String> = DashboardPermissions + Manifest.permission.POST_NOTIFICATIONS

/**
 * Request the runtime permissions the dashboard surfaces depend on. This is
 * the launcher's only location-request path; [permissionsLauncher]'s callback
 * feeds [SystemPermissionSignals.refreshes] so permission-gated flows re-read
 * once a grant lands.
 *
 * Each permission is requested only if not already granted.
 */
internal fun Context.requestRuntimePermissions(permissionsLauncher: ActivityResultLauncher<Array<String>>) {
    val needed =
        DashboardPermissions.filter { permission ->
            // API 31+ ignores a request that contains FINE without COARSE, so the
            // pair must always travel together for the dialog to appear.
            !isGranted(permission) ||
                (permission == Manifest.permission.ACCESS_COARSE_LOCATION && !hasFineLocationPermission())
        }
    if (needed.isNotEmpty()) permissionsLauncher.launch(needed.toTypedArray())
}
