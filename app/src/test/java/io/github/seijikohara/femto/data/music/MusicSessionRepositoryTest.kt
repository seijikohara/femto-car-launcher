package io.github.seijikohara.femto.data.music

import android.app.Application
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import androidx.core.content.getSystemService
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import io.github.seijikohara.femto.testfixtures.FAKE_MUSIC_APP_NAME
import io.github.seijikohara.femto.testfixtures.FAKE_MUSIC_PACKAGE
import io.github.seijikohara.femto.testfixtures.FakeLastPlayedStore
import io.github.seijikohara.femto.testfixtures.ListenerGatedMediaSessionManager
import io.github.seijikohara.femto.testfixtures.SessionJoiningAtRegistrationManager
import io.github.seijikohara.femto.testfixtures.ThrowingSessionTrace
import io.github.seijikohara.femto.testfixtures.addFakeSession
import io.github.seijikohara.femto.testfixtures.fakeLastPlayedKeeper
import io.github.seijikohara.femto.testfixtures.fakeLastPlayedTrack
import io.github.seijikohara.femto.testfixtures.fakeMediaMetadata
import io.github.seijikohara.femto.testfixtures.fakeSessionTrace
import io.github.seijikohara.femto.testfixtures.grantNotificationListenerAccess
import io.github.seijikohara.femto.testfixtures.installFakeApp
import io.github.seijikohara.femto.testfixtures.pushMetadata
import io.github.seijikohara.femto.testfixtures.pushPlaybackState
import io.github.seijikohara.femto.testfixtures.revokeNotificationListenerAccess
import io.github.seijikohara.femto.testfixtures.startPlaying
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowMediaSessionManager
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Drives [MusicSessionRepository] against a real [MediaSessionManager], so the
 * watch policy is exercised where it lives: the call site inside SessionWatch,
 * which decides which sessions carry a callback and when the platform's session
 * priority order is re-read. The pure helpers those decisions rest on are
 * covered on their own in MusicSessionMappingTest.
 *
 * The repository confines its session work to Main and hands the result to
 * its default dispatcher (a test dispatcher on the test's scheduler here),
 * so the test needs a main looper that runs by itself:
 * INSTRUMENTATION_TEST mode gives it one on its own thread, as a device does,
 * and leaves the test thread free to drive the sessions.
 */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
class MusicSessionRepositoryTest {
    private val application: Application = ApplicationProvider.getApplicationContext()
    private val sessionManager: MediaSessionManager = checkNotNull(application.getSystemService())

    // Without the grant the card short-circuits to NeedsPermission and never
    // inspects a session.
    @Before
    fun grantAccess() = grantNotificationListenerAccess(application)

    @Test
    fun `a session the card would not show still reports the moment it starts playing`() =
        runTest {
            // Both sessions are active but stopped, so the display policy picks
            // neither. Watching only the selected session therefore left no
            // callback registered anywhere, and nothing reported the start
            // (issue #358).
            addSession(IDLE_PACKAGE, PlaybackState.STATE_STOPPED)
            val resumed = addSession(RESUMED_PACKAGE, PlaybackState.STATE_STOPPED)

            repository().stateFlow().test {
                assertEquals(MusicCardState.NoActiveSession, awaitItem())

                resumed.startPlaying()

                assertEquals(RESUMED_PACKAGE, playingPackage(awaitItem()))
            }
        }

    @Test
    @Config(shadows = [ListenerGatedMediaSessionManager::class])
    fun `a grant while the card is collected brings up the session already playing`() =
        runTest {
            // The user grants access from a shortcut while the dashboard stays
            // collected, so nothing restarts the collection: the watch started
            // before the grant was refused its enumeration and its listener.
            revokeNotificationListenerAccess(application)
            addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)

            repository().stateFlow().test {
                assertEquals(MusicCardState.NeedsPermission, awaitItem())

                grantNotificationListenerAccess(application)

                assertEquals(PLAYING_PACKAGE, playingPackage(awaitItem()))
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    @Config(shadows = [SessionJoiningAtRegistrationManager::class])
    fun `a session that joins while the card starts listening reaches the card`() =
        runTest {
            // The listener is never told of the session, and nothing else changes later, so only a session read made
            // after the registration can bring it to the card's first state.
            repository().stateFlow().test {
                assertEquals(FAKE_MUSIC_PACKAGE, playingPackage(awaitItem()))
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the card names the playing app by its installed name`() =
        runTest {
            installFakeApp(application, PLAYING_PACKAGE, FAKE_MUSIC_APP_NAME)
            addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)

            repository().stateFlow().test {
                assertEquals(FAKE_MUSIC_APP_NAME, awaitPlaying(PLAYING_PACKAGE).appLabel)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the card has no name for an app whose name cannot be resolved`() =
        runTest {
            // Not installed, as a package the launcher cannot see reads too.
            addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)

            repository().stateFlow().test {
                assertNull(awaitPlaying(PLAYING_PACKAGE).appLabel)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a package change names an app whose name could not be resolved before`() =
        runTest {
            // The app reads as uninstalled when the card first meets it, then an install or update gives it a name.
            val packageChanges = MutableSharedFlow<Unit>()
            val playing = addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)

            repository(packageChanges = packageChanges).stateFlow().test {
                assertNull(awaitPlaying(PLAYING_PACKAGE).appLabel)

                installFakeApp(application, PLAYING_PACKAGE, FAKE_MUSIC_APP_NAME)
                packageChanges.emitToCollector()
                playing.pushPlaybackState(PlaybackState.STATE_PAUSED)

                assertEquals(FAKE_MUSIC_APP_NAME, awaitPaused(PLAYING_PACKAGE).appLabel)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a package change decodes again an icon that could not be decoded before`() =
        runTest {
            val packageChanges = MutableSharedFlow<Unit>()
            val playing = addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)

            repository(packageChanges = packageChanges).stateFlow().test {
                assertNull(awaitPlaying(PLAYING_PACKAGE).sourceIcon)

                // An update ships an icon the PackageManager can hand out.
                shadowOf(application.packageManager).setApplicationIcon(PLAYING_PACKAGE, ColorDrawable(Color.RED))
                packageChanges.emitToCollector()
                playing.pushPlaybackState(PlaybackState.STATE_PAUSED)

                assertNotNull(awaitPaused(PLAYING_PACKAGE).sourceIcon)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a new collection names an app whose name could not be resolved before`() =
        runTest {
            // The app gets its name while the card is not collected (the launcher in the background), so no package
            // change reaches the card: only the return can make it read the name again.
            addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)
            val repository = repository()
            repository.stateFlow().test {
                assertNull(awaitPlaying(PLAYING_PACKAGE).appLabel)
                cancelAndIgnoreRemainingEvents()
            }

            installFakeApp(application, PLAYING_PACKAGE, FAKE_MUSIC_APP_NAME)

            repository.stateFlow().test {
                assertEquals(FAKE_MUSIC_APP_NAME, awaitPlaying(PLAYING_PACKAGE).appLabel)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a new collection decodes again an icon that could not be decoded before`() =
        runTest {
            addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)
            val repository = repository()
            repository.stateFlow().test {
                assertNull(awaitPlaying(PLAYING_PACKAGE).sourceIcon)
                cancelAndIgnoreRemainingEvents()
            }

            // An update made while the card is not collected ships an icon the PackageManager can hand out.
            shadowOf(application.packageManager).setApplicationIcon(PLAYING_PACKAGE, ColorDrawable(Color.RED))

            repository.stateFlow().test {
                assertNotNull(awaitPlaying(PLAYING_PACKAGE).sourceIcon)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a package-change watch that fails leaves the card following the session`() =
        runTest {
            val playing = addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)

            // The registration fails, as one does when the platform rethrows a binder failure. Each await below fails
            // the test on the error a failure that took the card down would end it with.
            repository(packageChanges = flow { error("registration failed") }).stateFlow().test {
                awaitPlaying(PLAYING_PACKAGE)
                playing.pushPlaybackState(PlaybackState.STATE_PAUSED)

                awaitPaused(PLAYING_PACKAGE)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a language change names the playing app in the new language`() =
        runTest {
            installFakeApp(application, PLAYING_PACKAGE, FAKE_MUSIC_APP_NAME)
            val playing = addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)

            repository().stateFlow().test {
                assertEquals(FAKE_MUSIC_APP_NAME, awaitPlaying(PLAYING_PACKAGE).appLabel)

                // The PackageManager names the app in the device language; the reinstall stands in for its name in
                // the new one. No package change is signalled, so only the language can make the card read it again.
                installFakeApp(application, PLAYING_PACKAGE, TRANSLATED_APP_NAME)
                RuntimeEnvironment.setQualifiers("fr")
                playing.pushPlaybackState(PlaybackState.STATE_PAUSED)

                assertEquals(TRANSLATED_APP_NAME, awaitPaused(PLAYING_PACKAGE).appLabel)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a session that names no track is titled with its app's installed name`() =
        runTest {
            installFakeApp(application, PLAYING_PACKAGE, FAKE_MUSIC_APP_NAME)
            sessionManager.addFakeSession(
                application,
                PLAYING_PACKAGE,
                PlaybackState.STATE_PLAYING,
                metadata = fakeMediaMetadata(artist = "A radio station"),
            )

            repository().stateFlow().test {
                assertEquals(FAKE_MUSIC_APP_NAME, awaitPlaying(PLAYING_PACKAGE).title)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a resumed session takes the card from the paused one that outranked it`() =
        runTest {
            // The head-unit case: a paused session sits ahead of a second one in
            // priority order, so it owns the card while that one is idle.
            val paused = addSession(PAUSED_PACKAGE, PlaybackState.STATE_PAUSED)
            val resumed = addSession(RESUMED_PACKAGE, PlaybackState.STATE_STOPPED)

            repository().stateFlow().test {
                assertEquals(PAUSED_PACKAGE, playingPackage(awaitItem()))

                // The user resumes the second session from its own app: the
                // platform re-ranks it first but pushes no session-set change,
                // so the launcher sees nothing except the playback state.
                rerank(resumed, paused)
                resumed.startPlaying()

                assertEquals(RESUMED_PACKAGE, playingPackage(awaitItem()))
            }
        }

    @Test
    fun `a playing session without metadata keeps the remembered track off the card`() =
        runTest {
            // The session plays but publishes nothing to show, so the card has
            // no live track; the remembered one must still stay away from it.
            sessionManager.addFakeSession(application, RESUMED_PACKAGE, PlaybackState.STATE_PLAYING, metadata = null)
            val remembering = fakeLastPlayedKeeper(store = FakeLastPlayedStore(fakeLastPlayedTrack()))

            repository(lastPlayed = remembering).stateFlow().test {
                assertEquals(MusicCardState.NoActiveSession, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the trace lists every session in order and marks the playing one as on the card`() =
        runTest {
            addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)
            addSession(PAUSED_PACKAGE, PlaybackState.STATE_PAUSED)
            val trace = fakeSessionTrace()

            repository(trace).stateFlow().test {
                awaitCard(PLAYING_PACKAGE)

                assertEquals(listOf(PLAYING_PACKAGE to true, PAUSED_PACKAGE to false), latestSessions(trace))
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the trace puts the paused session on the card once the playing one stops`() =
        runTest {
            val playing = addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)
            addSession(PAUSED_PACKAGE, PlaybackState.STATE_PAUSED)
            val trace = fakeSessionTrace()

            repository(trace).stateFlow().test {
                awaitCard(PLAYING_PACKAGE)

                playing.pushPlaybackState(PlaybackState.STATE_STOPPED)
                awaitCard(PAUSED_PACKAGE)

                assertEquals(listOf(PLAYING_PACKAGE to false, PAUSED_PACKAGE to true), latestSessions(trace))
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the card record gives a playing card the number its session's track has`() =
        runTest {
            addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)
            val trace = fakeSessionTrace()

            repository(trace).stateFlow().test {
                awaitCard(PLAYING_PACKAGE)

                assertEquals(
                    trace
                        .snapshots()
                        .last()
                        .sessions
                        .single()
                        .track,
                    trace.cardEntries().last().track,
                )
                assertEquals(CardKind.PLAYING, trace.cardEntries().last().kind)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the card record names the resume offer when no session is live`() =
        runTest {
            addSession(IDLE_PACKAGE, PlaybackState.STATE_STOPPED)
            val remembering = fakeLastPlayedKeeper(store = FakeLastPlayedStore(fakeLastPlayedTrack()))
            val trace = fakeSessionTrace()

            repository(trace, lastPlayed = remembering).stateFlow().test {
                awaitLastPlayed()

                assertEquals(
                    CardKind.RESUME_OFFERED to FAKE_MUSIC_PACKAGE,
                    trace.cardEntries().last().let { it.kind to it.packageName },
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the card record shows nothing for a primary session without metadata`() =
        runTest {
            sessionManager.addFakeSession(application, RESUMED_PACKAGE, PlaybackState.STATE_PLAYING, metadata = null)
            val trace = fakeSessionTrace()

            repository(trace).stateFlow().test {
                assertEquals(MusicCardState.NoActiveSession, awaitItem())

                assertEquals(CardKind.NOTHING_PLAYING, trace.cardEntries().last().kind)
                // The watch still selected that session, which the snapshot keeps apart from what the card shows.
                assertEquals(1, trace.snapshots().last().cardSession)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a metadata change of a session that is not primary reaches the trace`() =
        runTest {
            addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)
            val paused = addSession(PAUSED_PACKAGE, PlaybackState.STATE_PAUSED)
            val trace = fakeSessionTrace()

            repository(trace).stateFlow().test {
                awaitCard(PLAYING_PACKAGE)
                val before = pausedTrack(trace)

                // The trace holds this session's track from a cache, so the change has to invalidate it. Other
                // re-emissions may arrive first; a pass that missed the change would never move the number.
                paused.pushMetadata(fakeMediaMetadata(title = "A different track"))
                while (pausedTrack(trace) == before) awaitItem()

                assertNotEquals(before, pausedTrack(trace))
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the card still arrives when every trace write fails`() =
        runTest {
            addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)
            val trace = ThrowingSessionTrace()

            repository(trace).stateFlow().test {
                awaitCard(PLAYING_PACKAGE)

                assertTrue(trace.writes > 0, "the trace was never written")
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a failing trace is logged once, however many passes fail`() =
        runTest {
            val playing = addSession(PLAYING_PACKAGE, PlaybackState.STATE_PLAYING)
            val trace = ThrowingSessionTrace()

            repository(trace).stateFlow().test {
                awaitCard(PLAYING_PACKAGE)
                playing.pushPlaybackState(PlaybackState.STATE_PAUSED)
                awaitItem()
                playing.pushPlaybackState(PlaybackState.STATE_PLAYING)
                awaitItem()

                assertTrue(trace.writes >= 4, "too few failed writes to tell once from always: ${trace.writes}")
                assertEquals(1, ShadowLog.getLogsForTag("MusicSessionRepo").count { it.msg.startsWith(TRACE_FAILURE) })
                cancelAndIgnoreRemainingEvents()
            }
        }

    // The last played track is kept in memory here: these tests are about
    // which session reaches the card, and a remembered track would carry over
    // from one test to the next through the real store. Each test gets a trace
    // of its own for the same reason: the process-wide one outlives the test.
    private fun TestScope.repository(
        trace: SessionTraceSink = fakeSessionTrace(),
        lastPlayed: LastPlayedKeeper = fakeLastPlayedKeeper(),
        packageChanges: Flow<Unit> = emptyFlow(),
    ) = MusicSessionRepository(
        application,
        lastPlayed,
        trace,
        defaultDispatcher = StandardTestDispatcher(testScheduler),
        packageChanges = packageChanges,
    )

    // Signal a package change once the card listens for it: a shared flow drops an emission nobody collects yet.
    private suspend fun MutableSharedFlow<Unit>.emitToCollector() {
        subscriptionCount.first { it > 0 }
        emit(Unit)
    }

    // Skip the emissions before the card shows [packageName]: the session watch
    // re-emits on callbacks this test does not drive, such as a media3 connect.
    private tailrec suspend fun ReceiveTurbine<MusicCardState>.awaitCard(packageName: String): Unit =
        if (playingPackage(awaitItem()) == packageName) Unit else awaitCard(packageName)

    // The track the card shows once it shows [packageName], skipping as awaitCard does.
    private tailrec suspend fun ReceiveTurbine<MusicCardState>.awaitPlaying(packageName: String): NowPlaying =
        (awaitItem() as? MusicCardState.Playing)?.nowPlaying?.takeIf { it.packageName == packageName }
            ?: awaitPlaying(packageName)

    // The track the card shows once it shows [packageName] paused, skipping the emissions from before the pause.
    private tailrec suspend fun ReceiveTurbine<MusicCardState>.awaitPaused(packageName: String): NowPlaying =
        (awaitItem() as? MusicCardState.Playing)?.nowPlaying?.takeIf { it.packageName == packageName && !it.isPlaying }
            ?: awaitPaused(packageName)

    // The latest snapshot's sessions in order, each with whether it is the one
    // on the card.
    private fun latestSessions(trace: SessionTrace): List<Pair<String, Boolean>> =
        trace.snapshots().last().let { snapshot ->
            snapshot.sessions.map { it.packageName to (it.session == snapshot.cardSession) }
        }

    // Skip the emissions before the card offers the remembered track.
    private tailrec suspend fun ReceiveTurbine<MusicCardState>.awaitLastPlayed(): Unit =
        if (awaitItem() is MusicCardState.LastPlayed) Unit else awaitLastPlayed()

    // The track number of the paused session in the latest snapshot.
    private fun pausedTrack(trace: SessionTrace): Int? =
        trace
            .snapshots()
            .last()
            .sessions
            .single { it.packageName == PAUSED_PACKAGE }
            .track

    private fun playingPackage(state: MusicCardState): String? =
        (state as? MusicCardState.Playing)?.nowPlaying?.packageName

    // Every session here publishes the same track (toNowPlaying degrades a
    // session with no metadata to NoActiveSession): these tests are about which
    // session reaches the card, not about what it renders.
    private fun addSession(
        packageName: String,
        state: Int,
    ): MediaController = sessionManager.addFakeSession(application, packageName, state)

    /**
     * Re-rank the active sessions without telling anyone. Adding a controller
     * normally pushes an OnActiveSessionsChanged to every listener, which would
     * hand the launcher the new order for free; resetting first drops the
     * controllers and the listeners together, and silently, so the repository
     * keeps the order it last enumerated.
     */
    private fun rerank(vararg sessions: MediaController) {
        ShadowMediaSessionManager.reset()
        sessions.forEach { shadowOf(sessionManager).addController(it) }
    }

    private companion object {
        const val TRACE_FAILURE = "session trace not recorded"
        const val IDLE_PACKAGE = "com.example.idle"
        const val PAUSED_PACKAGE = "com.example.paused"
        const val PLAYING_PACKAGE = "com.example.playing"
        const val RESUMED_PACKAGE = "com.example.resumed"
        const val TRANSLATED_APP_NAME = "Musique"
    }
}
