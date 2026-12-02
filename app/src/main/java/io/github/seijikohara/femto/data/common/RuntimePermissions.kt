package io.github.seijikohara.femto.data.common

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

/**
 * Cross-domain checks for the runtime-grant permissions the launcher requests,
 * plus the one special access it needs ([hasInstallUnknownAppsAccess]).
 *
 * These sit in `data/common` (not any single domain) because music, system, and
 * diagnostics all consult them; the location-specific fine/coarse checks stay in
 * `data/location`. Each helper returns `true` when the permission is already
 * granted (or auto-granted on the current API level), `false` otherwise. Callers
 * that need to *prompt* should use `ActivityResultContracts.RequestPermission()`
 * and consult these helpers before invoking the underlying API.
 */
internal fun Context.hasReadCalendarPermission(): Boolean = isGranted(Manifest.permission.READ_CALENDAR)

/**
 * `READ_PHONE_STATE` gates the cellular `SignalStrength` read. It is a runtime
 * grant on every supported API level; without it the dock's cellular
 * indicator degrades to the binary connected/disconnected icon.
 */
internal fun Context.hasReadPhoneStatePermission(): Boolean = isGranted(Manifest.permission.READ_PHONE_STATE)

/**
 * `RECORD_AUDIO` gates the in-launcher voice assistant's microphone capture
 * and the music card's output-mix Visualizer (which never touches the mic but
 * sits behind the same permission by platform contract). It is a runtime
 * grant on every supported API level; when withheld the assistant sheet falls
 * back to the system-intent delegation rows and the spectrum renders flat.
 */
internal fun Context.hasRecordAudioPermission(): Boolean = isGranted(Manifest.permission.RECORD_AUDIO)

/**
 * `BLUETOOTH_CONNECT` is a runtime grant on Android 12+ (API 31); the app's
 * minSdk is 33, so it is always a runtime grant and never auto-granted.
 */
internal fun Context.hasBluetoothConnectPermission(): Boolean = isGranted(Manifest.permission.BLUETOOTH_CONNECT)

/**
 * `POST_NOTIFICATIONS` is a runtime grant at the minSdk-33 floor; without it
 * the platform drops the trip and update notifications.
 */
internal fun Context.hasPostNotificationsPermission(): Boolean = isGranted(Manifest.permission.POST_NOTIFICATIONS)

/**
 * Return whether [permission] is granted. Every `has…Permission()` helper,
 * here and in `data/location`, goes through it so the platform call has one
 * home. Android Lint's `MissingPermission` does not follow this wrapper, so a
 * call that needs the guard in the same method keeps its inline
 * `ContextCompat.checkSelfPermission`.
 */
internal fun Context.isGranted(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/**
 * The "Install unknown apps" access the in-app updater installs with. Unlike
 * the grants above, this is special access, not a runtime permission: the user
 * turns it on in this app's system settings screen. Without it, the platform
 * stops an install at a dialog of its own. This is the one place the check
 * lives: both the Settings install step and the diagnostics call it.
 */
internal fun Context.hasInstallUnknownAppsAccess(): Boolean = packageManager.canRequestPackageInstalls()
