package io.github.seijikohara.femto.data.common

import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.Locale

/**
 * Emit [locale] when collected and again whenever a configuration change brings another one; the registration lives
 * only while the flow is collected.
 *
 * The configuration covers the device's language and a language picked for this app alone, where
 * [Intent.ACTION_LOCALE_CHANGED] reports only the first. The platform updates the default locale before it calls back,
 * so [locale] may read it.
 */
internal fun Context.localeFlow(locale: () -> Locale): Flow<Locale> =
    callbackFlow {
        val callbacks =
            object : ComponentCallbacks {
                override fun onConfigurationChanged(newConfig: Configuration) {
                    trySend(locale())
                }

                @Deprecated("Deprecated by the platform, whose interface still asks for it.")
                override fun onLowMemory() = Unit
            }
        registerComponentCallbacks(callbacks)
        trySend(locale())
        awaitClose { unregisterComponentCallbacks(callbacks) }
    }.distinctUntilChanged()
