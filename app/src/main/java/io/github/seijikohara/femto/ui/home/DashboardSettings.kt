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
 * MainActivity passes every field; the defaults serve previews and tests.
 *
 * `@Immutable` because [dock] holds a `List` and a `Set`: without it the compiler compares the group by identity, and
 * MainActivity builds a new instance on each recomposition, so the dashboard would stop skipping. As a data class it
 * compares by `equals`, so an unchanged rebuild still skips.
 */
@Immutable
internal data class DashboardSettings(
    val is24Hour: Boolean = true,
    val showClockSeconds: Boolean = true,
    val speedUnit: SpeedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val map: MapConfig = MapConfig(),
    val panels: PanelVisibility = PanelVisibility(),
    val glass: GlassConfig = GlassConfig(),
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
