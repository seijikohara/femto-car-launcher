package io.github.seijikohara.femto

import androidx.activity.ComponentActivity
import io.github.seijikohara.femto.data.common.isGranted
import io.github.seijikohara.femto.data.system.SystemPermissionSignals

/**
 * Report a change in which of [permissions] are granted between two [check]s: [onChange] runs once for a check that
 * finds another granted set than the check before it, and [isGranted] reads one grant.
 *
 * A runtime permission has no observer to watch (see `SystemPermissionSignals`), and a grant the user makes in the
 * system Settings app reaches the launcher through no result callback, so [GrantWatchingActivity] checks when the user
 * comes back to it. The whole set is compared, not a count: a revocation kills the process, but a check must never read one grant and one
 * revocation as no change.
 */
internal class GrantedSetWatch(
    private val permissions: List<String>,
    private val isGranted: (String) -> Boolean,
    private val onChange: () -> Unit,
) {
    // The granted set the last check found. Null before the first check, which
    // only records the set: the flows that start with the Activity read the
    // grants themselves.
    private var seen: Set<String>? = null

    fun check() {
        val granted = permissions.filterTo(mutableSetOf(), isGranted)
        if (seen != null && granted != seen) onChange()
        seen = granted
    }
}

/**
 * An Activity that emits [SystemPermissionSignals.refreshes] when it finds a change in which of
 * [RequestedRuntimePermissions] are granted, for a grant the user made in the system Settings app. `MainActivity`
 * extends it; the hooks live here so a test can drive them without the dashboard.
 */
abstract class GrantWatchingActivity : ComponentActivity() {
    private val grantWatch =
        GrantedSetWatch(RequestedRuntimePermissions, isGranted = { isGranted(it) }) {
            SystemPermissionSignals.refreshes.tryEmit(Unit)
        }

    // The user comes back from the system Settings app in one of two ways. In
    // full screen, Settings covers the launcher and stops it, so the return
    // starts it again. In split screen, the launcher stays started beside
    // Settings, so a tap back into its pane brings no onStart; the pane becomes
    // the top resumed activity again instead. Dialogs and popups, including the
    // launcher's own sheets, do not change the top resumed activity, unlike
    // window focus. Each check is a few checkSelfPermission calls, so the start
    // stays lean.
    override fun onStart() {
        super.onStart()
        grantWatch.check()
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (isTopResumedActivity) grantWatch.check()
    }
}
