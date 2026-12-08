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
 * ongoing notification needs. [notificationLauncher] is the Activity's own
 * launcher for that ask, registered before the Activity starts, as the platform
 * requires; its result goes to [onNotificationAskResult].
 *
 * The notification grant is asked for at most once per process ([askLatch]),
 * when the setting is on, location is granted and the notification grant is
 * missing. Turning the setting off re-arms one ask for the next opt-in, and so
 * does an ask that never reached the user ([onNotificationAskResult]). The
 * latch outlives the Activity because the location grant lands on a fresh one:
 * the launcher asks for location only in onCreate, and a rotation recreates it.
 *
 * Android shows one permission request at a time and answers a second one with
 * an empty result, without a dialog. The ask therefore waits while
 * [dashboardRequestInFlight], and re-runs on [SystemPermissionSignals.refreshes],
 * which the dashboard result emits: a location grant made in the startup dialog
 * leads to the ask as soon as that dialog closes.
 */
internal class BackgroundRangingController(
    private val activity: ComponentActivity,
    private val notificationLauncher: ActivityResultLauncher<Array<String>>,
    // Whether the startup request for the dashboard permissions still waits for
    // its result (see requestRuntimePermissions).
    private val dashboardRequestInFlight: () -> Boolean,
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
     * out-of-process stop. A permission result re-asserts it too, so a grant
     * made in a dialog takes effect without a foreground return.
     */
    fun observeBackgroundRanging() {
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                SystemPermissionSignals.rerunOnGrant(enabledFlow).collect { enabled ->
                    // A location-typed foreground service throws on Android 14+ if
                    // started without a location grant, so gate on it. The toggle
                    // then takes effect at the next foreground return or permission
                    // refresh after the user grants location, rather than crashing
                    // the launcher here.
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
    // return; turning the setting off, or an ask that never reached the user,
    // re-arms it. A cold start may ask once more while the grant is still missing;
    // after a second denial Android itself answers without the dialog.
    // POST_NOTIFICATIONS is a runtime grant at the minSdk-33 floor, so no
    // SDK_INT guard is needed. The latch is claimed last, so an ask that waits
    // for the dashboard request does not spend it.
    private fun ensurePostNotificationsPermission() {
        if (!activity.hasPostNotificationsPermission() && !dashboardRequestInFlight() && askLatch.claim()) {
            notificationLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }
}

/**
 * Handle the result of the notification ask. An empty result is Android's answer to a request made while another one
 * was showing, or to one interrupted: no dialog reached the user, so re-arm [askLatch] for the next trigger. Emit no
 * refresh then, because the refresh would ask again at once and loop. Any other result is a grant or denial the user
 * made, which permission-gated flows re-read.
 */
internal fun onNotificationAskResult(
    grants: Map<String, Boolean>,
    askLatch: NotificationAskLatch = NotificationAskLatch.processWide,
) {
    if (grants.isEmpty()) askLatch.rearm() else SystemPermissionSignals.refreshes.tryEmit(Unit)
}

/**
 * Whether the trip notification grant has been asked for: [claim] answers true once, then false until [rearm]. Main
 * thread only. [processWide] is the launcher's one instance, so the answer outlives each Activity.
 */
internal class NotificationAskLatch {
    private var asked = false

    /** Return true, and count the ask as made, unless one was made since the last [rearm]. */
    fun claim(): Boolean = !asked.also { asked = true }

    /**
     * Allow one more ask: the user turned the setting off, so a later turn on is a fresh opt-in, or the last ask never
     * reached the user (an empty result, see [onNotificationAskResult]).
     */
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
 * Every runtime permission the launcher asks for: the dashboard's, through its startup request, and the one the trip
 * notification needs, through [BackgroundRangingController]'s own launcher.
 */
internal val RequestedRuntimePermissions: List<String> = DashboardPermissions + Manifest.permission.POST_NOTIFICATIONS

/**
 * Request the runtime permissions the dashboard surfaces depend on. This is
 * the launcher's only location-request path; [permissionsLauncher]'s callback
 * feeds [SystemPermissionSignals.refreshes] so permission-gated flows re-read
 * once a grant lands.
 *
 * Each permission is requested only if not already granted. [onLaunch] runs
 * just before a request launches, so the caller can mark the request in flight
 * before any result can land.
 */
internal fun Context.requestRuntimePermissions(
    permissionsLauncher: ActivityResultLauncher<Array<String>>,
    onLaunch: () -> Unit,
) {
    val needed =
        DashboardPermissions.filter { permission ->
            // API 31+ ignores a request that contains FINE without COARSE, so the
            // pair must always travel together for the dialog to appear.
            !isGranted(permission) ||
                (permission == Manifest.permission.ACCESS_COARSE_LOCATION && !hasFineLocationPermission())
        }
    if (needed.isNotEmpty()) {
        onLaunch()
        permissionsLauncher.launch(needed.toTypedArray())
    }
}
