package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.display.MapColorScheme
import io.github.seijikohara.femto.data.display.MapStyleSetting
import io.github.seijikohara.femto.ui.home.components.MapConfig

internal const val OVERRIDE_TILE_HOST = "https://tiles.example.test"

// Both schemes on the user's hosted style, in the light context.
internal fun customStyleConfig(url: String) =
    MapConfig(
        style = MapStyleSetting.LIGHT,
        schemeLight = MapColorScheme.CUSTOM,
        schemeDark = MapColorScheme.CUSTOM,
        customStyleUrl = url,
    )

internal const val FIRST_STYLE_URL = "https://styles.example.test/first/style.json"
internal const val SECOND_STYLE_URL = "https://styles.example.test/second/style.json"
