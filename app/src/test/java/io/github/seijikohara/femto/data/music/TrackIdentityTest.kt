package io.github.seijikohara.femto.data.music

import io.github.seijikohara.femto.testfixtures.FAKE_MUSIC_PACKAGE
import io.github.seijikohara.femto.testfixtures.FAKE_TRACK_TITLE
import io.github.seijikohara.femto.testfixtures.fakeLastPlayedState
import io.github.seijikohara.femto.testfixtures.fakeLastPlayedTrack
import io.github.seijikohara.femto.testfixtures.fakeMediaMetadata
import io.github.seijikohara.femto.testfixtures.fakeNowPlaying
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The track identity a session's metadata, the card and the remembered track each yield, which must agree. */
@RunWith(RobolectricTestRunner::class)
class TrackIdentityTest {
    @Test
    fun `a blank artist reads as none, as the remembered track's does`() {
        assertNull(fakeMediaMetadata(title = FAKE_TRACK_TITLE, artist = " ").trackIdentity().artist)
    }

    @Test
    fun `the card's title rule and the identity's agree`() {
        // Each shape with the title both must name: the title key when it is not
        // blank, else the display title when it is not blank, else none.
        val shapes =
            listOf(
                Triple("title only", fakeMediaMetadata(title = FAKE_TRACK_TITLE), FAKE_TRACK_TITLE),
                Triple(
                    "title and display title",
                    fakeMediaMetadata(title = FAKE_TRACK_TITLE, displayTitle = "Other"),
                    FAKE_TRACK_TITLE,
                ),
                Triple("blank title, display title", fakeMediaMetadata(title = "  ", displayTitle = "Shown"), "Shown"),
                Triple("both blank", fakeMediaMetadata(title = "", displayTitle = " "), null),
                Triple("neither", fakeMediaMetadata(), null),
            )

        assertEquals(
            shapes.map { (shape, _, title) -> Triple(shape, title, title) },
            shapes.map { (shape, metadata, _) ->
                Triple(shape, metadata.trackIdentity().title, metadata.cardTitleOrNull())
            },
        )
    }

    @Test
    fun `a playing card shows the track of its title and artist`() {
        val nowPlaying = fakeNowPlaying()

        assertEquals(
            ShownCard(CardKind.PLAYING, FAKE_MUSIC_PACKAGE, trackIdentityOf(nowPlaying.title, nowPlaying.artist)),
            MusicCardState.Playing(nowPlaying).shown(),
        )
    }

    @Test
    fun `a resume offer shows the remembered track of its title and artist`() {
        val track = fakeLastPlayedTrack()

        assertEquals(
            ShownCard(CardKind.RESUME_OFFERED, FAKE_MUSIC_PACKAGE, trackIdentityOf(track.title, track.artist)),
            fakeLastPlayedState(track).shown(),
        )
    }

    @Test
    fun `a card with no track and the permission prompt show no app and no track`() {
        assertEquals(
            listOf(ShownCard(CardKind.NOTHING_PLAYING), ShownCard(CardKind.NO_ACCESS)),
            listOf(MusicCardState.NoActiveSession.shown(), MusicCardState.NeedsPermission.shown()),
        )
    }
}
