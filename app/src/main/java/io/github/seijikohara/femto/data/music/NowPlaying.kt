package io.github.seijikohara.femto.data.music

import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

internal data class NowPlaying(
    val title: String,
    val artist: String?,
    val album: String?,
    val albumArt: ImageBitmap?,
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val packageName: String,
    val playbackSpeed: Float = 1f,
    /**
     * `SystemClock.elapsedRealtime()` basis captured from
     * [android.media.session.PlaybackState.getLastPositionUpdateTime]. The UI
     * interpolates the live position by adding the elapsed wall-clock time since
     * this basis (scaled by [playbackSpeed]) to [positionMs] while playing.
     */
    val positionUpdateTimeMs: Long = 0L,
    /**
     * The source app's launcher icon, resolved from [packageName]; null when it
     * cannot be resolved (uninstalled / restricted). The card shows it top-right
     * as a tap-to-open affordance.
     */
    val sourceIcon: ImageBitmap? = null,
    /** True when the session advertises ACTION_SEEK_TO; gates drag-to-seek. */
    val canSeek: Boolean = false,
    /** True when the media3 controller reports COMMAND_SET_SHUFFLE_MODE available. */
    val canShuffle: Boolean = false,
    /** True when the media3 controller reports COMMAND_SET_REPEAT_MODE available. */
    val canRepeat: Boolean = false,
    /** True when the session advertises ACTION_SKIP_TO_QUEUE_ITEM. */
    val canSkipToQueueItem: Boolean = false,
    /** Current shuffle toggle, read via the media3 controller (no platform getter exists). */
    val shuffleOn: Boolean = false,
    /** Current repeat mode, read via the media3 controller (no platform getter exists). */
    val repeatMode: RepeatMode = RepeatMode.NONE,
    /** Upcoming tracks after the active queue item, capped at [QUEUE_UPCOMING_LIMIT]. */
    val queue: List<QueueEntry> = emptyList(),
)

/**
 * Track identity for change-driven animation (the art dissolve and the
 * metadata cross-fade). Keys on the track fields, never the NowPlaying
 * instance, because the session re-wraps a fresh value on every playback tick.
 */
internal val NowPlaying.trackKey: String get() = "$packageName $title $album"

/**
 * Map a media-session package name to a human-readable source label, or null for
 * an app it does not recognise; callers then show `R.string.music_now_playing`.
 * This is the SSOT shared by the repository (title fallback for blank-title
 * sessions) and the music card eyebrow, so the two never drift apart.
 */
internal fun sourceLabel(packageName: String): String? =
    when {
        packageName.contains("spotify", ignoreCase = true) -> "Spotify"
        packageName.contains("apple", ignoreCase = true) -> "Apple Music"
        packageName.contains("youtube", ignoreCase = true) -> "YouTube Music"
        packageName.contains("amazon", ignoreCase = true) -> "Amazon Music"
        else -> null
    }

/**
 * Return the title the card shows for this metadata: METADATA_KEY_TITLE if not blank, else METADATA_KEY_DISPLAY_TITLE
 * if not blank, else null (the card then falls back to the source label). The one home of the rule, shared by the card
 * and the session trace, so both name the same track.
 */
internal fun MediaMetadata.cardTitleOrNull(): String? =
    getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
        ?: getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.takeIf { it.isNotBlank() }

/**
 * Map one session's extracted fields to the card's [NowPlaying]. Operates on
 * plain values so the fallback branches are unit-testable without a
 * [MediaController]; [fallbackTitle] runs only when both metadata titles are
 * blank. The lookup behind it is cheap: [sourceLabel] is a pure package-name
 * match and the generic name a string resource, with no PackageManager query.
 * [canShuffle], [canRepeat], [shuffleOn], [repeatMode], and [queue] pass
 * through: shuffle/repeat state and capability arrive as plain values from the
 * media3 controller, which has no platform getter.
 */
internal fun nowPlayingOf(
    metadata: MediaMetadata,
    playbackState: PlaybackState?,
    packageName: String,
    fallbackTitle: () -> String,
    canShuffle: Boolean = false,
    canRepeat: Boolean = false,
    shuffleOn: Boolean = false,
    repeatMode: RepeatMode = RepeatMode.NONE,
    queue: List<QueueEntry> = emptyList(),
): NowPlaying =
    (playbackState?.actions ?: 0L).let { actions ->
        NowPlaying(
            // METADATA_KEY_TITLE is empty for many podcast / radio / stream
            // sessions; fall back to the display title and finally the source
            // label so the 23sp title line is never blank.
            title = metadata.cardTitleOrNull() ?: fallbackTitle(),
            artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST),
            album = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM),
            // Prefer METADATA_KEY_ART — the full-size artwork some apps publish
            // beside the album thumb — so the expanded panel gets the sharpest
            // bitmap available; the small card scales it down regardless.
            albumArt =
                (
                    metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
                        ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                )?.asImageBitmap(),
            // sourceIcon is resolved downstream off Main (see stateFlow).
            // A paused controller renders with isPlaying=false (Play icon,
            // resumable), but stays on screen via selectPrimaryController.
            isPlaying = playbackState.isPlaying(),
            positionMs = playbackState?.position ?: 0L,
            durationMs = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION),
            packageName = packageName,
            playbackSpeed = playbackState?.playbackSpeed ?: 1f,
            positionUpdateTimeMs = playbackState?.lastPositionUpdateTime ?: 0L,
            canSeek = (actions and PlaybackState.ACTION_SEEK_TO) != 0L,
            // Shuffle / repeat capability is a media3-controller fact (command
            // availability), not an action bit — supplied by the repository once
            // the async controller connects; false until then.
            canShuffle = canShuffle,
            canRepeat = canRepeat,
            canSkipToQueueItem = (actions and PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM) != 0L,
            shuffleOn = shuffleOn,
            repeatMode = repeatMode,
            queue = queue,
        )
    }
