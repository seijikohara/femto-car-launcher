package io.github.seijikohara.femto.ui.destination.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.ui.destination.DestinationAction
import io.github.seijikohara.femto.ui.destination.RenameDraft
import io.github.seijikohara.femto.ui.locale.uppercaseInResourceLanguage
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.eyebrow

// The saved places in insertion order (newest last). A row tap hands the
// place off in any motion state while an app can take it; a trailing Show route
// shows on each place that can be routed to, in any motion state; the
// trailing rename and delete show only while stopped, and the row being renamed
// is a name field in place of the place.
@Composable
internal fun SavedPlaces(
    places: List<SavedPlace>,
    renaming: RenameDraft?,
    typingAllowed: Boolean,
    handOffAvailable: Boolean,
    canRoute: (PlaceTarget) -> Boolean,
    onNavigate: (target: PlaceTarget, label: String) -> Unit,
    onRoute: (PlaceTarget) -> Unit,
    onAction: (DestinationAction) -> Unit,
    modifier: Modifier = Modifier,
) = Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
) {
    Text(
        text = stringResource(R.string.destination_saved_places).uppercaseInResourceLanguage(),
        style = MaterialTheme.typography.eyebrow(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (places.isEmpty()) {
        Text(
            text = stringResource(R.string.destination_no_saved_places),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            items(places, key = { it.id }) { place ->
                SavedPlaceRow(
                    place = place,
                    renameText = renaming?.takeIf { it.id == place.id }?.text,
                    editable = typingAllowed,
                    navigable = handOffAvailable,
                    routable = canRoute(place.target),
                    // The title is the pin's label for a point: the name the driver gave, else what it was saved as.
                    onNavigate = { onNavigate(place.target, place.title) },
                    onRoute = { onRoute(place.target) },
                    onRenameStart = { onAction(DestinationAction.StartRename(place.id)) },
                    onRenameChange = { onAction(DestinationAction.RenameChanged(it)) },
                    onRenameSave = { onAction(DestinationAction.SaveRename) },
                    onRenameCancel = { onAction(DestinationAction.CancelRename) },
                    onDelete = { onAction(DestinationAction.DeletePlace(place.id)) },
                )
            }
        }
    }
}

// The title line is the place's own name, else what it was saved as; the line under it says what it was saved as
// when a name replaces it. The trailing 64 dp buttons (route, rename, delete) take what they need and the text gets
// the rest, which ellipsizes; where that rest would be too narrow the buttons go to a second line (see
// SavedPlaceDisplayRow).
@Composable
private fun SavedPlaceRow(
    place: SavedPlace,
    renameText: String?,
    editable: Boolean,
    navigable: Boolean,
    routable: Boolean,
    onNavigate: () -> Unit,
    onRoute: () -> Unit,
    onRenameStart: () -> Unit,
    onRenameChange: (String) -> Unit,
    onRenameSave: () -> Unit,
    onRenameCancel: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) = if (renameText != null) {
    SavedPlaceRenameRow(
        text = renameText,
        storedName = place.name,
        savedAs = place.label,
        onTextChange = onRenameChange,
        onSave = onRenameSave,
        onCancel = onRenameCancel,
        modifier = modifier,
    )
} else {
    SavedPlaceDisplayRow(
        place = place,
        editable = editable,
        navigable = navigable,
        routable = routable,
        onNavigate = onNavigate,
        onRoute = onRoute,
        onRenameStart = onRenameStart,
        onDelete = onDelete,
        modifier = modifier,
    )
}
