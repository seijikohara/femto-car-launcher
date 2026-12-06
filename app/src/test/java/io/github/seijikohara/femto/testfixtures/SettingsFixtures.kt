package io.github.seijikohara.femto.testfixtures

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.seijikohara.femto.ui.settings.RoutingDataSummary
import io.github.seijikohara.femto.ui.settings.SettingsAction
import io.github.seijikohara.femto.ui.settings.SettingsCategoryId
import io.github.seijikohara.femto.ui.settings.SettingsDestinations
import io.github.seijikohara.femto.ui.settings.SettingsScreen
import io.github.seijikohara.femto.ui.settings.SettingsUiState
import io.github.seijikohara.femto.ui.theme.FemtoTheme

/**
 * The Settings state of a build and a map backend that offer routing, with no routing data on the device yet: the
 * state in which the Navigation category and the routing data row show.
 */
internal fun routingOfferedSettingsState(): SettingsUiState =
    SettingsUiState.Initial.copy(routingData = RoutingDataSummary(tileCount = 0, totalBytes = 0L))

/**
 * Render the whole Settings screen opened on [initialCategory], for a screenshot or a test, every callback but
 * [onAction] and the [destinations] a test passes a no-op.
 */
@Composable
internal fun SettingsForCapture(
    initialCategory: SettingsCategoryId?,
    darkTheme: Boolean = false,
    uiState: SettingsUiState = SettingsUiState.Initial,
    destinations: SettingsDestinations = SettingsDestinations.None,
    onAction: (SettingsAction) -> Unit = {},
) = FemtoTheme(darkTheme = darkTheme) {
    SettingsScreen(
        uiState = uiState,
        onAction = onAction,
        onBack = {},
        destinations = destinations,
        modifier = Modifier.fillMaxSize(),
        initialCategory = initialCategory,
    )
}
