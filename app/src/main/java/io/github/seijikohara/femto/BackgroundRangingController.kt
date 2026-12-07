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
 *
 * The notification grant is asked for at most once per process ([askLatch]),
 * when the setting is on, location is granted and the notification grant is
 * missing; turning the setting off re-arms one ask for the next opt-in. The
 * latch outlives the Activity because the location grant lands on a fresh one:
 * the launcher asks for location only in onCreate, and a rotation recreates it.
 */
internal class BackgroundRangingController(
    private val activity: ComponentActivity,
    private val permissionsLauncher: ActivityResultLauncher<Array<String>>,
    // The persisted opt-in. A function, so the location pipeline is built once
    // the Activity starts rather than in onCreate; tests pass their own flow.
    private val enabledFlow: () -> Flow<Boolean> = { LocationGraph.get(activity).backgroundRangingEnabled },
    // Whether this process has asked already; tests pass their own.
    private val askLatch: NotificationAskLatch = NotificationAskLatch.processWide,
) {
    /**
     * Start or stop the background-ranging foreground service to track the
     * persisted opt-in toggle. The collection runs only in the STARTED state, so
     * the service is always *started* from the foreground (Android forbids a
     * background foreground-service start); when the launcher backgrounds the
     * collection pauses without stopping a running service, which is the point —
     * the trip keeps accruing behind a navigation app. Returning to the
     * foreground re-asserts the toggle, restarting tracking after any
     * out-of-process stop.
     */
    fun observeBackgroundRanging() {
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                enabledFlow().collect { enabled ->
                    // A location-typed foreground service throws on Android 14+ if
                    // started without a location grant, so gate on it. The toggle
                    // then takes effect on the next foreground once the user grants
                    // location, rather than crashing the launcher here.
                    if (enabled && activity.hasLocationPermission()) {
                        ensurePostNotificationsPermission()
                        startBackgroundRanging()
                    } else if (!enabled) {
                        askLatch.rearm()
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
    // only shows once granted. Asked once per process, not at every start and
    // return. A cold start may ask once more while the grant is still missing;
    // after a second denial Android itself answers without the dialog.
    // POST_NOTIFICATIONS is a runtime grant at the minSdk-33 floor, so no
    // SDK_INT guard is needed.
    private fun ensurePostNotificationsPermission() {
        if (!activity.hasPostNotificationsPermission() && askLatch.claim()) {
            permissionsLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }
}

/**
 * Whether the trip notification grant has been asked for: [claim] answers true once, then false until [rearm]. Main
 * thread only. [processWide] is the launcher's one instance, so the answer outlives each Activity.
 */
internal class NotificationAskLatch {
    private var asked = false

    /** Return true, and count the ask as made, unless one was made since the last [rearm]. */
    fun claim(): Boolean = !asked.also { asked = true }

    /** Allow one more ask: the user turned the setting off, so a later turn on is a fresh opt-in. */
    fun rearm() {
        asked = false
    }

    companion object {
        val processWide = NotificationAskLatch()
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
