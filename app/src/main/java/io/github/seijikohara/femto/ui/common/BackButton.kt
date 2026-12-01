package io.github.seijikohara.femto.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.Lucide
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon

/**
 * Render the shared screen-header back arrow: a [FemtoDimens.MinTouchTarget]
 * round icon button that morphs to the Material icon button's default pressed
 * shape on press. [tint] defaults to `onBackground` for headers drawn on the
 * screen background; pass `onSurfaceVariant` inside a surface.
 */
@Composable
internal fun BackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String = stringResource(R.string.settings_back),
    tint: Color = MaterialTheme.colorScheme.onBackground,
) = IconButton(
    onClick = onClick,
    shapes = IconButtonDefaults.shapes(),
    modifier = modifier.size(FemtoDimens.MinTouchTarget),
) {
    FemtoIcon(
        imageVector = Lucide.ArrowLeft,
        contentDescription = description,
        tint = tint,
        modifier = Modifier.size(FemtoDimens.ControlIconSize),
    )
}

/**
 * Render a sheet screen's header: the [BackButton] and the screen [title] beside it. The title takes the width the
 * arrow leaves, so [maxLines] and [overflow] bound it inside that width; by default it wraps like plain text.
 */
@Composable
internal fun ScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    titleGap: Dp = 0.dp,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) = Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(titleGap),
) {
    BackButton(onClick = onBack)
    Text(
        text = title,
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = maxLines,
        overflow = overflow,
        modifier = Modifier.weight(1f),
    )
}
