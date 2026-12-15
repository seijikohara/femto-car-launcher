@file:OptIn(ExperimentalMaterial3Api::class)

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
 * [skipPartiallyExpanded] picks the rests of the sheet state (see
 * [rememberModalSheetState]); [sheetMaxWidth] keeps Material 3's width cap
 * unless a sheet needs the window's full width. The sheet takes the system back
 * itself, previewing the gesture before it closes, so content adds a
 * `BackHandler` only for a step of its own. The frame takes no sheet
 * state of its own: [SheetState] is experimental, and a parameter of that
 * type would carry the opt-in to every sheet that calls the frame.
 */
@Composable
internal fun FemtoModalSheet(
    onDismiss: () -> Unit,
    fullscreen: Boolean,
    heightFraction: Float,
    modifier: Modifier = Modifier,
    skipPartiallyExpanded: Boolean = true,
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    content: @Composable () -> Unit,
) {
    val sheetHeight = rememberSheetHeight(heightFraction)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = rememberModalSheetState(skipPartiallyExpanded = skipPartiallyExpanded),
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
