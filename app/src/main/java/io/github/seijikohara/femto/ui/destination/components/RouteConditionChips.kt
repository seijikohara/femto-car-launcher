package io.github.seijikohara.femto.ui.destination.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Lucide
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.routing.RouteConditions
import io.github.seijikohara.femto.ui.destination.DestinationAction
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.theme.PreviewTextStress

// The roads the next route avoids, as two chips under the route action. A tap
// types nothing, so the chips work in every motion state, as a saved place
// does; the choice is kept for later routes and their reroutes.
@Composable
internal fun RouteConditionChips(
    conditions: RouteConditions,
    onAction: (DestinationAction) -> Unit,
    modifier: Modifier = Modifier,
) = Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
) {
    ConditionChip(
        label = stringResource(R.string.destination_avoid_motorways),
        selected = conditions.avoidMotorways,
        onClick = { onAction(DestinationAction.SetAvoidMotorways(!conditions.avoidMotorways)) },
        modifier = Modifier.weight(1f),
    )
    ConditionChip(
        label = stringResource(R.string.destination_avoid_tolls),
        selected = conditions.avoidTolls,
        onClick = { onAction(DestinationAction.SetAvoidTolls(!conditions.avoidTolls)) },
        modifier = Modifier.weight(1f),
    )
}

@Composable
private fun ConditionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = FilterChip(
    selected = selected,
    onClick = onClick,
    label = { Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    // The chip's own height is below the automotive tap floor (AGENTS.md#automotive-overrides).
    modifier = modifier.heightIn(min = FemtoDimens.MinTouchTarget),
    leadingIcon =
        if (selected) {
            { FemtoIcon(imageVector = Lucide.Check, contentDescription = null) }
        } else {
            null
        },
)

@PreviewLightDark
@PreviewTextStress
@Composable
private fun RouteConditionChipsPreview() {
    FemtoTheme {
        // One chip on, one off: both states side by side.
        RouteConditionChips(conditions = RouteConditions(avoidTolls = true), onAction = {})
    }
}
