package io.github.seijikohara.femto.testfixtures

import androidx.compose.ui.graphics.ImageBitmap
import io.github.seijikohara.femto.data.music.NowPlaying
import io.github.seijikohara.femto.data.music.QueueEntry
import io.github.seijikohara.femto.data.music.RepeatMode

/** The fixture track every music fixture plays (see [fakeNowPlaying]). */
internal const val FAKE_TRACK_TITLE = "Headlights"
internal const val FAKE_TRACK_ARTIST = "The Static Drive"
internal const val FAKE_TRACK_ALBUM = "Late Shift"

/** The package of the fictional music app the music fixtures play from. */
internal const val FAKE_MUSIC_PACKAGE = "com.example.music"

/**
 * Fictional track and a neutral package: the fixture appears in public imagery
 * (goldens, the docs site, the screenshot catalog), so it names no real artist,
 * work or vendor. [appLabel] defaults to none, so the card's eyebrow reads the
 * generic "Now playing" the goldens were recorded with.
 */
internal fun fakeNowPlaying(
    title: String = FAKE_TRACK_TITLE,
    artist: String? = FAKE_TRACK_ARTIST,
    album: String? = FAKE_TRACK_ALBUM,
    isPlaying: Boolean = true,
    positionMs: Long = 92_000L,
    durationMs: Long = 281_000L,
    packageName: String = FAKE_MUSIC_PACKAGE,
    appLabel: String? = null,
    sourceIcon: ImageBitmap? = null,
    canSeek: Boolean = false,
    canShuffle: Boolean = false,
    canRepeat: Boolean = false,
    canSkipToQueueItem: Boolean = false,
    shuffleOn: Boolean = false,
    repeatMode: RepeatMode = RepeatMode.NONE,
    queue: List<QueueEntry> = emptyList(),
): NowPlaying =
    NowPlaying(
        title = title,
        artist = artist,
        album = album,
        albumArt = null,
        isPlaying = isPlaying,
        positionMs = positionMs,
        durationMs = durationMs,
        packageName = packageName,
        appLabel = appLabel,
        sourceIcon = sourceIcon,
        canSeek = canSeek,
        canShuffle = canShuffle,
        canRepeat = canRepeat,
        canSkipToQueueItem = canSkipToQueueItem,
        shuffleOn = shuffleOn,
        repeatMode = repeatMode,
        queue = queue,
    )

/**
 * A track whose title, artist and album each outrun the column they land in, on
 * the compact card and in the full-screen player alike. The fixture for the
 * scroll-vs-ellipsis gate: with the default [fakeNowPlaying] strings nothing
 * overflows, so both branches would render identically and prove nothing.
 */
internal fun fakeOverflowingNowPlaying(): NowPlaying =
    fakeNowPlaying(
        title = "The Song With An Extremely Long Title That Overflows",
        artist = "A Very Long Featured Artist Collaboration",
        album = "An Album Title That Runs Well Past The Card Edge",
    )
