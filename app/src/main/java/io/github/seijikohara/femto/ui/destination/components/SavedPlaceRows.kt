package io.github.seijikohara.femto.ui.destination.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPin
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Route
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.X
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.data.places.capPlaceName
import io.github.seijikohara.femto.ui.common.PanelIconButton
import io.github.seijikohara.femto.ui.destination.DESTINATION_RENAME_TEST_TAG
import io.github.seijikohara.femto.ui.locale.bidiIsolated
import io.github.seijikohara.femto.ui.locale.contentDirection
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.drawerBody

// The narrowest text column a saved place's row keeps beside its buttons. Below it the buttons move to a line of
// their own, so a place can still be told from its neighbours: with route, rename and delete (64 dp each) the text
// column is 142 dp at 800x480 and Display size MEDIUM, which stays on one line, and 42 dp at LARGE (600x360 dp
// effective), where the title would shrink to a letter.
private val SavedPlaceTextMinWidth = 100.dp

// What the clickable part of the row spends besides the text: the pin icon, the gap after it and the side padding.
private val SavedPlaceTextChrome = FemtoDimens.InlineIconSize + FemtoDimens.CardSectionGap * 3

// The narrowest name field a rename row keeps beside its Save and Cancel buttons; below it the buttons drop under
// the field. The field is 246 dp at 800x480 and MEDIUM and 146 dp at LARGE, which is the one that drops.
private val RenameFieldMinWidth = 160.dp

// The row turned into a field: Done on the keyboard saves, the two buttons save or give up. An unnamed place starts
// with an empty field whose placeholder says what the place was saved as (clearing the field later returns the row
// to that); a named place starts with its name selected, so typing replaces it and a tap places the cursor. The text
// sits in a local field value for the selection; the ViewModel's draft is the one that is saved, and the same cap
// cuts both. The field value is saved across the row leaving composition (scrolled out of the list, or the activity
// recreated), and only an untouched draft (still the stored name) gets the select-all: a rebuilt draft that holds
// what the driver typed keeps the cursor at its end, so the next key does not replace it. The field has no floating
// label: M3 would draw it in bodySmall, below the body floor. Its purpose is the placeholder's, as the search
// field's is; a content description would be announced in place of the typed text.
@Composable
internal fun SavedPlaceRenameRow(
    text: String,
    storedName: String?,
    savedAs: String,
    onTextChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) = BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
    // Beside the field the two buttons take 128 dp; under it the field gets the whole row.
    val stacked =
        actionsStacked(
            rowWidth = maxWidth,
            actionCount = 2,
            contentChrome = 0.dp,
            minContent = RenameFieldMinWidth,
        )
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        val untouched = text == storedName.orEmpty()
        mutableStateOf(
            TextFieldValue(
                text = text,
                selection = if (untouched) TextRange(0, text.length) else TextRange(text.length),
            ),
        )
    }
    val focusRequester = remember { FocusRequester() }
    // The keyboard comes up with the field: a rename is typing, and the tap on the pencil was the request. The key
    // brings it back when a change of layout rebuilds the field.
    LaunchedEffect(stacked) { focusRequester.requestFocus() }
    val nameField: @Composable (Modifier) -> Unit = { fieldModifier ->
        OutlinedTextField(
            value = field,
            onValueChange = { value ->
                val capped = capPlaceName(value.text)
                field = if (capped == value.text) value else TextFieldValue(capped, TextRange(capped.length))
                onTextChange(capped)
            },
            modifier =
                fieldModifier
                    .heightIn(min = FemtoDimens.MinTouchTarget)
                    .focusRequester(focusRequester)
                    .testTag(DESTINATION_RENAME_TEST_TAG),
            textStyle = MaterialTheme.typography.drawerBody(),
            placeholder = {
                Text(
                    text = stringResource(R.string.destination_rename_placeholder, savedAs),
                    style = MaterialTheme.typography.drawerBody(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSave() }),
        )
    }
    val buttons: @Composable () -> Unit = {
        PanelIconButton(
            icon = Lucide.Check,
            description = stringResource(R.string.destination_rename_save),
            onClick = onSave,
            tint = MaterialTheme.colorScheme.primary,
        )
        PanelIconButton(
            icon = Lucide.X,
            description = stringResource(R.string.destination_rename_cancel),
            onClick = onCancel,
        )
    }
    if (stacked) {
        Column(modifier = Modifier.fillMaxWidth()) {
            nameField(Modifier.fillMaxWidth())
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { buttons() }
        }
    } else {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            nameField(Modifier.weight(1f))
            buttons()
        }
    }
}

// Side by side: the place, then its buttons. When the buttons would leave the text column narrower than
// SavedPlaceTextMinWidth they sit under the place instead, end-aligned, and the text takes the whole width.
@Composable
internal fun SavedPlaceDisplayRow(
    place: SavedPlace,
    editable: Boolean,
    navigable: Boolean,
    routable: Boolean,
    onNavigate: () -> Unit,
    onRoute: () -> Unit,
    onRenameStart: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) = BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
    val buttonCount = (if (routable) 1 else 0) + (if (editable) 2 else 0)
    val stacked =
        buttonCount > 0 &&
            actionsStacked(
                rowWidth = maxWidth,
                actionCount = buttonCount,
                contentChrome = SavedPlaceTextChrome,
                minContent = SavedPlaceTextMinWidth,
            )
    val info: @Composable (Modifier) -> Unit = { infoModifier ->
        SavedPlaceInfo(place = place, navigable = navigable, onNavigate = onNavigate, modifier = infoModifier)
    }
    val buttons: @Composable () -> Unit = {
        if (routable) {
            PanelIconButton(
                icon = Lucide.Route,
                description = stringResource(R.string.destination_route_place, place.title.bidiIsolated()),
                onClick = onRoute,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        if (editable) {
            PanelIconButton(
                icon = Lucide.Pencil,
                description = stringResource(R.string.destination_rename_place, place.title.bidiIsolated()),
                onClick = onRenameStart,
            )
            PanelIconButton(
                icon = Lucide.Trash2,
                description = stringResource(R.string.destination_delete_place, place.title.bidiIsolated()),
                onClick = onDelete,
            )
        }
    }
    if (stacked) {
        Column(modifier = Modifier.fillMaxWidth()) {
            info(Modifier.fillMaxWidth())
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { buttons() }
        }
    } else {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            info(Modifier.weight(1f))
            buttons()
        }
    }
}

/**
 * Whether a row's [actionCount] buttons (one touch target each) go under its content: they do when, beside them,
 * the content would be narrower than [minContent] after its own [contentChrome].
 */
internal fun actionsStacked(
    rowWidth: Dp,
    actionCount: Int,
    contentChrome: Dp,
    minContent: Dp,
): Boolean = rowWidth - FemtoDimens.MinTouchTarget * actionCount - contentChrome < minContent

// The pin, the title and the line under it: the part of the row a tap hands off.
@Composable
private fun SavedPlaceInfo(
    place: SavedPlace,
    navigable: Boolean,
    onNavigate: () -> Unit,
    modifier: Modifier = Modifier,
) = Row(
    modifier =
        modifier
            .heightIn(min = FemtoDimens.MinTouchTarget)
            .clip(MaterialTheme.shapes.medium)
            // The row reads as the place's name; the label says the tap leaves the launcher.
            .clickable(
                enabled = navigable,
                onClickLabel = stringResource(R.string.destination_open_place, place.title.bidiIsolated()),
                onClick = onNavigate,
            ).alpha(if (navigable) 1f else FemtoDimens.DisabledContentAlpha)
            .padding(horizontal = FemtoDimens.CardSectionGap),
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
            text = place.title,
            style = MaterialTheme.typography.drawerBody().contentDirection(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        place.detail?.let { detail ->
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium.contentDirection(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
