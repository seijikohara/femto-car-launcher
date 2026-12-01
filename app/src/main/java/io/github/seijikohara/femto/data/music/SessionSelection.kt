package io.github.seijikohara.femto.data.music

import android.media.session.MediaController
import android.media.session.PlaybackState

/**
 * Return `true` when the state is PLAYING or PAUSED. A paused session is
 * still resumable and must stay on the card, so the plain [PlaybackState.isActive]
 * check (which excludes STATE_PAUSED) is not enough here.
 */
internal fun PlaybackState?.isPlayingOrPaused(): Boolean =
    this != null && (isActive() || state == PlaybackState.STATE_PAUSED)

/**
 * Return `true` when the state is PLAYING. The other half of the pair the card
 * reasons in, beside [isPlayingOrPaused]: this one answers "is playback running
 * right now", which decides the transport toggle, the Play / Pause affordance,
 * and whether a session push is worth re-reading the session priority order for.
 */
internal fun PlaybackState?.isPlaying(): Boolean = this?.state == PlaybackState.STATE_PLAYING

/**
 * Pick the first session whose playback state is playing or paused; the caller
 * passes sessions in priority order. Generic over the session type so the
 * selection policy is unit-testable with plain value holders instead of
 * [MediaController] instances, which cannot be constructed in JVM tests.
 */
internal fun <T> selectPrimarySession(
    sessions: List<T>,
    playbackStateOf: (T) -> PlaybackState?,
): T? = sessions.firstOrNull { playbackStateOf(it).isPlayingOrPaused() }

/**
 * The outcome of [reconcileWatchSet]: the sessions to keep watching, in
 * enumeration order, plus the registrations to add and drop to get there.
 */
internal data class WatchSetUpdate<K, T>(
    val watched: Map<K, T>,
    val added: List<T>,
    val removed: List<T>,
)

/**
 * Reconcile the watched sessions against a fresh enumeration, keyed by [keyOf]
 * instead of by instance identity: the platform mints a new [MediaController]
 * per session on every enumeration, so an identity-keyed diff reports the whole
 * set as replaced each pass. A session that survives keeps the instance that
 * already carries its callback registration.
 *
 * Every enumerated session is watched, not only the one the display policy
 * selects: [selectPrimarySession] skips sessions that are neither playing nor
 * paused, and one of those starting playback is exactly the change the card has
 * to notice.
 *
 * Generic over the session type so the policy is unit-testable with plain value
 * holders instead of [MediaController] instances, which cannot be constructed
 * in JVM tests.
 */
internal fun <K, T> reconcileWatchSet(
    watched: Map<K, T>,
    sessions: List<T>,
    keyOf: (T) -> K,
): WatchSetUpdate<K, T> =
    sessions.associateBy(keyOf).let { enumerated ->
        WatchSetUpdate(
            watched = enumerated.mapValues { (key, session) -> watched[key] ?: session },
            added = enumerated.filterKeys { it !in watched }.values.toList(),
            removed = watched.filterKeys { it !in enumerated }.values.toList(),
        )
    }
