package io.github.seijikohara.femto.ui.offlinemap

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Saved map regions entry point: binds [OfflineRegionsViewModel], whose factory is what first creates the
 * repository, and routes system back up the picker before it closes the sheet.
 */
@Composable
internal fun OfflineRegionsRoute(modifier: Modifier = Modifier) {
    val viewModel: OfflineRegionsViewModel = viewModel(factory = OfflineRegionsViewModelFactory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // While the picker shows, back goes up a level, then to the list; the sheet takes it from there.
    BackHandler(enabled = uiState.picker != null) { viewModel.onAction(OfflineRegionsAction.Back) }
    // The ViewModel belongs to the activity and outlives the sheet; only the repository's state should, so the
    // picker, a pending offer and an open dialog end with the sheet.
    DisposableEffect(viewModel) {
        onDispose { viewModel.onAction(OfflineRegionsAction.Closed) }
    }
    OfflineRegionsScreen(
        uiState = uiState,
        onAction = viewModel::onAction,
        modifier = modifier,
    )
}
