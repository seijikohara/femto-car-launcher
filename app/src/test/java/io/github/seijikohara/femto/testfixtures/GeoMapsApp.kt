package io.github.seijikohara.femto.testfixtures

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import org.robolectric.Shadows.shadowOf

/**
 * Install another app's activity that takes `geo:` views, as a maps app
 * declares it, into Robolectric's package manager, and return its component.
 * The launcher's own `geo:` entrance never counts as a handler, so a hand-off
 * test needs this app for there to be anything to start.
 */
internal fun Context.installGeoMapsApp(): ComponentName {
    val maps = ComponentName("com.example.maps", "com.example.maps.MapActivity")
    shadowOf(packageManager).run {
        addActivityIfNotPresent(maps)
        addIntentFilterForActivity(
            maps,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("geo")
            },
        )
    }
    return maps
}
