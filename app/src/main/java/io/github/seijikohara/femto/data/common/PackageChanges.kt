package io.github.seijikohara.femto.data.common

import android.content.pm.LauncherApps
import android.os.UserHandle
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Emit on every package add / remove / change for the current user while collected; the registration lives only
 * while the flow is collected.
 *
 * Collect on a thread with a Looper (Main): [LauncherApps.registerCallback] without a handler delivers to a Handler of
 * the registering thread.
 */
internal fun LauncherApps.packageChanges(): Flow<Unit> =
    callbackFlow {
        val callback =
            object : LauncherApps.Callback() {
                override fun onPackageRemoved(
                    packageName: String?,
                    user: UserHandle?,
                ) {
                    trySend(Unit)
                }

                override fun onPackageAdded(
                    packageName: String?,
                    user: UserHandle?,
                ) {
                    trySend(Unit)
                }

                override fun onPackageChanged(
                    packageName: String?,
                    user: UserHandle?,
                ) {
                    trySend(Unit)
                }

                override fun onPackagesAvailable(
                    packageNames: Array<out String>?,
                    user: UserHandle?,
                    replacing: Boolean,
                ) {
                    trySend(Unit)
                }

                override fun onPackagesUnavailable(
                    packageNames: Array<out String>?,
                    user: UserHandle?,
                    replacing: Boolean,
                ) {
                    trySend(Unit)
                }
            }
        registerCallback(callback)
        awaitClose { unregisterCallback(callback) }
    }
