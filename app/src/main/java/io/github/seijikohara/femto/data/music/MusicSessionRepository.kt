@file:OptIn(ExperimentalCoroutinesApi::class) // flatMapLatest in stateFlow.

package io.github.seijikohara.femto.data.music

import android.content.Context
import android.content.pm.LauncherApps
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.media3.common.Player
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.common.packageChanges
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import androidx.media3.session.MediaController as Media3Controller

private const val TAG = "MusicSessionRepo"

internal class MusicSessionRepository(
    private val context: Context,
    // Remembers the track each session plays, for the card to offer after a
    // restart. The session tests pass one over an in-memory store.
    private val lastPlayed: LastPlayedKeeper = LastPlayedKeeper.of(context),
    // Records what the session watch saw and what the card showed, for the
    // MUSIC diagnostics. The session tests pass a fresh one, as the
    // process-wide trace outlives them.
    private val trace: SessionTraceSink = SessionTrace.processWide,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    // Emits when a package is added, updated or removed, which may change an
    // app's name or icon. The session tests pass their own signal.
    private val packageChanges: Flow<Unit> = checkNotNull(context.getSystemService<LauncherApps>()).packageChanges(),
) {
    private val sessionManager: MediaSessionManager = checkNotNull(context.getSystemService())
    private val audioManager: AudioManager = checkNotNull(context.getSystemService())
    private val componentName = musicListenerComponent(context)

    // Track identities of the sessions, for the trace, so a pass does not read
    // the metadata of every session. Filled by one read per session, marked
    // stale by SessionWatch on a metadata change and on a membership change.
    // Main-thread confined, like the watch that invalidates it and the pass
    // that fills it.
    private val trackCache = TrackIdentityCache<MediaSession.Token>()

    // Whether a failed trace write has been logged: the watch passes on every
    // playback tick, and one line says all a failing trace has to say. Atomic
    // because the session pass writes on Main and the card on Default.
    private val traceFailureLogged = AtomicBoolean(false)

    private val sourceIcons = SourceIcons(context)

    // The sessions' app names as installed, remembered per package (see
    // appLabelsOf). A name is in the device language, which can change
    // while this repository lives on (the Activity is recreated, the
    // ViewModel is kept), so the names resolve again under a new locale list.
    private val appLabels =
        PackageMemo(
            validity = { context.resources.configuration.locales },
            resolve = PackageManagerMediaApps(context)::labelOrNull,
        )

    // media3 controller over the watched primary session's platform token.
    // Shuffle / repeat have no platform-API surface (verified via javap against
    // the API 37 android.jar) and the androidx.media compat layer is deprecated,
    // so media3 is the sanctioned route for their state, capability, and
    // setters. Everything here is Main-thread confined (the session flow and
    // send() both run on Main); `media3Generation` discards async results that
    // land after the watched session changed.
    private var media3Controller: Media3Controller? = null
    private var media3Future: ListenableFuture<Media3Controller>? = null
    private var media3PackageName: String? = null

    // The session the media3 controller is connected to, or connecting for.
    // Set when the connect starts, unlike media3PackageName (set on success),
    // because this one answers "is that session already covered?" for the
    // watch, which must not restart a connect that is still in flight.
    private var media3Token: MediaSession.Token? = null

    // Set when a media3 connect fails. The failure leaves media3Token pointing
    // at the session it was for, so retargetMedia3's "already covered" guard
    // keeps holding and a session that refuses is not re-attempted on every
    // playback tick — each attempt is a fresh asynchronous connect that has to
    // fail or time out on its own. This mark is what lets SessionWatch.rewatch
    // release the stale state on a membership change instead, the cadence the
    // retry ran at before the watch kept one controller per session.
    private var media3ConnectFailed = false
    private var media3Generation = 0

    private fun releaseMedia3() {
        media3Generation++
        media3Controller?.release()
        media3Controller = null
        media3Future?.let { future ->
            runCatching { Media3Controller.releaseFuture(future) }
                .onFailure { Log.w(TAG, "media3 controller not released: ${it.javaClass.simpleName}") }
        }
        media3Future = null
        media3PackageName = null
        media3Token = null
        media3ConnectFailed = false
    }

    /**
     * Asynchronously connect a media3 controller to [controller]'s session and
     * invoke [onChanged] once connected — and again on every shuffle / repeat /
     * capability change — so the session flow re-emits with the fresh state.
     */
    private fun connectMedia3(
        controller: MediaController,
        onChanged: () -> Unit,
    ) {
        releaseMedia3()
        media3Token = controller.sessionToken
        val generation = media3Generation
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val tokenFuture = SessionToken.createSessionToken(context, controller.sessionToken)
        tokenFuture.addListener({
            if (generation != media3Generation) return@addListener
            val token =
                runCatching { tokenFuture.get() }
                    .onFailure {
                        Log.w(TAG, "media3 token failed for ${controller.packageName}", it)
                        media3ConnectFailed = true
                    }.getOrNull() ?: return@addListener
            val controllerFuture = Media3Controller.Builder(context, token).buildAsync()
            media3Future = controllerFuture
            controllerFuture.addListener({
                if (generation != media3Generation) {
                    // A rewatch happened while connecting; this controller belongs
                    // to a session we no longer track — release, don't leak.
                    runCatching { Media3Controller.releaseFuture(controllerFuture) }.onFailure {
                        Log.w(
                            TAG,
                            "media3 controller not released for ${controller.packageName}: ${it.javaClass.simpleName}",
                        )
                    }
                    return@addListener
                }
                val connected =
                    runCatching { controllerFuture.get() }
                        .onFailure {
                            Log.w(TAG, "media3 connect failed for ${controller.packageName}", it)
                            media3ConnectFailed = true
                        }.getOrNull() ?: return@addListener
                media3Controller = connected
                media3Future = null
                media3PackageName = controller.packageName
                connected.addListener(
                    object : Player.Listener {
                        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = onChanged()

                        override fun onRepeatModeChanged(repeatMode: Int) = onChanged()

                        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) = onChanged()
                    },
                )
                onChanged()
            }, mainExecutor)
        }, mainExecutor)
    }

    fun stateFlow(): Flow<MusicCardState> =
        merge(sessionStateFlow(), forgettingAppsOnPackageChange())
            // The package-change watch hears nothing while the card is not collected, and the memos outlive the
            // collection: an app updated while the launcher was away (from a store, or behind another app) would keep
            // its old name and icon. Forgetting here, before the session watch starts, makes its first pass resolve
            // each playing package once more.
            .onStart { forgetApps() }

    /**
     * Forget the app names and icons whenever a package changes, while the card is collected; emit nothing. An update
     * can give an app a name or a decodable icon its earlier version lacked, and the memos would otherwise keep the
     * earlier result for the life of this repository. The session watch is not restarted: the next pass reads the
     * names and icons again. A change made while the card is not collected is covered by [stateFlow], which forgets
     * both memos each time its collection starts.
     *
     * A failure of the watch (the platform rethrows a binder failure of the registration) ends only this flow, logged:
     * in [merge] it would cancel the session watch too, and the dashboard would show the connect prompt to a user who
     * granted access. The card keeps working; a package change no longer clears the memos until the next collection.
     */
    private fun forgettingAppsOnPackageChange(): Flow<Nothing> =
        flow<Nothing> { packageChanges.collect { forgetApps() } }
            // The platform delivers the callback to a Handler of the registering thread, which needs a Looper.
            .flowOn(Dispatchers.Main.immediate)
            .catch { e ->
                if (e is CancellationException) throw e
                Log.w(TAG, "package-change watch failed: ${e.javaClass.simpleName}")
            }

    private fun forgetApps() {
        appLabels.forget()
        sourceIcons.forget()
    }

    private fun sessionStateFlow(): Flow<MusicCardState> =
        permissionFlow()
            // The setting lists every app's listener, so it also changes when
            // another app's access does; only a change of the launcher's own
            // grant may restart the session watch below.
            .distinctUntilChanged()
            // A grant starts a fresh session watch: the platform refuses the
            // enumeration and the listener registration without access, and
            // nothing would repeat them in a watch started before the grant.
            // Without access no session is inspected.
            .flatMapLatest { hasPermission ->
                if (hasPermission) {
                    activeControllersFlow().map { controllers -> controllers.toReading(appLabelsOf(controllers)) }
                } else {
                    flowOf(SessionsReading(hasPermission = false))
                }
            }.flowOn(Dispatchers.Main.immediate)
            // Off Main from here: the last played track's store read and write,
            // its PackageManager lookups, and the icon decode are too heavy for
            // the frame thread. The session logic stays on Main (where
            // MediaController callbacks arrive); the icon resolves on Default,
            // cached per package so it runs at most once per source.
            .withLastPlayed(lastPlayed)
            // What the card finally shows, before the icon joins it.
            .onEach { state -> tracing { trace.recordCard(state.shown()) } }
            .map { it.withSourceIcon() }
            .flowOn(defaultDispatcher)

    /**
     * Forward a transport command to the active media session. The
     * call is a no-op when no session is reachable — typically because
     * the user has not granted the notification-listener permission, in
     * which case the dashboard surfaces a "Connect music player" CTA
     * via [io.github.seijikohara.femto.ui.home.HomeAction.ConnectMusicPlayer].
     */
    fun send(command: MusicCommand) {
        val controller =
            runCatching {
                selectPrimaryController(sessionManager.getActiveSessions(componentName))
            }.onFailure { Log.w(TAG, "dropping $command: active-session query failed", it) }
                .getOrNull() ?: return
        val transport = controller.transportControls
        when (command) {
            MusicCommand.PlayPause -> {
                if (controller.playbackState.isPlaying()) {
                    transport.pause()
                } else {
                    transport.play()
                }
            }

            MusicCommand.SkipNext -> {
                transport.skipToNext()
            }

            MusicCommand.SkipPrevious -> {
                transport.skipToPrevious()
            }

            is MusicCommand.SeekTo -> {
                transport.seekTo(command.positionMs)
            }

            is MusicCommand.SkipToQueueItem -> {
                transport.skipToQueueItem(command.queueItemId)
            }

            MusicCommand.ToggleShuffle -> {
                // Toggle computed from the live controller state, mirroring the
                // PlayPause idiom (read current state at dispatch time). Guard on
                // the package like toNowPlaying does: the media3 controller trails
                // the platform session set, so in the window around a session
                // switch it may still belong to the previous app — better to drop
                // the tap than toggle the wrong session.
                media3Controller
                    ?.takeIf { media3PackageName == controller.packageName }
                    ?.let { it.setShuffleModeEnabled(!it.shuffleModeEnabled) }
            }

            MusicCommand.CycleRepeat -> {
                media3Controller
                    ?.takeIf { media3PackageName == controller.packageName }
                    ?.let { it.setRepeatMode(nextRepeatMode(repeatModeOf(it.repeatMode)).toPlayerMode()) }
            }
        }
    }

    /**
     * Best-effort resume of whatever session last held playback: a synthetic
     * KEYCODE_MEDIA_PLAY press routed through [AudioManager.dispatchMediaKeyEvent],
     * the same path a physical or Bluetooth media button uses. Many media apps
     * register a `MEDIA_BUTTON` receiver precisely so a key press resumes them
     * even while stopped or backgrounded — without the launcher targeting any
     * package by name, unlike [send] (which requires an already
     * playing/paused [MediaController] via [selectPrimaryController] and is a
     * no-op with [MusicCardState.NoActiveSession]). There is no callback
     * confirming a session actually resumed, so the caller (the music card's
     * empty-state Play tap, `HomeAction.PlayDefaultMusic`) also launches the
     * default music app as a visible fallback regardless of this call's outcome.
     */
    fun dispatchPlayMediaKey() = audioManager.dispatchPlayMediaKey()

    /**
     * Emit `true` while the user has enabled the launcher's notification-listener
     * service in Settings, `false` otherwise. We watch the Secure setting via a
     * ContentObserver so the dashboard reacts to a permission grant returning
     * from `Settings → Notification Access` without an app restart.
     */
    private fun permissionFlow(): Flow<Boolean> =
        callbackFlow {
            val observer = context.registerListenerAccessObserver { trySend(hasPermission()) }
            trySend(hasPermission())
            awaitClose { context.contentResolver.unregisterContentObserver(observer) }
        }

    private fun activeControllersFlow(): Flow<List<MediaController>> =
        callbackFlow {
            val watch = SessionWatch { controllers -> trySend(controllers) }
            val sessionsListener =
                MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
                    watch.rewatch(controllers.orEmpty())
                }

            // Listening comes before the enumeration: a session that joined
            // between an enumeration and a later registration would be in
            // neither, and the card would miss it until the session set changed
            // again. The platform posts each change to the looper of the
            // registering thread, Main here, so a change reported once the
            // listener is registered rewatches only after this enumeration, and
            // the latest report wins.
            //
            // The two calls are guarded separately (reenumerate guards its own
            // read): a failed registration must not skip the enumeration, or the
            // card starts with no session, and a throwing enumeration must not
            // fail the subscription, or the listener goes with it and the card
            // sees no session-set change until it is collected again. Both calls
            // are gated on the same notification-listener grant and both throw
            // without it, so keeping them apart only rescues a call that failed
            // for some other reason.
            runCatching { sessionManager.addOnActiveSessionsChangedListener(sessionsListener, componentName) }
                .onFailure { Log.w(TAG, "active-session listener registration failed", it) }
            watch.reenumerate()

            awaitClose {
                watch.stop()
                runCatching { sessionManager.removeOnActiveSessionsChangedListener(sessionsListener) }
                    .onFailure { Log.w(TAG, "active-session listener not removed: ${it.javaClass.simpleName}") }
            }
        }

    /**
     * Keeps a [MediaController.Callback] on every active session and re-emits
     * the watched controllers on each live change.
     *
     * [MediaSessionManager.OnActiveSessionsChangedListener] only fires when the
     * SET of sessions changes, so on its own the flow is a one-shot snapshot:
     * progress, play/pause, and in-session metadata never update. Watching only
     * the selected controller was not enough either: an already-active session
     * whose app already holds the media button starts playing without the
     * platform pushing any session-set change, and while that session is
     * neither playing nor paused [selectPrimaryController] picks nothing to
     * watch at all — so the card sat on stale state until the flow was
     * collected again.
     *
     * Main-thread confined, like the flow that owns it and the media3 state it
     * drives.
     */
    private inner class SessionWatch(
        private val onChanged: (List<MediaController>) -> Unit,
    ) : MediaController.Callback() {
        // Keyed by session token, never by controller identity: getActiveSessions
        // mints a fresh MediaController per session on every call, so identity
        // keys would diff each enumeration as "unregister all, register all".
        private var watched: Map<MediaSession.Token, MediaController> = emptyMap()

        private fun controllers(): List<MediaController> = watched.values.toList()

        /**
         * Re-read the priority-ordered session list and reconcile the watch set
         * against it. A failed enumeration — typically a SecurityException
         * when the notification-listener grant is missing — is logged so a silent "no
         * music" card stays diagnosable, and re-emits the sessions already
         * watched, which on the first pass is the empty list the card reads as
         * "nothing playing".
         */
        fun reenumerate() {
            runCatching { rewatch(sessionManager.getActiveSessions(componentName)) }
                .onFailure {
                    Log.w(TAG, "active-session enumeration failed; keeping the sessions already watched", it)
                    onChanged(controllers())
                }
        }

        /** Reconcile the watch set against a fresh enumeration, then emit. */
        fun rewatch(sessions: List<MediaController>) {
            val update = reconcileWatchSet(watched, sessions) { it.sessionToken }
            update.removed.forEach { gone ->
                runCatching { gone.unregisterCallback(this) }.onFailure {
                    Log.w(TAG, "callback not removed for ${gone.packageName}: ${it.javaClass.simpleName}")
                }
            }
            update.added.forEach { controller ->
                // A refused registration freezes the card on stale metadata
                // while it looks healthy; leave a trail.
                runCatching { controller.registerCallback(this) }
                    .onFailure { Log.w(TAG, "registerCallback failed for ${controller.packageName}", it) }
            }
            watched = update.watched
            // The trace's track identities: a session that left has none to
            // keep, and one that joined has none yet.
            if (update.added.isNotEmpty() || update.removed.isNotEmpty()) trackCache.invalidate()
            // A membership change is the one cadence worth retrying a failed
            // media3 connect at: releasing here clears the token the retarget
            // guard matches on, so the call below attempts the session again.
            // A playback tick reaches this function too (see
            // onPlaybackStateChanged), and it is far too frequent to retry on.
            if (media3ConnectFailed && (update.added.isNotEmpty() || update.removed.isNotEmpty())) {
                releaseMedia3()
            }
            retargetMedia3()
            onChanged(controllers())
        }

        /** Drop every registration and the media3 controller with them. */
        fun stop() {
            watched.values.forEach { controller ->
                runCatching { controller.unregisterCallback(this) }.onFailure {
                    Log.w(TAG, "callback not removed for ${controller.packageName}: ${it.javaClass.simpleName}")
                }
            }
            watched = emptyMap()
            trackCache.invalidate()
            releaseMedia3()
        }

        /**
         * Point the media3 controller at the current primary session. Guarded
         * on the token so a playback tick on the session it already serves does
         * not tear it down and rebuild it asynchronously, which would blink the
         * shuffle / repeat affordances off and back on.
         */
        private fun retargetMedia3() {
            runCatching {
                selectPrimaryController(controllers()).let { primary ->
                    when {
                        primary?.sessionToken == media3Token -> Unit

                        // Shuffle / repeat state only surfaces through the media3
                        // controller; without it the panel's toggles would stay
                        // hidden (capability false) for a capable session.
                        primary != null -> connectMedia3(primary) { onChanged(controllers()) }

                        else -> releaseMedia3()
                    }
                }
                // media3 only carries the shuffle / repeat extras, and this runs
                // on platform callback dispatch as well as from rewatch. A throw
                // here must cost the extras, not more: escaping from the
                // subscription-time path degrades the whole music card for the
                // rest of the subscription epoch (HomeViewModel's catchAsDefault
                // completes the failed source until the next WhileUiSubscribed
                // restart), and escaping from callback dispatch is an uncaught
                // main-thread exception — a crash of the HOME app.
            }.onFailure { Log.w(TAG, "media3 retarget failed", it) }
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            if (state.isPlaying()) {
                // Re-read the priority order whenever a session reports
                // playing. getActiveSessions hands that order out only at call
                // time, and the platform pushes no session-set change when
                // playback starts inside a session it already lists — so
                // without this the launcher keeps ranking by the order of the
                // last enumeration, and a paused session that was first there
                // keeps the card while the one the user just resumed plays on
                // (issue #358).
                reenumerate()
            } else {
                // Anything else re-emits from the controllers already held,
                // rather than paying an enumeration on a callback that fires
                // for every pause, stop, and buffering blip. Which of those
                // controllers is primary can still have moved, which
                // retargetMedia3 follows on its own.
                retargetMedia3()
                onChanged(controllers())
            }
        }

        // Metadata and queue changes move neither the set nor the primary
        // (selection reads playback state alone), so they only re-emit. The
        // callback names no session, so a metadata change makes every cached
        // track identity stale, not one.
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            trackCache.invalidate()
            onChanged(controllers())
        }

        override fun onQueueChanged(queue: MutableList<MediaSession.QueueItem>?) = onChanged(controllers())

        override fun onSessionDestroyed() =
            // The callback names no session, so the only way to learn which one
            // died is to ask again. The platform normally follows with an
            // OnActiveSessionsChangedListener push for the same destroy, which
            // reconciles to the same set and emits once more; paying that twice
            // beats holding a callback registration on a session that is gone.
            reenumerate()
    }

    private fun hasPermission(): Boolean = hasNotificationListenerAccess(context)

    /**
     * Return the installed name of each session's app, keyed by package; null for an app whose name cannot be
     * resolved. The session pass runs on Main, and a PackageManager label read loads the other app's resources, so a
     * package seen for the first time is resolved on the default dispatcher; once every package is known the pass reads
     * the memo without leaving Main.
     */
    private suspend fun appLabelsOf(controllers: List<MediaController>): Map<String, String?> =
        controllers.map { it.packageName }.toSet().let { packages ->
            if (packages.all { it in appLabels }) {
                packages.associateWith(appLabels::valueOrNull)
            } else {
                withContext(defaultDispatcher) { packages.associateWith(appLabels::valueOrNull) }
            }
        }

    /** A session and the playback state read from it in one pass, so no later step of the pass reads it again. */
    private class SessionRead(
        val controller: MediaController,
        val state: PlaybackState?,
    )

    /**
     * Build one pass of the reading, and the trace's record of it, from one read of each session. Only called with
     * notification access: without it the card inspects no session (see [stateFlow]). [labels] names each session's
     * app (see [appLabelsOf]).
     *
     * A pass runs on Main on every playback tick, and [MediaController.getPlaybackState], [MediaController.getMetadata]
     * and [MediaController.getQueue] are binder calls (the packageName and the token are held locally). For N sessions,
     * the first of them the primary and playing, a pass costs:
     * - before the trace: 9 calls, whatever N (the primary's state six times, its metadata twice, its queue once: the
     *   card, the live flag and the playing track each selected the primary again, and each read what it needed);
     * - the trace as first written: 2N + 10 (the same 9, a state and a metadata read of every session, and one more
     *   selection), 16 for three sessions;
     * - now: N + 2 (one state read per session, the primary's metadata, the primary's queue), 5 for three sessions.
     * One more metadata read when the first playing session is not the primary, and one per non-primary session after
     * each invalidation of [trackCache], which a metadata change or a membership change makes.
     */
    private fun List<MediaController>.toReading(labels: Map<String, String?>): SessionsReading {
        val reads = map { SessionRead(it, it.playbackState) }
        val primary = selectPrimarySession(reads) { it.state }
        val primaryMetadata = primary?.controller?.metadata
        return SessionsReading(
            hasPermission = true,
            nowPlaying =
                primary?.let { read ->
                    primaryMetadata?.let { read.toNowPlaying(it, labels[read.controller.packageName]) }
                },
            sessionLive = primary != null,
            playing =
                reads
                    .firstOrNull { it.state.isPlaying() }
                    ?.let { read ->
                        val metadata = if (read === primary) primaryMetadata else read.controller.metadata
                        lastPlayedTrackOrNull(read.controller.packageName, read.state, metadata)
                    },
        ).also { recordInTrace(reads, primary, primaryMetadata) }
    }

    /**
     * Record this pass in the diagnostics trace, from the sessions and the primary pick the reading is built from, so
     * the trace shows what the card's logic saw. The primary's track comes from the metadata the pass read; the other
     * sessions' from [trackCache].
     *
     * A failure costs the snapshot, never the reading: the trace is diagnostics, and the card must not depend on it.
     */
    private fun recordInTrace(
        reads: List<SessionRead>,
        primary: SessionRead?,
        primaryMetadata: MediaMetadata?,
    ) = tracing {
        trace.record(
            sessions =
                reads.map { read ->
                    ObservedSession(
                        sessionKey = read.controller.sessionToken,
                        packageName = read.controller.packageName,
                        state = read.state?.state,
                        track =
                            if (read === primary) {
                                primaryMetadata?.trackIdentity()
                            } else {
                                trackCache.identityOf(read.controller.sessionToken) {
                                    read.controller.metadata?.trackIdentity()
                                }
                            },
                    )
                },
            cardSessionKey = primary?.controller?.sessionToken,
        )
    }

    // Keep a failing trace from costing the card, and from filling the log: it
    // is diagnostics, so the first failure is logged and the rest are not.
    private fun tracing(write: () -> Unit) {
        runCatching(write).onFailure {
            if (traceFailureLogged.compareAndSet(false, true)) {
                Log.w(TAG, "session trace not recorded; further failures are not logged", it)
            }
        }
    }

    // A granted session can briefly expose no metadata (just connected, or a
    // metadata-less stream); the caller degrades that to NoActiveSession
    // upstream rather than render a blank, broken-looking card.
    private fun SessionRead.toNowPlaying(
        metadata: MediaMetadata,
        appLabel: String?,
    ): NowPlaying {
        // The media3 controller trails the platform one (async connect); only
        // trust it for the package it was built for.
        val media3 = media3Controller?.takeIf { media3PackageName == controller.packageName }
        return nowPlayingOf(
            metadata = metadata,
            playbackState = state,
            packageName = controller.packageName,
            fallbackTitle = { context.getString(R.string.music_now_playing) },
            appLabel = appLabel,
            canShuffle = media3?.isCommandAvailable(Player.COMMAND_SET_SHUFFLE_MODE) ?: false,
            canRepeat = media3?.isCommandAvailable(Player.COMMAND_SET_REPEAT_MODE) ?: false,
            shuffleOn = media3?.shuffleModeEnabled ?: false,
            repeatMode = media3?.let { repeatModeOf(it.repeatMode) } ?: RepeatMode.NONE,
            queue =
                upcomingQueue(
                    entries = controller.queueEntries(),
                    activeQueueItemId = state?.activeQueueItemId ?: -1L,
                ),
        )
    }

    private fun MediaController.queueEntries(): List<QueueEntry> =
        runCatching { queue.orEmpty() }
            .onFailure { Log.w(TAG, "queue not read for $packageName: ${it.javaClass.simpleName}") }
            .getOrDefault(emptyList())
            .map { item ->
                QueueEntry(
                    id = item.queueId,
                    title = item.description.title
                        ?.toString()
                        .orEmpty(),
                    subtitle = item.description.subtitle?.toString(),
                )
            }

    // Attach the source-app icon to a Playing or LastPlayed state, leaving the
    // other variants untouched. Runs on Default (see stateFlow) so the icon
    // decode is off Main.
    private fun MusicCardState.withSourceIcon(): MusicCardState =
        when (this) {
            is MusicCardState.Playing -> {
                MusicCardState.Playing(nowPlaying.copy(sourceIcon = sourceIcons.sourceIconOf(nowPlaying.packageName)))
            }

            is MusicCardState.LastPlayed -> {
                copy(appIcon = sourceIcons.sourceIconOf(track.packageName))
            }

            else -> {
                this
            }
        }

    private companion object {
        /**
         * Pick the highest-priority controller that is playing or paused.
         * [MediaSessionManager.getActiveSessions] is priority-ordered, so the
         * first match is the session the user is most likely interacting with.
         */
        private fun selectPrimaryController(controllers: List<MediaController>): MediaController? =
            selectPrimarySession(controllers) { it.playbackState }
    }
}
