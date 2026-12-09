package io.github.seijikohara.femto.data.music

import android.app.Application
import android.content.ComponentName
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import androidx.core.content.getSystemService
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import io.github.seijikohara.femto.testfixtures.FAKE_MUSIC_PACKAGE
import io.github.seijikohara.femto.testfixtures.FakeMediaApps
import io.github.seijikohara.femto.testfixtures.addFakeSession
import io.github.seijikohara.femto.testfixtures.grantNotificationListenerAccess
import io.github.seijikohara.femto.testfixtures.pushPlaybackState
import io.github.seijikohara.femto.testfixtures.revokeNotificationListenerAccess
import io.github.seijikohara.femto.testfixtures.startPlaying
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowMediaController
import org.robolectric.shadows.ShadowMediaSessionManager
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * The production port's session watch against a real [MediaSessionManager]: what the resume chain counts as success
 * comes from here, so it must read the remembered app's progress from its own sessions only, see another app start
 * playing, hear a state change inside a session, and stop once notification access goes. Looper mode as in
 * MusicSessionRepositoryTest: the watch runs on Main.
 */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
class PlatformResumePortTest {
    private val application: Application = ApplicationProvider.getApplicationContext()
    private val sessionManager: MediaSessionManager = checkNotNull(application.getSystemService())
    private val port = PlatformResumePort(application, FakeMediaApps())

    @Before
    fun grantAccess() = grantNotificationListenerAccess(application)

    @Test
    fun `another app's playing session is not the remembered app's progress`() =
        runTest {
            sessionManager.addFakeSession(application, OTHER_PACKAGE, PlaybackState.STATE_PLAYING)
            sessionManager.addFakeSession(application, FAKE_MUSIC_PACKAGE, PlaybackState.STATE_STOPPED)

            port.sessions(FAKE_MUSIC_PACKAGE).test {
                assertEquals(ResumeWatch(target = SessionPlayback.IDLE, otherPlaying = true), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the remembered app's session is heard starting to play`() =
        runTest {
            val session = sessionManager.addFakeSession(application, FAKE_MUSIC_PACKAGE, PlaybackState.STATE_STOPPED)

            port.sessions(FAKE_MUSIC_PACKAGE).test {
                assertEquals(ResumeWatch(), awaitItem())
                session.pushPlaybackState(PlaybackState.STATE_BUFFERING)
                assertEquals(ResumeWatch(target = SessionPlayback.BUFFERING), awaitItem())
                session.startPlaying()
                assertEquals(ResumeWatch(target = SessionPlayback.PLAYING), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `another app starting to play inside its session is heard`() =
        runTest {
            val other = sessionManager.addFakeSession(application, OTHER_PACKAGE, PlaybackState.STATE_PAUSED)

            port.sessions(FAKE_MUSIC_PACKAGE).test {
                assertEquals(ResumeWatch(), awaitItem())
                other.startPlaying()
                assertEquals(ResumeWatch(otherPlaying = true), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    // Covers the session joining only. In this test a state change pushed later inside that session is not heard
    // (the callback registration on it does not take here), so that path has no case.
    @Test
    fun `a session the app starts after the watch began is heard as it joins`() =
        runTest {
            port.sessions(FAKE_MUSIC_PACKAGE).test {
                assertEquals(ResumeWatch(), awaitItem())
                sessionManager.addFakeSession(application, FAKE_MUSIC_PACKAGE, PlaybackState.STATE_PLAYING)
                assertEquals(ResumeWatch(target = SessionPlayback.PLAYING), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    @Config(shadows = [SessionJoiningAtRegistrationManager::class])
    fun `a session that joins while the watch starts listening is heard`() =
        runTest {
            port.sessions(FAKE_MUSIC_PACKAGE).test {
                assertEquals(ResumeWatch(target = SessionPlayback.PLAYING), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `revoking notification access ends the watch`() =
        runTest {
            port.sessions(FAKE_MUSIC_PACKAGE).test {
                assertEquals(ResumeWatch(), awaitItem())
                revokeNotificationListenerAccess(application)
                assertIs<SecurityException>(awaitError())
            }
        }

    @Test
    @Config(shadows = [RefusingCallbackShadowMediaController::class])
    fun `a session that refuses the callback still counts and the watch goes on`() =
        runTest {
            sessionManager.addFakeSession(application, FAKE_MUSIC_PACKAGE, PlaybackState.STATE_PLAYING)

            port.sessions(FAKE_MUSIC_PACKAGE).test {
                assertEquals(ResumeWatch(target = SessionPlayback.PLAYING), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    private companion object {
        const val OTHER_PACKAGE = "com.example.other"
    }
}

/** A session that throws on every callback registration, as a session whose binder has died can. */
@Implements(MediaController::class)
internal class RefusingCallbackShadowMediaController : ShadowMediaController() {
    @Implementation
    override fun registerCallback(
        callback: MediaController.Callback,
        handler: Handler?,
    ): Unit = throw IllegalStateException("callback refused")
}

/**
 * A session manager where the remembered app's session joins, already playing, just before the listener registration
 * takes effect: the moment a session started by another process can fall into while the watch sets itself up. The
 * listener is not told about that session, so only a session read made after the registration sees it.
 */
@Implements(MediaSessionManager::class)
internal class SessionJoiningAtRegistrationManager : ShadowMediaSessionManager() {
    @Implementation
    override fun addOnActiveSessionsChangedListener(
        listener: MediaSessionManager.OnActiveSessionsChangedListener,
        notificationListener: ComponentName?,
    ) {
        val application = RuntimeEnvironment.getApplication()
        checkNotNull(application.getSystemService<MediaSessionManager>())
            .addFakeSession(application, FAKE_MUSIC_PACKAGE, PlaybackState.STATE_PLAYING)
        super.addOnActiveSessionsChangedListener(listener, notificationListener)
    }
}
