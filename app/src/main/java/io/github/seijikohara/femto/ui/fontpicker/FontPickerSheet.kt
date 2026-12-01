package io.github.seijikohara.femto.ui.fontpicker

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.seijikohara.femto.data.fonts.FontSlot
import io.github.seijikohara.femto.ui.common.FemtoModalSheet
import io.github.seijikohara.femto.ui.theme.FemtoDimens

/**
 * The Google Fonts picker as a Material 3 [ModalBottomSheet] over settings.
 *
 * Taller than the standard sheet — a font browser benefits from the extra rows —
 * and starts expanded so the search field and the long list are reachable
 * without an initial drag. Dismissing returns to the settings sheet underneath.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FontPickerSheet(
    slot: FontSlot,
    onDismiss: () -> Unit,
    fullscreen: Boolean,
    modifier: Modifier = Modifier,
) = FemtoModalSheet(
    onDismiss = onDismiss,
    fullscreen = fullscreen,
    heightFraction = FemtoDimens.FontPickerSheetHeightFraction,
    modifier = modifier,
) {
    FontPickerRoute(slot = slot, onBack = onDismiss, fullscreen = fullscreen)
}
