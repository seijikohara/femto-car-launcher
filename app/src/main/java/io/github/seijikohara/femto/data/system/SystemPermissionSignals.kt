@file:OptIn(ExperimentalCoroutinesApi::class) // flatMapLatest in rerunOnGrant.

package io.github.seijikohara.femto.data.system

import io.github.seijikohara.femto.data.music.MusicSessionRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart

/**
 * Process-wide nudge for permission-gated flows.
 *
 * A dangerous runtime permission (e.g. `BLUETOOTH_CONNECT`) has no
 * ContentObserver to watch, unlike the notification-listener setting that
 * [MusicSessionRepository] observes. The in-app permission dialog keeps the
 * activity merely PAUSED (not STOPPED), so a grant does not restart the
 * permission-gated collectors. This lightweight signal lets `MainActivity`
 * re-trigger a re-read once a permission result lands, without waiting for a
 * domain broadcast or an app restart.
 */
internal object SystemPermissionSignals {
    // Emitted when a runtime permission result lands so permission-gated flows
    // can re-read without waiting for a domain event or an app restart.
    val refreshes: MutableSharedFlow<Unit> = MutableSharedFlow(extraBufferCapacity = 1)

    /**
     * Run [block] at once and again on each [refreshes] signal, cancelling the
     * previous run first.
     *
     * For a flow that registers a callback or an observer only while its
     * permission is held: a flow that skipped its registration at first
     * collection would otherwise stay unregistered after an in-app grant, since
     * the activity is only PAUSED and its collectors keep running. Each re-run
     * re-checks the permission and registers when it is now granted.
     */
    fun <T> rerunOnGrant(block: () -> Flow<T>): Flow<T> =
        refreshes
            .onStart { emit(Unit) }
            .flatMapLatest { block() }
}
