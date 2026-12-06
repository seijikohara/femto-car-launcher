package io.github.seijikohara.femto.ui.fontpicker

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.seijikohara.femto.data.fonts.FontSlot
import io.github.seijikohara.femto.ui.common.OnDismissal

/**
 * Font picker entry point: binds a [FontPickerViewModel] keyed to [slot] (so the
 * Latin and CJK slots keep independent instances) and forwards the choice to it.
 */
@Composable
internal fun FontPickerRoute(
    slot: FontSlot,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    fullscreen: Boolean = false,
) {
    val factory = remember(slot) { fontPickerViewModelFactory(slot) }
    val viewModel: FontPickerViewModel = viewModel(key = "font-picker-$slot", factory = factory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Unlike the other sheets, this one clears its query on dismissal rather
    // than on open: the search field starts from the query the sheet is first
    // composed with and writes its text back, so a reset sent on open would be
    // overwritten by the old query. A rotation keeps the query.
    OnDismissal { viewModel.onAction(FontPickerAction.Search("")) }
    BackHandler(onBack = onBack)
    FontPickerScreen(
        uiState = uiState,
        onAction = viewModel::onAction,
        onBack = onBack,
        modifier = modifier,
        fullscreen = fullscreen,
    )
}
