package io.github.seijikohara.femto.data.common

import android.content.ActivityNotFoundException

/**
 * Run [start], an activity start, and return whether it started. The two failures a HOME launcher must survive end
 * in false after [log] has recorded them: [ActivityNotFoundException] (no app takes the target, or a stale tile after
 * an uninstall) and [SecurityException] (a non-exported or permission-guarded activity, common on head units). Either
 * would otherwise crash the launcher's process, which runs the home screen. Any other exception propagates.
 */
internal inline fun survivingActivityStart(
    log: (RuntimeException) -> Unit,
    start: () -> Unit,
): Boolean =
    try {
        start()
        true
    } catch (e: ActivityNotFoundException) {
        log(e)
        false
    } catch (e: SecurityException) {
        log(e)
        false
    }
