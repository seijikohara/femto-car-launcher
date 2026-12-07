package io.github.seijikohara.femto

/**
 * Report a change in which of [permissions] are granted between two [check]s: [onChange] runs once for a check that
 * finds another granted set than the check before it, and [isGranted] reads one grant.
 *
 * A runtime permission has no observer to watch (see `SystemPermissionSignals`), and a grant the user makes in the
 * system Settings app reaches the launcher through no result callback, so `MainActivity` checks at each start. The
 * whole set is compared, not a count: a revocation kills the process, but a check must never read one grant and one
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
