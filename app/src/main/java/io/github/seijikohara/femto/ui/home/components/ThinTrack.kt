package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.unit.Dp

/**
 * The thin track of the project's scrubbers (the seek bar and the flyover scrubber), drawn straight into the caller's
 * gesture box: the full-width track and the [fraction] filled over it, both [height] tall with round ends. No wrapper:
 * the caller's box aligns the two, and the seek bar adds its thumb beside them.
 */
@Composable
internal fun BoxScope.ThinProgressTrack(
    fraction: Float,
    height: Dp,
    trackColor: Color,
    fillColor: Color,
) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(CircleShape)
                .background(trackColor),
    )
    Box(
        modifier =
            Modifier
                .fillMaxWidth(fraction)
                .height(height)
                .clip(CircleShape)
                .background(fillColor),
    )
}

/** Return the share of this gesture surface's width left of [x], clamped to 0..1. */
internal fun PointerInputScope.fractionAt(x: Float): Float = (x / size.width).coerceIn(0f, 1f)
