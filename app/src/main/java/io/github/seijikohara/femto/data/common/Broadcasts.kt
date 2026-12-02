package io.github.seijikohara.femto.data.common

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Emit [read] of the broadcasts matching [filter] while collected, skipping
 * null readings.
 *
 * The first reading is [read] of the sticky intent the registration returns
 * (null when the broadcast is not sticky), so a reader that ignores its intent
 * reads the current state right after it starts listening. [read] runs inside
 * `onReceive`, on the main thread at receipt, so a reading is taken when the
 * broadcast arrives rather than when the collector gets to it. The receiver is
 * registered not exported: the system still delivers its own broadcasts to it,
 * and no other app can send to it.
 */
internal fun <T : Any> Context.broadcastFlow(
    filter: IntentFilter,
    read: (Intent?) -> T?,
): Flow<T> =
    callbackFlow {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    c: Context?,
                    intent: Intent?,
                ) {
                    read(intent)?.let { trySend(it) }
                }
            }
        ContextCompat
            .registerReceiver(this@broadcastFlow, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            .let(read)
            ?.let { trySend(it) }
        awaitClose { this@broadcastFlow.unregisterReceiver(receiver) }
    }
