package io.github.seijikohara.femto.ui.destination.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPin
import com.composables.icons.lucide.Route
import com.composables.icons.lucide.Search
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.ui.destination.DestinationAction
import io.github.seijikohara.femto.ui.destination.DestinationUiState
import io.github.seijikohara.femto.ui.destination.coordinateLabel
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.drawerBody
import io.github.seijikohara.femto.ui.theme.eyebrow

// A point picked with a long press on the map, or received from another app, in
// place of the text entry: its name if it came with one, its coordinates, Open
// in maps app (the point's `geo:` hand-off, naming the pin) with Show route under
// it, and the way to keep it or to go back to the search. Nothing here types, so
// only saving waits for a stop, as every save does.
@Composable
internal fun PickedPointEntry(
    point: PlaceTarget.Point,
    uiState: DestinationUiState,
    onAction: (DestinationAction) -> Unit,
    onNavigate: (target: PlaceTarget, label: String) -> Unit,
    onRoute: (PlaceTarget) -> Unit,
    modifier: Modifier = Modifier,
) = Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
) {
    Text(
        text = stringResource(R.string.destination_picked_point).uppercase(),
        style = MaterialTheme.typography.eyebrow(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
    ) {
        FemtoIcon(
            imageVector = Lucide.MapPin,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(FemtoDimens.InlineIconSize),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = uiState.pickedLabel.ifEmpty { point.coordinateLabel() },
                style = MaterialTheme.typography.drawerBody(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            // A named point keeps its coordinates in view, so the driver can tell where the name points. They sit
            // under the name inside the row, as a saved place's detail does: a line of their own below the row would
            // push the last row of actions past the bottom of the panel on the head-unit geometry.
            if (uiState.pickedLabel.isNotEmpty()) {
                Text(
                    text = point.coordinateLabel(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    if (!uiState.handOffAvailable) {
        Text(
            text = stringResource(R.string.destination_no_handler),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    // One action to a row, as in the search entry.
    Button(
        onClick = { onNavigate(point, uiState.pickedLabel) },
        enabled = uiState.handOffAvailable,
        modifier = Modifier.fillMaxWidth().heightIn(min = FemtoDimens.MinTouchTarget),
    ) {
        ButtonLabel(icon = Lucide.ExternalLink, text = stringResource(R.string.destination_navigate))
    }
    if (uiState.canRoute(point)) {
        FilledTonalButton(
            onClick = { onRoute(point) },
            modifier = Modifier.fillMaxWidth().heightIn(min = FemtoDimens.MinTouchTarget),
        ) {
            ButtonLabel(icon = Lucide.Route, text = stringResource(R.string.destination_route))
        }
        RouteConditionChips(conditions = uiState.conditions, onAction = onAction)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
    ) {
        FilledTonalButton(
            onClick = { onAction(DestinationAction.SavePickedPoint) },
            enabled = uiState.typingAllowed,
            modifier = Modifier.weight(1f).heightIn(min = FemtoDimens.MinTouchTarget),
        ) {
            Text(text = stringResource(R.string.destination_save_point))
        }
        FilledTonalButton(
            onClick = { onAction(DestinationAction.ClearPickedPoint) },
            modifier = Modifier.weight(1f).heightIn(min = FemtoDimens.MinTouchTarget),
        ) {
            ButtonLabel(icon = Lucide.Search, text = stringResource(R.string.destination_search_instead))
        }
    }
}
