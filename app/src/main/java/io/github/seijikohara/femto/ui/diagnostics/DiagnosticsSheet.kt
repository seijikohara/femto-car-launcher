package io.github.seijikohara.femto.ui.diagnostics

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.seijikohara.femto.ui.common.FemtoModalSheet
import io.github.seijikohara.femto.ui.theme.FemtoDimens

/**
 * The Diagnostics screen as a Material 3 [ModalBottomSheet] over settings,
 * mirroring the font-picker hosting. Starts expanded — the point is reading
 * a report, not peeking at one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DiagnosticsSheet(
    onDismiss: () -> Unit,
    fullscreen: Boolean,
    modifier: Modifier = Modifier,
) = FemtoModalSheet(
    onDismiss = onDismiss,
    fullscreen = fullscreen,
    heightFraction = FemtoDimens.CompactSheetHeightFraction,
    modifier = modifier,
) {
    DiagnosticsRoute(onBack = onDismiss)
}
