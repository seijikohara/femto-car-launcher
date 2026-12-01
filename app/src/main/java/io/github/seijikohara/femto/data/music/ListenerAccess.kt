package io.github.seijikohara.femto.data.music

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.app.NotificationManagerCompat

/**
 * The Secure setting listing every enabled notification-listener component,
 * which is where [NotificationManagerCompat.getEnabledListenerPackages] reads
 * the grant from. `internal` because the session tests grant it by writing the
 * same setting, and the name has to be the one place it is spelled.
 */
internal const val ENABLED_NOTIFICATION_LISTENERS = "enabled_notification_listeners"

/**
 * Return whether the user has enabled the launcher's notification listener, the grant every media-session read and
 * control rests on. Shared by the card's session watch and the resume attempt's.
 */
internal fun hasNotificationListenerAccess(context: Context): Boolean =
    context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

/**
 * Press and release KEYCODE_MEDIA_PLAY through [AudioManager.dispatchMediaKeyEvent], the path a physical or Bluetooth
 * media button takes, so the session that last held playback (or the app whose media button receiver the platform
 * remembers) resumes. Shared by the empty card's Play tap and the resume attempt's second step.
 */
internal fun AudioManager.dispatchPlayMediaKey() {
    val eventTime = SystemClock.uptimeMillis()
    listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { action ->
        dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, action, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
    }
}
