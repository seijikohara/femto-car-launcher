package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.ui.locale.LtrLayout
import io.github.seijikohara.femto.ui.theme.FemtoDimens

private val SeekTrackHeight = 6.dp

/**
 * Draggable playback progress for the Now Playing panel, keeping the music
 * card's thin-track aesthetic rather than adopting the M3 Slider. Display-only
 * when [canSeek] is false (session lacks ACTION_SEEK_TO): same bar, no thumb,
 * no gestures — the capability gate hides affordances instead of disabling
 * them. While dragging, the local scrub position overrides the live
 * interpolation and the elapsed label previews the target; the seek command
 * dispatches once, on release (or on a plain tap). The same gesture surface
 * carries `progressSemantics` plus a `SetProgress` accessibility action, both
 * mapped through the same [seekTargetMs] the gestures use, so an accessibility
 * service can read the current position and drive a seek without a pointer.
 * Left to right in every layout direction ([LtrLayout]), so the fill, the
 * thumb and the gesture mapping ([fractionAt] counts from the left) agree.
 */
@Composable
internal fun PlaybackSeekBar(
    timeline: PlaybackTimeline,
    canSeek: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val livePosition by rememberInterpolatedPositionMs(timeline)
    val durationMs = timeline.durationMs
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    // A track auto-advancing mid-scrub restarts the pointerInput and cancels the
    // gesture without onDragEnd/onDragCancel; drop the stale scrub so the bar
    // resumes tracking the live position instead of freezing.
    LaunchedEffect(durationMs) { dragFraction = null }
    val fraction = dragFraction ?: playbackFraction(livePosition, durationMs)
    val shownMs = dragFraction?.let { seekTargetMs(it, durationMs) } ?: livePosition
    val seekLabel = stringResource(R.string.music_seek)
    val gestureModifier =
        if (canSeek) {
            Modifier
                .progressSemantics(fraction)
                .semantics {
                    contentDescription = seekLabel
                    // Mirrors the tap/drag handlers below: seekTargetMs is the same
                    // fraction-to-millis mapping, and durationMs > 0L is the same
                    // "is there anything to seek within" guard the shown fraction
                    // uses above, so an accessibility service gets the identical
                    // seek behavior a touch gesture would produce.
                    setProgress(label = seekLabel) { targetFraction ->
                        if (durationMs > 0L) {
                            onSeek(seekTargetMs(targetFraction, durationMs))
                            true
                        } else {
                            false
                        }
                    }
                }.pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        onSeek(seekTargetMs(fractionAt(offset.x), durationMs))
                    }
                }.pointerInput(durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragFraction = fractionAt(offset.x)
                        },
                        onHorizontalDrag = { change, _ ->
                            dragFraction = fractionAt(change.position.x)
                            change.consume()
                        },
                        onDragEnd = {
                            dragFraction?.let { onSeek(seekTargetMs(it, durationMs)) }
                            dragFraction = null
                        },
                        onDragCancel = { dragFraction = null },
                    )
                }
        } else {
            Modifier
        }
    LtrLayout {
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PlaybackTimeLabel(shownMs)
            // The gesture surface is a full MinTouchTarget tall; the 6 dp visual
            // track centres inside it so the automotive tap floor holds without a
            // visually heavy bar.
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(FemtoDimens.MinTouchTarget)
                        .then(gestureModifier),
                contentAlignment = Alignment.CenterStart,
            ) {
                ThinProgressTrack(
                    fraction = fraction,
                    height = SeekTrackHeight,
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                    fillColor = MaterialTheme.colorScheme.primary,
                )
                if (canSeek) {
                    Box(
                        modifier = Modifier.fillMaxWidth(fraction),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }
            PlaybackTimeLabel(durationMs)
        }
    }
}

/** Map a drag fraction to the target playback position, clamped into the track. */
internal fun seekTargetMs(
    fraction: Float,
    durationMs: Long,
): Long = (fraction.coerceIn(0f, 1f) * durationMs.coerceAtLeast(0L)).toLong()
