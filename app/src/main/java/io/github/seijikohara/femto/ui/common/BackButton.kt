package io.github.seijikohara.femto.ui.common

import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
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
