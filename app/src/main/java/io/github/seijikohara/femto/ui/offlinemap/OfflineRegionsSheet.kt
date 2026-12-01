package io.github.seijikohara.femto.ui.offlinemap

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.seijikohara.femto.ui.common.FemtoModalSheet
import io.github.seijikohara.femto.ui.theme.FemtoDimens

/**
 * The Saved map regions sheet as a Material 3 [ModalBottomSheet] over settings, hosted like the font picker. As
 * tall as the settings sheet it opens over, and expanded from the start, so the region tree's long levels have
 * room. Dismissing returns to settings; a download keeps running.
 *
 * No standalone preview: a [ModalBottomSheet] renders in a popup window previews do not capture, so
 * [OfflineRegionsScreen]'s previews cover the content.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OfflineRegionsSheet(
    onDismiss: () -> Unit,
    fullscreen: Boolean,
    modifier: Modifier = Modifier,
) = FemtoModalSheet(
    onDismiss = onDismiss,
    fullscreen = fullscreen,
    heightFraction = FemtoDimens.SettingsSheetHeightFraction,
    modifier = modifier,
) {
    OfflineRegionsRoute(onBack = onDismiss)
}
