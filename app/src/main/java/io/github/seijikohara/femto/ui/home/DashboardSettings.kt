package io.github.seijikohara.femto.ui.home

import androidx.compose.runtime.Immutable
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DockWidth
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.ui.home.components.DockConfig
import io.github.seijikohara.femto.ui.home.components.GlassConfig
import io.github.seijikohara.femto.ui.home.components.MapConfig
import io.github.seijikohara.femto.ui.home.components.PanelVisibility
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit

/**
 * The user's settings the dashboard renders, built in MainActivity from DisplaySettings and the dock's own store.
 * MainActivity passes every field. The first seven have no default because no value here is the product's (units
 * follow the locale, for one), so a caller that drops one fails to compile instead of rendering a wrong setting;
 * previews and tests take them from PreviewDashboardSettings.
 *
 * `@Immutable` because [dock] holds a `List` and a `Set`: without it the compiler compares the group by identity, and
 * MainActivity builds a new instance on each recomposition, so the dashboard would stop skipping. As a data class it
 * compares by `equals`, so an unchanged rebuild still skips.
 */
@Immutable
internal data class DashboardSettings(
    val is24Hour: Boolean,
    val showClockSeconds: Boolean,
    val speedUnit: SpeedUnit,
    val temperatureUnit: TemperatureUnit,
    val map: MapConfig,
    val panels: PanelVisibility,
    val glass: GlassConfig,
    val dockPosition: DockPosition = DockPosition.BOTTOM,
    val dockWidth: DockWidth = DockWidth.COMPACT,
    val dock: DockConfig = DockConfig(),
    val driverSide: DriverSide = DriverSide.RIGHT,
    val calendarDateOnly: Boolean = false,
    val musicShowAlbum: Boolean = true,
    val musicShowArt: Boolean = true,
    // The fullscreen choice, for the windows that open over the dashboard: the update prompt and the app drawer's
    // search view.
    val fullscreen: Boolean = false,
)
