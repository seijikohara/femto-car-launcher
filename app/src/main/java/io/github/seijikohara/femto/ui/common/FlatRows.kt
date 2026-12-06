package io.github.seijikohara.femto.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon

// The flat SettingRow's inset from its container's edge. Internal, so that
// content a screen draws beside the flat rows (the saved-regions storage line)
// lines up with the rows' text.
internal val SettingRowHorizontalInset = 20.dp
internal val SettingRowVerticalInset = 12.dp

// A sub-group label, separating related rows under a section heading: muted
// (onSurfaceVariant vs the section's primary) so it reads as a child cluster
// rather than a new section. [inset] aligns it with the text of the rows below
// it — the flat SettingRow's by default, the segment's inside a SettingsGroup.
@Composable
internal fun SettingsSubheader(
    title: String,
    modifier: Modifier = Modifier,
    inset: Dp = SettingRowHorizontalInset,
) = Text(
    text = title,
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier.padding(start = inset, top = 14.dp, bottom = 2.dp),
)

// The flat row scaffold for the screens outside the settings groups (the saved
// regions): a tap target ≥ MinTouchTarget with a title, optional summary, and a
// trailing slot. The caller supplies the interaction (clickable / toggleable)
// through [modifier] so each row keeps the right accessibility role.
@Composable
internal fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    // Announce summary changes to accessibility services (for a status line that
    // updates in place, e.g. a download's progress/outcome).
    summaryLiveRegion: Boolean = false,
    trailing: @Composable () -> Unit = {},
) = Row(
    modifier =
        modifier
            .fillMaxWidth()
            .heightIn(min = FemtoDimens.MinTouchTarget)
            .padding(horizontal = SettingRowHorizontalInset, vertical = SettingRowVerticalInset),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
) {
    Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (summary != null) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    if (summaryLiveRegion) {
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    } else {
                        Modifier
                    },
            )
        }
    }
    trailing()
}

@Composable
internal fun TrailingIcon(
    imageVector: ImageVector,
    modifier: Modifier = Modifier,
) = FemtoIcon(
    imageVector = imageVector,
    contentDescription = null,
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier.size(FemtoDimens.InlineIconSize),
)

// A row's trailing action that is an icon alone (the delete of a saved region or
// a routing tile): a round MinTouchTarget tap target around an icon sized and
// tinted like TrailingIcon, so the Saved map regions and Routing data sheets
// keep the same button.
@Composable
internal fun SettingRowIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = Box(
    modifier =
        modifier
            .size(FemtoDimens.MinTouchTarget)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) {
    FemtoIcon(
        imageVector = icon,
        contentDescription = description,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(FemtoDimens.InlineIconSize),
    )
}
