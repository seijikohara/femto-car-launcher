package io.github.seijikohara.femto.ui.destination.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.Route
import com.composables.icons.lucide.Search
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.voice.VoiceState
import io.github.seijikohara.femto.ui.common.PanelIconButton
import io.github.seijikohara.femto.ui.destination.DESTINATION_QUERY_TEST_TAG
import io.github.seijikohara.femto.ui.destination.DestinationAction
import io.github.seijikohara.femto.ui.destination.DestinationUiState
import io.github.seijikohara.femto.ui.destination.LastFix
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.drawerBody

// The query field with its mic, the motion or voice line, Open in maps app
// (with Show route under it where text can be routed to), and the two save
// buttons.
@Composable
internal fun DestinationEntry(
    uiState: DestinationUiState,
    lastFix: LastFix?,
    currentAddress: String,
    onAction: (DestinationAction) -> Unit,
    onMicTap: () -> Unit,
    onNavigate: (target: PlaceTarget, label: String) -> Unit,
    onRoute: (PlaceTarget) -> Unit,
    modifier: Modifier = Modifier,
) = Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
) {
    val query = uiState.query.trim()
    val canNavigate = query.isNotEmpty() && uiState.handOffAvailable
    val navigate = { if (canNavigate) onNavigate(PlaceTarget.Query(query), "") }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
    ) {
        OutlinedTextField(
            value = uiState.query,
            onValueChange = { onAction(DestinationAction.QueryChanged(it)) },
            enabled = uiState.typingAllowed,
            modifier =
                Modifier
                    .weight(1f)
                    .heightIn(min = FemtoDimens.MinTouchTarget)
                    .testTag(DESTINATION_QUERY_TEST_TAG),
            textStyle = MaterialTheme.typography.drawerBody(),
            placeholder = {
                Text(
                    text = stringResource(R.string.destination_query_hint),
                    style = MaterialTheme.typography.drawerBody(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = { FemtoIcon(imageVector = Lucide.Search, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { navigate() }),
        )
        // Hidden where the device has no speech recognizer: a mic that can
        // never listen is a dead control.
        if (uiState.voice != VoiceState.Unavailable) {
            MicButton(listening = uiState.voice is VoiceState.Listening, onClick = onMicTap)
        }
    }
    StatusLine(
        voice = uiState.voice,
        typingAllowed = uiState.typingAllowed,
        handOffAvailable = uiState.handOffAvailable,
        receivedUnreadable = uiState.receivedUnreadable,
    )
    val queryTarget = PlaceTarget.Query(query)
    // One action to a row: side by side, half a row cuts "Open in maps app" at
    // the body text floor on a head unit and on a phone.
    HandOffButton(enabled = canNavigate, onClick = navigate)
    // Needs no app to hand off to: the route is drawn on the launcher's own map.
    if (uiState.canRoute(queryTarget)) {
        RouteButton(onClick = { onRoute(queryTarget) }, enabled = query.isNotEmpty())
    }
    // Shown wherever routing is, not only under Show route: without a geocoder the
    // saved points still route, under these conditions.
    if (uiState.routeAvailable) RouteConditionChips(conditions = uiState.conditions, onAction = onAction)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
    ) {
        FilledTonalButton(
            onClick = { onAction(DestinationAction.SaveQuery) },
            enabled = uiState.typingAllowed && query.isNotEmpty(),
            modifier = Modifier.weight(1f).heightIn(min = FemtoDimens.MinTouchTarget),
        ) {
            Text(text = stringResource(R.string.destination_save_query))
        }
        FilledTonalButton(
            onClick = {
                lastFix?.point?.let { onAction(DestinationAction.SaveCurrentLocation(it, currentAddress)) }
            },
            enabled = uiState.typingAllowed && lastFix != null,
            modifier = Modifier.weight(2f).heightIn(min = FemtoDimens.MinTouchTarget),
        ) {
            Text(text = stringResource(R.string.destination_save_location))
        }
    }
}

// One line under the field: the voice step (live transcript or failure), else
// a received place that could not be read, else the missing hand-off app, else
// the motion gate's explanation while moving; nothing when idle. The unreadable
// place answers what the driver just did in another app, so it comes first. The
// missing app outranks the motion line, whose promise that saved places work now
// would not hold.
@Composable
private fun StatusLine(
    voice: VoiceState,
    typingAllowed: Boolean,
    handOffAvailable: Boolean,
    receivedUnreadable: Boolean,
    modifier: Modifier = Modifier,
) {
    val text =
        when {
            voice is VoiceState.Listening -> {
                listOf(stringResource(R.string.assistant_voice_listening), voice.partial)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
            }

            voice is VoiceState.Failed -> {
                stringResource(voice.messageRes)
            }

            receivedUnreadable -> {
                stringResource(R.string.destination_received_unreadable)
            }

            !handOffAvailable -> {
                stringResource(R.string.destination_no_handler)
            }

            !typingAllowed -> {
                stringResource(R.string.destination_moving_hint)
            }

            else -> {
                null
            }
        }
    text?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
        )
    }
}

// Open in maps app across the entry's width, for the search entry and the picked point alike.
@Composable
internal fun HandOffButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = Button(
    onClick = onClick,
    enabled = enabled,
    modifier = modifier.fillMaxWidth().heightIn(min = FemtoDimens.MinTouchTarget),
) {
    ButtonLabel(icon = Lucide.ExternalLink, text = stringResource(R.string.destination_navigate))
}

// Show route under Open in maps app. The picked point's is always enabled: a point needs no text to route to.
@Composable
internal fun RouteButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) = FilledTonalButton(
    onClick = onClick,
    enabled = enabled,
    modifier = modifier.fillMaxWidth().heightIn(min = FemtoDimens.MinTouchTarget),
) {
    ButtonLabel(icon = Lucide.Route, text = stringResource(R.string.destination_route))
}

@Composable
private fun MicButton(
    listening: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = PanelIconButton(
    icon = Lucide.Mic,
    description = stringResource(R.string.assistant_voice_mic),
    onClick = onClick,
    modifier =
        modifier
            .clip(CircleShape)
            .background(
                if (listening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
            ),
    tint = if (listening) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
)

@Composable
internal fun RowScope.ButtonLabel(
    icon: ImageVector,
    text: String,
) {
    FemtoIcon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(FemtoDimens.InlineIconSize),
    )
    Text(
        text = text,
        modifier = Modifier.padding(start = ButtonDefaults.IconSpacing),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
