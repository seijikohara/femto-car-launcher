package io.github.seijikohara.femto.ui.licenses

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.seijikohara.femto.ui.common.FemtoModalSheet
import io.github.seijikohara.femto.ui.theme.FemtoDimens

/**
 * The open-source licenses screen as a Material 3 [ModalBottomSheet] over
 * settings, mirroring the diagnostics sheet. Starts expanded — the point is
 * reading the notices, not peeking at them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LicensesSheet(
    onDismiss: () -> Unit,
    fullscreen: Boolean,
    modifier: Modifier = Modifier,
) = FemtoModalSheet(
    onDismiss = onDismiss,
    fullscreen = fullscreen,
    heightFraction = FemtoDimens.CompactSheetHeightFraction,
    modifier = modifier,
) {
    LicensesRoute(onBack = onDismiss)
}
