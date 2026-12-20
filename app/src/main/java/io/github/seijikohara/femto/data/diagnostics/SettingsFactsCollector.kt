package io.github.seijikohara.femto.data.diagnostics

import android.content.Context
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DisplayPreferences
import io.github.seijikohara.femto.data.display.DisplaySettings
import io.github.seijikohara.femto.data.location.LocationPreferences
import io.github.seijikohara.femto.data.location.LocationSettings
import io.github.seijikohara.femto.data.routing.NavigationPreferences
import io.github.seijikohara.femto.data.routing.NavigationSettings
import io.github.seijikohara.femto.data.routing.RouteRowTime
import io.github.seijikohara.femto.data.update.UpdatePreferences
import io.github.seijikohara.femto.data.update.UpdateSettings
import io.github.seijikohara.femto.data.video.VideoPreferences
import io.github.seijikohara.femto.data.video.VideoSettings
import kotlinx.coroutines.flow.first

/**
 * Dumps every [DisplaySettings], [LocationSettings], [UpdateSettings] and
 * [VideoSettings] field as SETTINGS facts, and every [NavigationSettings]
 * field in a build that offers routing. Labels stay English on the screen as well as in
 * the report: the dump is a debug artifact shared verbatim with the
 * unlocalized Markdown report, where stable machine-greppable wording is the
 * contract. Secrets (tokens, API keys) render only as `set` / `not set` —
 * never their value.
 */
internal class SettingsFactsCollector(
    private val context: Context,
) {
    suspend fun settingsFacts(): SectionPayload.Facts {
        val display = DisplayPreferences(context).settings.first()
        val location = LocationPreferences(context).settings.first()
        val update = UpdatePreferences(context).settings.first()
        val video = VideoPreferences(context).settings.first()
        // A build without routing has none of the features these settings
        // switch, so it reports none of them, as the Map group leaves out its
        // routing facts there.
        val navigation =
            if (context.resources.getBoolean(R.bool.routing_enabled)) {
                navigationSettingsFacts(NavigationPreferences(context).settings.first())
            } else {
                emptyList()
            }
        return SectionPayload.Facts(
            displaySettingsFacts(display) +
                locationSettingsFacts(location) +
                updateSettingsFacts(update) +
                videoSettingsFacts(video) +
                navigation,
        )
    }
}

// Pure and free of any Context so SettingsFactsCompletenessTest can assert on the
// JVM that every DisplaySettings field is dumped (mirrors displayGeometryFacts).
internal fun displaySettingsFacts(display: DisplaySettings): List<DiagnosticFact> =
    listOf(
        entry("Theme mode", display.themeMode.name),
        entry("Accent", display.accentColor.name),
        entry("UI scale", display.uiScale.name),
        entry("Speed unit", display.speedUnit.name),
        entry("Temperature unit", display.temperatureUnit.name),
        entry("Clock", display.clock.name),
        entry("Clock seconds", "${display.showClockSeconds}"),
        entry("Fullscreen", display.fullscreen.name),
        entry("Dock position", display.dockPosition.name),
        entry("Dock width", display.dockWidth.name),
        entry("Driver side", display.driverSide.name),
        entry("Motion tier", display.motionTier.name),
        entry("Orientation", display.orientation.name),
        entry("Keep screen on", "${display.keepScreenOn}"),
        entry("Assistant launch", display.assistantLaunch.name),
        entry("Map backend", display.mapBackend.name),
        entry("Map style", display.mapStyle.name),
        entry("Map schemes", "${display.mapSchemeLight.name} / ${display.mapSchemeDark.name}"),
        entry("Map zoom / tilt", "z${display.mapZoom} / ${display.mapTiltDeg}°"),
        entry("Map north-up", "${display.mapNorthUp}"),
        entry("Map marker position", "${display.mapMarkerPos}"),
        entry("3D buildings / terrain", "${display.map3dBuildings} / ${display.mapTerrain}"),
        entry("Map tile host", display.mapTileHost.ifBlank { "default" }),
        entry("Offline storage limit", display.offlineStorageLimit.name),
        // Set / not set only: the URL may carry a provider key, and the report is made to be shared.
        entry("Map custom style URL", display.mapCustomStyleUrl.secretLabel()),
        entry("Glass blur / tint", "${display.glassBlurRadius} dp / ${display.glassTintScale}%"),
        entry(
            "Glass border / shadow",
            "border ${display.glassShowBorder} / shadow ${display.glassShadowEnabled} " +
                "(${display.glassShadowIntensity}% / ${display.glassShadowSizeDp} dp)",
        ),
        entry(
            "Font size / weight / spacing",
            "${display.fontBaseSizeSp} sp / ${display.fontWeightStep} / ${display.fontLetterSpacingCentiEm}",
        ),
        entry(
            "Panels (calendar / weather / music / info)",
            "${display.showCalendar} / ${display.showWeather} / ${display.showMusic} / ${display.showInfo}",
        ),
        entry("Info card slot", display.infoSlot.name),
        entry("Calendar date only", "${display.calendarDateOnly}"),
        entry("Music spectrum", "${display.musicSpectrum}"),
        entry("Music album / art", "${display.musicShowAlbum} / ${display.musicShowArt}"),
        entry("Google Maps rendering", display.googleMapsRendering.name),
        entry("Google Maps type", display.googleMapsMapType.name),
        entry("Google Maps traffic", "${display.googleMapsTraffic}"),
        entry("Google Maps key", display.googleMapsApiKey.secretLabel()),
        entry("Google Maps map ID", display.googleMapsMapId.secretLabel()),
    )

internal fun locationSettingsFacts(location: LocationSettings): List<DiagnosticFact> =
    listOf(
        entry("Location quality", location.quality.name),
        entry("Location interval", "${location.intervalMillis} ms"),
        entry("Location min distance", "${location.minUpdateDistanceMeters} m"),
        entry("Background ranging", "${location.backgroundRangingEnabled}"),
        entry("Trip auto-reset", location.tripAutoReset.name),
        entry("Track recording", "${location.trackRecordingEnabled}"),
        entry("Track retention", location.trackRetention.name),
    )

// The bookkeeping rides along with the setting: a pending-install record that
// never clears, or an offer that outlived its build, is exactly what a report
// of a stuck update needs to show.
internal fun updateSettingsFacts(update: UpdateSettings): List<DiagnosticFact> =
    listOf(
        entry("Update auto-check", "${update.autoCheck}"),
        entry("Update last check attempt", update.lastCheckAttemptAt?.let(::formatEpochMillis) ?: "never"),
        entry("Update pending install", update.pendingInstallVersionCode?.toString() ?: "none"),
        entry("Update offer", update.offer?.let { "${it.versionName} (${it.versionCode})" } ?: "none"),
        entry("Update prompted", update.promptedVersionCode?.toString() ?: "none"),
        entry("Update skipped", update.skippedVersionCode?.toString() ?: "none"),
        entry("Update refused", update.refusedVersionCode?.toString() ?: "none"),
    )

// The picked file renders as set / not set only: its URI names the user's file,
// and the report is made to be shared.
internal fun videoSettingsFacts(video: VideoSettings): List<DiagnosticFact> =
    listOf(
        entry("Video window", "${video.windowEnabled}"),
        entry("Video hide picture while driving", "${video.hidePictureWhileDriving}"),
        entry("Video file", video.sourceUri.orEmpty().secretLabel()),
    )

internal fun navigationSettingsFacts(navigation: NavigationSettings): List<DiagnosticFact> =
    listOf(
        entry("Reroute automatically", "${navigation.rerouteAutomatically}"),
        entry("Suggest other routes", "${navigation.suggestOtherRoutes}"),
        entry("Restore route after restart", "${navigation.restoreRouteAfterRestart}"),
        entry(
            "Route row time",
            when (navigation.routeRowTime) {
                RouteRowTime.ARRIVAL -> "arrival time"
                RouteRowTime.REMAINING -> "time remaining"
            },
        ),
        entry("Vehicle on the route line", "${navigation.vehicleOnRouteLine}"),
        entry("Turn card", "${navigation.turnCard}"),
        entry("Turn card next after", "${navigation.turnCardNextAfter}"),
        entry("Turn card straight", "${navigation.turnCardStraight}"),
        entry("Spoken prompts", "${navigation.spokenPrompts}"),
    )

private fun entry(
    label: String,
    value: String,
): DiagnosticFact = DiagnosticFact(label, FactValue.Text(value))

private fun String.secretLabel(): String = if (isBlank()) "not set" else "set"
