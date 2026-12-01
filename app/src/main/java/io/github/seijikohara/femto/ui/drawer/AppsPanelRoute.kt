package io.github.seijikohara.femto.ui.drawer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.data.apps.DrawerPreferences
import io.github.seijikohara.femto.ui.home.components.GlassConfig

/**
 * Route wrapper for [AppsPanel]: obtains the activity-scoped [AppDrawerViewModel]
 * (self-contained — it launches apps, records the launch in the recent
 * history, and reads and writes the persisted [DrawerPreferences]).
 *
 * Dispatched from [io.github.seijikohara.femto.ui.home.components.DashboardPanelHosts]
 * inside the maximize-panel AnimatedVisibility.
 * A [AppDrawerAction.Refresh] runs on every open because the view-model outlives
 * collapse, so installs/uninstalls since the last open appear. A launch collapses
 * the panel via [onClose] so returning to the launcher shows the dashboard.
 */
@Composable
internal fun AppsPanelRoute(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
    fullscreen: Boolean = false,
) {
    val viewModel: AppDrawerViewModel = viewModel(factory = AppDrawerViewModelFactory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.onAction(AppDrawerAction.Refresh) }

    AppsPanel(
        uiState = uiState,
        onAction = { action ->
            viewModel.onAction(action)
            if (action is AppDrawerAction.Launch) onClose()
        },
        onClose = onClose,
        modifier = modifier,
        hazeState = hazeState,
        glassConfig = glassConfig,
        fullscreen = fullscreen,
    )
}
