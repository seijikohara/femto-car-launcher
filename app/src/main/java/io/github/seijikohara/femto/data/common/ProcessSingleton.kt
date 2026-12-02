package io.github.seijikohara.femto.data.common

import android.content.Context

/**
 * One instance of [T] for the life of the process, built by [create] on the first [get]. [create] always receives
 * the application context, so the instance never holds the Activity or Service that happened to call first. A
 * [create] that throws caches nothing: the exception reaches that caller unchanged, and the next [get] tries again.
 */
internal class ProcessSingleton<T : Any>(
    private val create: (Context) -> T,
) {
    // Written once under this holder's monitor; volatile so a read outside the lock sees a fully built instance.
    @Volatile
    private var instance: T? = null

    fun get(context: Context): T =
        instance ?: synchronized(this) { instance ?: create(context.applicationContext).also { instance = it } }
}
