package io.github.seijikohara.femto.ui.drawer.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.apps.AppEntry
import io.github.seijikohara.femto.ui.theme.tileLabel

// The Recent row and the pinned dock share one column grid, so their tiles
// share one icon-to-label gap and their rows one vertical padding.
private val AppIconLabelGap = 4.dp
internal val TileRowVerticalPadding = 8.dp

/**
 * An app's own icon, untinted, at [size]; the label is its content
 * description.
 */
@Composable
internal fun AppIcon(
    entry: AppEntry,
    size: Dp,
    modifier: Modifier = Modifier,
) = Icon(
    painter = BitmapPainter(entry.icon.asImageBitmap()),
    contentDescription = entry.label,
    tint = Color.Unspecified,
    modifier = modifier.size(size),
)

/**
 * The Recent row's and the pinned dock's tile body: the [AppIcon] over a
 * single-line label. [modifier] carries the tile's width, height and gestures.
 */
@Composable
internal fun AppIconLabel(
    entry: AppEntry,
    iconSize: Dp,
    modifier: Modifier = Modifier,
) = Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    AppIcon(entry = entry, size = iconSize)
    Spacer(Modifier.height(AppIconLabelGap))
    // Same deterministic line box as the grid tiles (see tileLabel), so every
    // tile row measures identically across scripts and fallbacks.
    Text(
        text = entry.label,
        style = MaterialTheme.typography.tileLabel(),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}
