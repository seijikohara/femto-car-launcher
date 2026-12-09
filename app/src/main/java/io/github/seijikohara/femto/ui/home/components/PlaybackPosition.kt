package io.github.seijikohara.femto.ui.home.components

import android.os.SystemClock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import io.github.seijikohara.femto.data.music.NowPlaying
import io.github.seijikohara.femto.ui.locale.formatWithAsciiDigits
import io.github.seijikohara.femto.ui.theme.progressCaption
import kotlinx.coroutines.delay

/**
 * The session's playback basis, the five values the progress UIs read together: the reported position, the track
 * duration, the `SystemClock.elapsedRealtime()` time of that report, whether the track plays, and its speed.
 */
internal data class PlaybackTimeline(
    val positionMs: Long,
    val durationMs: Long,
    val positionUpdateTimeMs: Long,
    val isPlaying: Boolean,
    val playbackSpeed: Float,
) {
    companion object {
        /** No track: held at zero, with no duration. */
        val Idle = PlaybackTimeline(0L, 0L, 0L, false, 1f)
    }
}

/** The playback basis of this session. */
internal val NowPlaying.timeline: PlaybackTimeline
    get() = PlaybackTimeline(positionMs, durationMs, positionUpdateTimeMs, isPlaying, playbackSpeed)

/**
 * Interpolate the live playback position from the PlaybackState basis while
 * playing, so progress UIs advance smoothly between session callbacks. Held
 * at the reported position when paused. Shared by the music card's progress bar and
 * the Now Playing panel's seek bar.
 */
@Composable
internal fun rememberInterpolatedPositionMs(timeline: PlaybackTimeline): State<Long> =
    produceState(
        initialValue = timeline.positionMs.coerceIn(0L, timeline.durationMs.coerceAtLeast(0L)),
        timeline,
    ) {
        val maxMs = timeline.durationMs.coerceAtLeast(0L)
        // Hold the reported position when paused, or when the session gives no
        // valid update-time basis (a 0 basis would interpolate from boot and
        // snap the bar to the end).
        if (!timeline.isPlaying || timeline.positionUpdateTimeMs <= 0L) {
            value = timeline.positionMs.coerceIn(0L, maxMs)
            return@produceState
        }
        while (true) {
            val elapsed = SystemClock.elapsedRealtime() - timeline.positionUpdateTimeMs
            value = (timeline.positionMs + (elapsed * timeline.playbackSpeed)).toLong().coerceIn(0L, maxMs)
            delay(500L)
        }
    }

/** Return how far [positionMs] is through [durationMs], clamped to 0..1; 0 when the duration is unknown. */
internal fun playbackFraction(
    positionMs: Long,
    durationMs: Long,
): Float = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

/** Format milliseconds as m:ss for progress labels. */
internal fun formatMillis(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".formatWithAsciiDigits(minutes, seconds)
}

/** The elapsed or total time beside a progress line, as m:ss. */
@Composable
internal fun PlaybackTimeLabel(
    ms: Long,
    modifier: Modifier = Modifier,
) = Text(
    text = formatMillis(ms),
    style = MaterialTheme.typography.progressCaption(),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = 1,
    modifier = modifier,
)
