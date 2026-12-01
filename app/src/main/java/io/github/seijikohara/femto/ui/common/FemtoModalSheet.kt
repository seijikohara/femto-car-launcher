package io.github.seijikohara.femto.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

/**
 * The frame every launcher sheet shows its [content] in: a Material 3
 * [ModalBottomSheet] whose window follows the launcher's fullscreen
 * ([ImmersiveSheetEffect]), with the content in a box [heightFraction] of the
 * window tall ([rememberSheetHeight]). One frame, so a fix to how a sheet is
 * hosted reaches every sheet at once.
 *
 * [skipPartiallyExpanded] picks the rests of the default [sheetState] (see
 * [rememberModalSheetState]); [sheetMaxWidth] keeps Material 3's width cap
 * unless a sheet needs the window's full width.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FemtoModalSheet(
    onDismiss: () -> Unit,
    fullscreen: Boolean,
    heightFraction: Float,
    modifier: Modifier = Modifier,
    skipPartiallyExpanded: Boolean = true,
    sheetState: SheetState = rememberModalSheetState(skipPartiallyExpanded = skipPartiallyExpanded),
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    content: @Composable () -> Unit,
) {
    val sheetHeight = rememberSheetHeight(heightFraction)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheetState,
        sheetMaxWidth = sheetMaxWidth,
    ) {
        ImmersiveSheetEffect(fullscreen)
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(sheetHeight),
        ) {
            content()
        }
    }
}
