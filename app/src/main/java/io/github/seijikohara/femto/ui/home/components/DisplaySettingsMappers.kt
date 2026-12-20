package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.display.DisplaySettings
import io.github.seijikohara.femto.ui.common.GlassConfig

/** Return the live map's configuration held in these display settings. */
internal fun DisplaySettings.toMapConfig(): MapConfig =
    MapConfig(
        style = mapStyle,
        schemeLight = mapSchemeLight,
        schemeDark = mapSchemeDark,
        tiltDeg = mapTiltDeg,
        zoom = mapZoom,
        northUp = mapNorthUp,
        markerPos = mapMarkerPos,
        buildings3d = map3dBuildings,
        terrain = mapTerrain,
        backend = mapBackend,
        googleMapsApiKey = googleMapsApiKey,
        googleMapsMapId = googleMapsMapId,
        googleMapsRendering = googleMapsRendering,
        googleMapsMapType = googleMapsMapType,
        googleMapsTraffic = googleMapsTraffic,
        tileHostOverride = mapTileHost,
        customStyleUrl = mapCustomStyleUrl,
    )

/** Return which dashboard panels these display settings show. */
internal fun DisplaySettings.toPanelVisibility(): PanelVisibility =
    PanelVisibility(
        calendar = showCalendar,
        weather = showWeather,
        music = showMusic,
        info = showInfo,
        infoSlot = infoSlot,
    )

/** Return the glass panels' look held in these display settings. */
internal fun DisplaySettings.toGlassConfig(): GlassConfig =
    GlassConfig(
        blurRadius = glassBlurRadius.dp,
        tintScale = glassTintScale,
        showBorder = glassShowBorder,
        shadowEnabled = glassShadowEnabled,
        shadowIntensity = glassShadowIntensity,
        shadowSize = glassShadowSizeDp.dp,
    )
