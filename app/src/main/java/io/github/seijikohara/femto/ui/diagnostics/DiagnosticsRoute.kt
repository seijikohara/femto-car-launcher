package io.github.seijikohara.femto.ui.diagnostics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.seijikohara.femto.ui.common.OncePerOpening

@Composable
internal fun DiagnosticsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: DiagnosticsViewModel = viewModel(factory = DiagnosticsViewModelFactory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // The view model outlives the sheet: without this, a reopened sheet showed
    // the last visit's report until Refresh was tapped.
    OncePerOpening { viewModel.onAction(DiagnosticsAction.Reset) }
    DiagnosticsScreen(
        uiState = uiState,
        onAction = viewModel::onAction,
        onBack = onBack,
        modifier = modifier,
    )
}
