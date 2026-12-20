package io.github.seijikohara.femto.ui.settings

import io.github.seijikohara.femto.data.display.AccentColor
import io.github.seijikohara.femto.data.display.AssistantLaunchSetting
import io.github.seijikohara.femto.data.display.ClockSetting
import io.github.seijikohara.femto.data.display.DisplaySettings
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DockWidth
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.data.display.FullscreenSetting
import io.github.seijikohara.femto.data.display.GoogleMapType
import io.github.seijikohara.femto.data.display.GoogleMapsRendering
import io.github.seijikohara.femto.data.display.InfoCardSlot
import io.github.seijikohara.femto.data.display.MAX_MAP_ZOOM
import io.github.seijikohara.femto.data.display.MIN_MAP_ZOOM
import io.github.seijikohara.femto.data.display.MapBackend
import io.github.seijikohara.femto.data.display.MapColorScheme
import io.github.seijikohara.femto.data.display.MapStyleSetting
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.data.display.OrientationSetting
import io.github.seijikohara.femto.data.display.SpeedUnitSetting
import io.github.seijikohara.femto.data.display.TemperatureUnitSetting
import io.github.seijikohara.femto.data.display.ThemeMode
import io.github.seijikohara.femto.data.display.UiScale
import io.github.seijikohara.femto.data.location.LocationQualitySetting
import io.github.seijikohara.femto.data.location.LocationSettings
import io.github.seijikohara.femto.data.location.TrackRetentionSetting
import io.github.seijikohara.femto.data.location.TripAutoResetSetting
import io.github.seijikohara.femto.data.routing.NavigationSettings
import io.github.seijikohara.femto.data.routing.RouteRowTime
import io.github.seijikohara.femto.ui.settings.components.SettingRanges
import io.github.seijikohara.femto.ui.theme.FemtoWeights
import org.junit.Test
import java.io.File
import java.util.Locale
import kotlin.test.assertEquals

/**
 * Holds the website's settings page to the code: the Default column against the stores' `Default` values, and the
 * Choices column of each slider row against [SettingRanges]. The page restates both by hand, so a value changed on
 * one side only would otherwise ship a page that describes another app. Each mismatch names the row and both values.
 */
class SettingRangesDocsTest {
    private val page = readPage()

    @Test
    fun `every settings table keeps its four columns and a bold setting name`() {
        assertEquals(emptyList(), page.shapeErrors, page.shapeErrors.joinToString("\n"))
    }

    @Test
    fun `every default on the page is the code's`() {
        val mismatches = expectedDefaults().mapNotNull { (label, code) ->
            mismatch(label, "Default", code) { it.default }
        }
        assertEquals(emptyList(), mismatches, mismatches.joinToString("\n"))
    }

    @Test
    fun `every slider range on the page is the code's`() {
        val mismatches = expectedRanges().mapNotNull { (label, code) ->
            mismatch(label, "Choices", code) { it.choices }
        }
        assertEquals(emptyList(), mismatches, mismatches.joinToString("\n"))
    }

    private fun mismatch(
        label: String,
        column: String,
        code: String,
        cell: (PageRow) -> String,
    ): String? =
        when (val row = page.rows[label]) {
            null -> {
                "$PAGE, row \"$label\": not found in a settings table"
            }

            else -> {
                cell(row)
                    .takeIf { it != code }
                    ?.let { shown ->
                        "$PAGE, row \"$label\", $column: the page says \"$shown\", the code says \"$code\""
                    }
            }
        }

    private fun expectedDefaults(): List<Pair<String, String>> {
        val display = DisplaySettings.Default
        val location = LocationSettings.Default
        val navigation = NavigationSettings.Default
        return listOf(
            "Theme" to display.themeMode.shownAs(ThemeMode.SYSTEM to "Auto"),
            "Accent color" to display.accentColor.shownAs(AccentColor.DYNAMIC to "Dynamic"),
            "Match app theme" to display.mapStyle.shownAs(MapStyleSetting.AUTO to "On"),
            "Light scheme" to display.mapSchemeLight.shownAs(MapColorScheme.STANDARD to "Standard"),
            "Dark scheme" to display.mapSchemeDark.shownAs(MapColorScheme.STANDARD to "Standard"),
            "Style URL" to display.mapCustomStyleUrl.shownAs("" to "Not set"),
            "Blur radius" to "${display.glassBlurRadius} dp",
            "Glass opacity" to "${display.glassTintScale} %",
            "Panel border" to display.glassShowBorder.onOff,
            "Panel shadow" to display.glassShadowEnabled.onOff,
            "Shadow intensity" to "${display.glassShadowIntensity} %",
            "Shadow size" to "${display.glassShadowSizeDp} dp",
            "Font size" to "${display.fontBaseSizeSp} sp",
            "Font weight" to "${regularWeight(display.fontWeightStep)}",
            "Letter spacing" to "${em(display.fontLetterSpacingCentiEm)} em",
            "Display size" to display.uiScale.shownAs(UiScale.MEDIUM to "Medium"),
            "Orientation" to display.orientation.shownAs(OrientationSetting.AUTO to "Auto"),
            "Driver side" to display.driverSide.shownAs(DriverSide.RIGHT to "Right"),
            "Fullscreen" to display.fullscreen.shownAs(FullscreenSetting.ON to "On"),
            "Keep screen on" to display.keepScreenOn.onOff,
            "Dock position" to display.dockPosition.shownAs(DockPosition.BOTTOM to "Bottom"),
            "Dock width" to display.dockWidth.shownAs(DockWidth.COMPACT to "Compact"),
            "Assistant" to display.assistantLaunch.shownAs(AssistantLaunchSetting.SYSTEM to "System"),
            "Motion" to display.motionTier.shownAs(MotionTier.STANDARD to "Standard"),
            "Speed & distance" to display.speedUnit.shownAs(SpeedUnitSetting.AUTO to "Auto"),
            "Temperature" to display.temperatureUnit.shownAs(TemperatureUnitSetting.AUTO to "Auto"),
            "Clock" to display.clock.shownAs(ClockSetting.AUTO to "Auto"),
            "Show seconds" to display.showClockSeconds.onOff,
            "Map provider" to display.mapBackend.shownAs(MapBackend.OSM to "OpenStreetMap"),
            "Rendering" to display.googleMapsRendering.shownAs(GoogleMapsRendering.AUTO to "Automatic"),
            "Map type" to display.googleMapsMapType.shownAs(GoogleMapType.ROADMAP to "Roadmap"),
            "Traffic overlay" to display.googleMapsTraffic.onOff,
            "Google Maps API key" to display.googleMapsApiKey.shownAs("" to "Not set"),
            "Map ID (optional)" to display.googleMapsMapId.shownAs("" to "Not set"),
            "3D buildings" to display.map3dBuildings.onOff,
            "Terrain" to display.mapTerrain.onOff,
            "Tile host (advanced)" to display.mapTileHost.shownAs("" to "The built-in host"),
            "Map tilt" to "${display.mapTiltDeg}°",
            "Map zoom" to "${display.mapZoom}",
            "North up" to display.mapNorthUp.onOff,
            "Marker position" to "${display.mapMarkerPos} %",
            "Reroute automatically" to navigation.rerouteAutomatically.onOff,
            "Suggest other routes" to navigation.suggestOtherRoutes.onOff,
            "Bring the route back after a restart" to navigation.restoreRouteAfterRestart.onOff,
            "Time shown for a route" to navigation.routeRowTime.shownAs(RouteRowTime.ARRIVAL to "Arrival time"),
            "Turn card" to navigation.turnCard.onOff,
            "Show the turn after next" to navigation.turnCardNextAfter.onOff,
            "Show \"Continue straight\"" to navigation.turnCardStraight.onOff,
            "Spoken prompts" to navigation.spokenPrompts.onOff,
            "Keep the vehicle on the route" to navigation.vehicleOnRouteLine.onOff,
            "Accuracy" to location.quality.shownAs(LocationQualitySetting.HIGH_ACCURACY to "High accuracy"),
            "Update interval" to "${location.intervalMillis} ms",
            "Minimum distance" to "${location.minUpdateDistanceMeters} m",
            "Background ranging" to location.backgroundRangingEnabled.onOff,
            "Start a new trip automatically" to
                location.tripAutoReset.shownAs(TripAutoResetSetting.HOURS_2 to "After 2 h parked"),
            "Track recording" to location.trackRecordingEnabled.onOff,
            "Keep track history" to location.trackRetention.shownAs(TrackRetentionSetting.DAYS_90 to "90 days"),
            "Calendar panel" to display.showCalendar.onOff,
            "Date only" to display.calendarDateOnly.onOff,
            "Weather panel" to display.showWeather.onOff,
            "Music panel" to display.showMusic.onOff,
            "Info panel" to display.showInfo.onOff,
            "Info panel place" to display.infoSlot.shownAs(InfoCardSlot.TRAILING to "Weather's place"),
            "Music spectrum" to display.musicSpectrum.onOff,
            "Album name" to display.musicShowAlbum.onOff,
            "Cover art" to display.musicShowArt.onOff,
        )
    }

    private fun expectedRanges(): List<Pair<String, String>> =
        with(SettingRanges) {
            val weightSteps = MAX_FONT_WEIGHT_STEP - MIN_FONT_WEIGHT_STEP + 1
            listOf(
                "Blur radius" to "$MIN_GLASS_BLUR to $MAX_GLASS_BLUR dp",
                "Glass opacity" to "$MIN_GLASS_OPACITY to $MAX_GLASS_OPACITY %",
                "Shadow intensity" to "$MIN_GLASS_SHADOW_INTENSITY to $MAX_GLASS_SHADOW_INTENSITY %",
                "Shadow size" to "$MIN_GLASS_SHADOW_SIZE to $MAX_GLASS_SHADOW_SIZE dp",
                "Font size" to "$MIN_FONT_SIZE to $MAX_FONT_SIZE sp",
                "Font weight" to
                    "${COUNT_WORDS.getOrElse(weightSteps) { "$weightSteps" }} steps, from " +
                    "${regularWeight(MIN_FONT_WEIGHT_STEP)} to ${regularWeight(MAX_FONT_WEIGHT_STEP)} for regular text",
                "Letter spacing" to "${em(MIN_FONT_SPACING)} to ${em(MAX_FONT_SPACING)} em",
                "Map tilt" to "$MIN_MAP_TILT to $MAX_MAP_TILT°",
                "Map zoom" to "$MIN_MAP_ZOOM to $MAX_MAP_ZOOM",
                "Marker position" to "$MIN_MAP_MARKER_POS to $MAX_MAP_MARKER_POS %",
                "Update interval" to
                    "${MIN_LOCATION_INTERVAL_STEPS * LOCATION_INTERVAL_STEP_MS} to " +
                    "${MAX_LOCATION_INTERVAL_STEPS * LOCATION_INTERVAL_STEP_MS} ms, " +
                    "in steps of $LOCATION_INTERVAL_STEP_MS ms",
                "Minimum distance" to "$MIN_LOCATION_MIN_DISTANCE to $MAX_LOCATION_MIN_DISTANCE m",
            )
        }

    private class PageRow(
        val choices: String,
        val default: String,
    )

    private class Page(
        val rows: Map<String, PageRow>,
        val shapeErrors: List<String>,
    )

    private companion object {
        const val PAGE = "docs/src/content/pages/settings.mdx"

        // The header of the tables that list settings with their choices and default; the Updates and System tables
        // list rows without either and are left out.
        const val SETTINGS_HEADER = "| Setting | What it does | Choices | Default |"
        const val SEPARATOR = "| --- | --- | --- | --- |"
        val BOLD_NAME = Regex("""\*\*(.+)\*\*""")
        val COUNT_WORDS = listOf("No", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten")

        val Boolean.onOff get() = if (this) "On" else "Off"

        // The page's word for the code's default, or the code's own value once the default is another one, so the
        // mismatch reads as both values.
        fun <T> T.shownAs(label: Pair<T, String>): String = if (this == label.first) label.second else "$this"

        fun regularWeight(step: Int) = FemtoWeights.of(step).normal.weight

        fun em(centiEm: Int): String = String.format(Locale.ROOT, "%.2f", centiEm / 100.0)

        // Gradle runs unit tests with the module directory as the working directory.
        fun readPage(): Page {
            val rows = mutableMapOf<String, PageRow>()
            val shapeErrors = mutableListOf<String>()
            var inSettingsTable = false
            File("../$PAGE").readLines().forEachIndexed { index, line ->
                val text = line.trim()
                when {
                    text == SETTINGS_HEADER -> {
                        inSettingsTable = true
                    }

                    !text.startsWith("|") -> {
                        inSettingsTable = false
                    }

                    !inSettingsTable || text == SEPARATOR -> {}

                    else -> {
                        val cells = text
                            .removePrefix("|")
                            .removeSuffix("|")
                            .split("|")
                            .map(String::trim)
                        val name = cells
                            .firstOrNull()
                            ?.let { BOLD_NAME.matchEntire(it) }
                            ?.groupValues
                            ?.get(1)
                        when {
                            cells.size != 4 || name == null -> {
                                shapeErrors += "$PAGE:${index + 1}: a settings row needs four cells and a bold name"
                            }

                            name in rows -> {
                                shapeErrors += "$PAGE:${index + 1}: the row \"$name\" is listed twice"
                            }

                            else -> {
                                rows[name] = PageRow(choices = cells[2], default = cells[3])
                            }
                        }
                    }
                }
            }
            return Page(rows, shapeErrors)
        }
    }
}
