package io.github.seijikohara.femto.ui.home.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import io.github.seijikohara.femto.ui.theme.eyebrow

// The metric key is the dimmest text tier (the mockup's `.speed-overlay .k { opacity: 0.62 }`), so the value beside
// it reads first. One constant behind every key, so the speed overlay, the trip HUD and the weather panel cannot drift
// apart.
private const val DIM_KEY_ALPHA = 0.62f

/**
 * Return the colour of a dashboard metric key: `onSurfaceVariant` at [DIM_KEY_ALPHA]. For a key that cannot use
 * [DimKeyLabel] (one drawn on a canvas, or one with its own alignment).
 */
@Composable
internal fun dimKeyColor(): Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DIM_KEY_ALPHA)

/**
 * Show a dashboard metric key — the small uppercase label over a value in the speed overlay, the trip HUD's stats and
 * the weather panel's tiles: the [eyebrow] style in [dimKeyColor] on one line. [overflow] defaults to `Text`'s own
 * clip; a key in a cell that can narrow passes [TextOverflow.Ellipsis].
 */
@Composable
internal fun DimKeyLabel(
    text: String,
    modifier: Modifier = Modifier,
    overflow: TextOverflow = TextOverflow.Clip,
) = Text(
    text = text,
    style = MaterialTheme.typography.eyebrow(),
    color = dimKeyColor(),
    maxLines = 1,
    overflow = overflow,
    modifier = modifier,
)
