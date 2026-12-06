package io.github.seijikohara.femto.ui.home.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.home.DashboardSettings
import io.github.seijikohara.femto.ui.home.HomeUiState
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.PreviewLightDark

/**
 * Sample settings for the dashboard previews and tests, which vary a field with `copy`. Not the product default:
 * MainActivity builds the settings from the user's choices.
 */
internal val PreviewDashboardSettings =
    DashboardSettings(
        is24Hour = true,
        showClockSeconds = true,
        speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
        temperatureUnit = TemperatureUnit.CELSIUS,
        map = MapConfig(),
        panels = PanelVisibility(),
        glass = GlassConfig(),
    )

// Responsive previews. HomeUiState.Initial renders the empty/loading states (no
// network/GL in a preview), which is enough to lock the responsive arrangement
// across head-unit geometries. These dimensions are test cases, not targets.
@PreviewLightDark
@Preview(name = "Dashboard - 16:9", widthDp = 640, heightDp = 360)
@Composable
private fun DashboardScaffoldLandscapePreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial,
            settings = PreviewDashboardSettings,
            onAction = {},
        )
    }
}

@PreviewLightDark
@Preview(name = "Dashboard - 8:3 ultra-wide", widthDp = 640, heightDp = 240)
@Composable
private fun DashboardScaffoldUltraWidePreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial,
            settings = PreviewDashboardSettings,
            onAction = {},
        )
    }
}

// The real Carlinkit-class projection: 800x480 px at 150 dpi = 853x512 dp (5:3).
// Wider and shorter in dp than the 16:9 case, so it is the binding geometry for
// the floating-card width reservation and the marker safe region.
@PreviewLightDark
@Preview(name = "Dashboard - 5:3 head unit", widthDp = 853, heightDp = 512)
@Composable
private fun DashboardScaffoldHeadUnitPreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial,
            settings = PreviewDashboardSettings,
            onAction = {},
        )
    }
}

@PreviewLightDark
@Preview(name = "Dashboard - portrait", widthDp = 360, heightDp = 640)
@Composable
private fun DashboardScaffoldPortraitPreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial,
            settings = PreviewDashboardSettings,
            onAction = {},
        )
    }
}

// Dock as a left rail on the 5:3 head unit: the map content reflows into the
// remaining width and the nav buttons share the rail height.
@PreviewLightDark
@Preview(name = "Dashboard - left rail dock", widthDp = 853, heightDp = 512)
@Composable
private fun DashboardScaffoldLeftRailPreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial,
            settings = PreviewDashboardSettings.copy(dockPosition = DockPosition.LEFT),
            onAction = {},
        )
    }
}

// Calendar hidden: the weather + music cards reflow, exercising the
// partial-visibility path.
@PreviewLightDark
@Preview(name = "Dashboard - calendar hidden", widthDp = 853, heightDp = 512)
@Composable
private fun DashboardScaffoldHiddenPanelPreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial,
            settings = PreviewDashboardSettings.copy(panels = PanelVisibility(calendar = false)),
            onAction = {},
        )
    }
}

// Date-only calendar with the weather card hidden: the calendar wraps its head,
// so the landscape column ends below the music card and the map takes the rest.
// Unlike the previews above, these carry a calendar snapshot: without one the
// date-only card is an empty frame and shows nothing of the mode.
@PreviewLightDark
@Preview(name = "Dashboard - date-only calendar", widthDp = 853, heightDp = 512)
@Composable
private fun DashboardScaffoldDateOnlyPreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial.copy(calendar = PreviewCalendarSnapshot),
            settings = PreviewDashboardSettings.copy(
                panels = PanelVisibility(weather = false),
                calendarDateOnly = true,
            ),
            onAction = {},
        )
    }
}

// The same in portrait: the bottom band shrinks to its cards and the speed
// overlay follows it down.
@PreviewLightDark
@Preview(name = "Dashboard - date-only calendar, portrait", widthDp = 360, heightDp = 640)
@Composable
private fun DashboardScaffoldDateOnlyPortraitPreview() {
    FemtoTheme {
        DashboardScaffold(
            uiState = HomeUiState.Initial.copy(calendar = PreviewCalendarSnapshot),
            settings = PreviewDashboardSettings.copy(
                panels = PanelVisibility(weather = false),
                calendarDateOnly = true,
            ),
            onAction = {},
        )
    }
}
