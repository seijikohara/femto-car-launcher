package io.github.seijikohara.femto.ui.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.AccentColor
import io.github.seijikohara.femto.data.display.MapBackend
import io.github.seijikohara.femto.data.display.MapColorScheme
import io.github.seijikohara.femto.data.display.MapStyleSetting
import io.github.seijikohara.femto.data.display.ThemeMode
import io.github.seijikohara.femto.data.fonts.FontSlot
import io.github.seijikohara.femto.ui.locale.asciiStringResource
import io.github.seijikohara.femto.ui.settings.SettingsAction
import io.github.seijikohara.femto.ui.settings.SettingsUiState
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MAX_FONT_SIZE
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MAX_FONT_SPACING
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MAX_FONT_WEIGHT_STEP
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MAX_GLASS_BLUR
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MAX_GLASS_OPACITY
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MAX_GLASS_SHADOW_INTENSITY
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MAX_GLASS_SHADOW_SIZE
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MIN_FONT_SIZE
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MIN_FONT_SPACING
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MIN_FONT_WEIGHT_STEP
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MIN_GLASS_BLUR
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MIN_GLASS_OPACITY
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MIN_GLASS_SHADOW_INTENSITY
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MIN_GLASS_SHADOW_SIZE
import io.github.seijikohara.femto.ui.theme.DynamicAccentSweep
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoWeights
import io.github.seijikohara.femto.ui.theme.LocalFemtoDarkTheme
import io.github.seijikohara.femto.ui.theme.accentSeedColor

// Denominator that converts the persisted centi-em letter-spacing step into the
// em value shown on the row (e.g. 8 -> 0.08 em).
private const val CENTI_EM_PER_EM = 100f

// The Appearance category's rows: the detail-pane title and reset affordance
// are owned by the shared master-detail wrapper (see SettingsCategoryId,
// SettingsScreen), not this composable.
@Composable
internal fun AppearanceSection(
    uiState: SettingsUiState,
    onAction: (SettingsAction) -> Unit,
    onOpenFontPicker: (FontSlot) -> Unit,
    modifier: Modifier = Modifier,
) = Column(modifier = modifier) {
    var showStyleUrlDialog by remember { mutableStateOf(false) }
    // Light scheme applies for AUTO + LIGHT, Dark scheme for AUTO + DARK. AUTO
    // can use either (the system theme decides), so AUTO shows both; a fixed
    // LIGHT / DARK hides the scheme it never uses. Only the OpenStreetMap
    // backend draws these independent colour schemes: STANDARD is the bundled
    // default palette, ACCENT the adaptive accent-tinted one, the rest fixed
    // OpenFreeMap.
    val osm = uiState.display.mapBackend == MapBackend.OSM
    val lightSchemeShown = osm && uiState.display.mapStyle != MapStyleSetting.DARK
    val darkSchemeShown = osm && uiState.display.mapStyle != MapStyleSetting.LIGHT
    // The one URL both CUSTOM choices load. Shown while a VISIBLE scheme row is
    // on CUSTOM so the field sits right under the choice that needs it — a
    // stale CUSTOM on the side the Match setting hides must not leave a Style
    // URL row with no choice above it.
    val customSelected =
        (lightSchemeShown && uiState.display.mapSchemeLight == MapColorScheme.CUSTOM) ||
            (darkSchemeShown && uiState.display.mapSchemeDark == MapColorScheme.CUSTOM)
    SettingsGroup {
        item { shapes ->
            ChoiceRow(
                title = stringResource(R.string.settings_group_theme),
                options =
                    listOf(
                        ThemeMode.SYSTEM to stringResource(R.string.settings_option_auto),
                        ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                        ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
                    ),
                selected = uiState.display.themeMode,
                onSelect = { onAction(SettingsAction.SetThemeMode(it)) },
                shapes = shapes,
            )
        }
        item { shapes ->
            AccentRow(
                selected = uiState.display.accentColor,
                onSelect = { onAction(SettingsAction.SetAccentColor(it)) },
                shapes = shapes,
            )
        }
    }
    SettingsGroup(header = stringResource(R.string.settings_subheader_map_color)) {
        item { shapes ->
            MapThemeMatchRow(
                mapStyle = uiState.display.mapStyle,
                onSelect = { onAction(SettingsAction.SetMapStyle(it)) },
                shapes = shapes,
            )
        }
        // The plain Light / Dark override that turning the Match switch off reveals.
        animatedItem(visible = uiState.display.mapStyle != MapStyleSetting.AUTO) { shapes ->
            ChoiceRow(
                title = stringResource(R.string.settings_group_map_style),
                options =
                    listOf(
                        MapStyleSetting.LIGHT to stringResource(R.string.settings_theme_light),
                        MapStyleSetting.DARK to stringResource(R.string.settings_theme_dark),
                    ),
                selected = uiState.display.mapStyle,
                onSelect = { onAction(SettingsAction.SetMapStyle(it)) },
                shapes = shapes,
            )
        }
        animatedItem(visible = lightSchemeShown) { shapes ->
            ChoiceRow(
                title = stringResource(R.string.settings_group_map_scheme_light),
                options =
                    listOf(
                        MapColorScheme.STANDARD to stringResource(R.string.settings_map_scheme_standard),
                        MapColorScheme.ACCENT to stringResource(R.string.settings_map_scheme_accent),
                        MapColorScheme.POSITRON to stringResource(R.string.settings_map_scheme_positron),
                        MapColorScheme.BRIGHT to stringResource(R.string.settings_map_scheme_bright),
                        MapColorScheme.LIBERTY to stringResource(R.string.settings_map_scheme_liberty),
                        MapColorScheme.CUSTOM to stringResource(R.string.settings_map_scheme_custom),
                    ),
                selected = uiState.display.mapSchemeLight,
                onSelect = { onAction(SettingsAction.SetMapSchemeLight(it)) },
                shapes = shapes,
            )
        }
        animatedItem(visible = darkSchemeShown) { shapes ->
            ChoiceRow(
                title = stringResource(R.string.settings_group_map_scheme_dark),
                options =
                    listOf(
                        MapColorScheme.STANDARD to stringResource(R.string.settings_map_scheme_standard),
                        MapColorScheme.ACCENT to stringResource(R.string.settings_map_scheme_accent),
                        MapColorScheme.DARK_MATTER to
                            stringResource(R.string.settings_map_scheme_dark_matter),
                        MapColorScheme.DARK to stringResource(R.string.settings_map_scheme_dark),
                        MapColorScheme.FIORD to stringResource(R.string.settings_map_scheme_fiord),
                        MapColorScheme.CUSTOM to stringResource(R.string.settings_map_scheme_custom),
                    ),
                selected = uiState.display.mapSchemeDark,
                onSelect = { onAction(SettingsAction.SetMapSchemeDark(it)) },
                shapes = shapes,
            )
        }
        animatedItem(visible = customSelected) { shapes ->
            DrillInRow(
                title = stringResource(R.string.settings_map_custom_style_url),
                summary = mapCustomStyleUrlSummary(uiState.display.mapCustomStyleUrl),
                onClick = { showStyleUrlDialog = true },
                shapes = shapes,
            )
        }
    }
    // A sibling of the rows, as in MapSection.
    if (showStyleUrlDialog) {
        TextEntryDialog(
            title = stringResource(R.string.settings_map_custom_style_url),
            hint = stringResource(R.string.settings_map_custom_style_url_hint),
            initialValue = uiState.display.mapCustomStyleUrl,
            saveLabel = stringResource(R.string.settings_map_custom_style_url_save),
            clearLabel = stringResource(R.string.settings_map_custom_style_url_clear),
            onSave = {
                onAction(SettingsAction.SetMapCustomStyleUrl(it))
                showStyleUrlDialog = false
            },
            onClear = {
                onAction(SettingsAction.ClearMapCustomStyleUrl)
                showStyleUrlDialog = false
            },
            onDismiss = { showStyleUrlDialog = false },
            isValid = ::isHttpsUrl,
            flagsInvalid = true,
        )
    }
    SettingsGroup(header = stringResource(R.string.settings_subheader_glass)) {
        item { shapes ->
            SliderRow(
                title = stringResource(R.string.settings_group_glass_blur),
                valueLabel = asciiStringResource(R.string.settings_glass_blur_value, uiState.display.glassBlurRadius),
                value = uiState.display.glassBlurRadius,
                range = MIN_GLASS_BLUR..MAX_GLASS_BLUR,
                onValueChange = { onAction(SettingsAction.SetGlassBlurRadius(it)) },
                shapes = shapes,
            )
        }
        item { shapes ->
            SliderRow(
                title = stringResource(R.string.settings_group_glass_opacity),
                valueLabel = asciiStringResource(R.string.settings_glass_opacity_value, uiState.display.glassTintScale),
                value = uiState.display.glassTintScale,
                range = MIN_GLASS_OPACITY..MAX_GLASS_OPACITY,
                onValueChange = { onAction(SettingsAction.SetGlassTintScale(it)) },
                shapes = shapes,
            )
        }
        item { shapes ->
            SwitchRow(
                title = stringResource(R.string.settings_group_glass_border),
                checked = uiState.display.glassShowBorder,
                onCheckedChange = { onAction(SettingsAction.SetGlassShowBorder(it)) },
                shapes = shapes,
            )
        }
        item { shapes ->
            SwitchRow(
                title = stringResource(R.string.settings_group_glass_shadow),
                checked = uiState.display.glassShadowEnabled,
                onCheckedChange = { onAction(SettingsAction.SetGlassShadowEnabled(it)) },
                shapes = shapes,
            )
        }
        // The intensity / size sliders only apply while the shadow is on; gate them
        // like the map-scheme rows above so inert controls do not clutter the sheet.
        animatedItem(visible = uiState.display.glassShadowEnabled) { shapes ->
            SliderRow(
                title = stringResource(R.string.settings_group_glass_shadow_intensity),
                valueLabel =
                    asciiStringResource(
                        R.string.settings_glass_shadow_intensity_value,
                        uiState.display.glassShadowIntensity,
                    ),
                value = uiState.display.glassShadowIntensity,
                range = MIN_GLASS_SHADOW_INTENSITY..MAX_GLASS_SHADOW_INTENSITY,
                onValueChange = { onAction(SettingsAction.SetGlassShadowIntensity(it)) },
                shapes = shapes,
            )
        }
        animatedItem(visible = uiState.display.glassShadowEnabled) { shapes ->
            SliderRow(
                title = stringResource(R.string.settings_group_glass_shadow_size),
                valueLabel =
                    asciiStringResource(R.string.settings_glass_shadow_size_value, uiState.display.glassShadowSizeDp),
                value = uiState.display.glassShadowSizeDp,
                range = MIN_GLASS_SHADOW_SIZE..MAX_GLASS_SHADOW_SIZE,
                onValueChange = { onAction(SettingsAction.SetGlassShadowSizeDp(it)) },
                shapes = shapes,
            )
        }
    }
    SettingsGroup(header = stringResource(R.string.settings_subheader_fonts)) {
        item { shapes ->
            DrillInRow(
                title = stringResource(R.string.settings_group_font_latin),
                summary = uiState.latinFont ?: stringResource(R.string.settings_font_system),
                onClick = { onOpenFontPicker(FontSlot.LATIN) },
                shapes = shapes,
            )
        }
        item { shapes ->
            DrillInRow(
                title = stringResource(R.string.settings_group_font_cjk),
                summary = uiState.cjkFont ?: stringResource(R.string.settings_font_system),
                onClick = { onOpenFontPicker(FontSlot.CJK) },
                shapes = shapes,
            )
        }
        item { shapes ->
            SliderRow(
                title = stringResource(R.string.settings_group_font_size),
                valueLabel = asciiStringResource(R.string.settings_font_size_value, uiState.display.fontBaseSizeSp),
                value = uiState.display.fontBaseSizeSp,
                range = MIN_FONT_SIZE..MAX_FONT_SIZE,
                onValueChange = { onAction(SettingsAction.SetFontBaseSizeSp(it)) },
                shapes = shapes,
            )
        }
        item { shapes ->
            SliderRow(
                title = stringResource(R.string.settings_group_font_weight),
                // Show the resulting body (normal-tier) weight number, resolved through the
                // same FemtoWeights.of ladder the theme applies, rather than re-deriving it.
                valueLabel =
                    asciiStringResource(
                        R.string.settings_font_weight_value,
                        FemtoWeights.of(uiState.display.fontWeightStep).normal.weight,
                    ),
                value = uiState.display.fontWeightStep,
                range = MIN_FONT_WEIGHT_STEP..MAX_FONT_WEIGHT_STEP,
                onValueChange = { onAction(SettingsAction.SetFontWeightStep(it)) },
                shapes = shapes,
            )
        }
        item { shapes ->
            SliderRow(
                title = stringResource(R.string.settings_group_font_spacing),
                valueLabel =
                    asciiStringResource(
                        R.string.settings_font_spacing_value,
                        uiState.display.fontLetterSpacingCentiEm / CENTI_EM_PER_EM,
                    ),
                value = uiState.display.fontLetterSpacingCentiEm,
                range = MIN_FONT_SPACING..MAX_FONT_SPACING,
                onValueChange = { onAction(SettingsAction.SetFontLetterSpacingCentiEm(it)) },
                shapes = shapes,
            )
        }
    }
}

// Theme stays the one primary light/dark control; this is the map's secondary,
// clearly-subordinate override. Checked (the default) means mapStyle == AUTO,
// which already follows the app's resolved theme (LocalFemtoDarkTheme). Turning
// it off freezes the map at whatever the app currently renders (no visual jump at
// the instant of toggling) and reveals the plain Light/Dark choice below it for
// further manual override.
@Composable
private fun MapThemeMatchRow(
    mapStyle: MapStyleSetting,
    onSelect: (MapStyleSetting) -> Unit,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
) {
    val appIsDark = LocalFemtoDarkTheme.current
    SwitchRow(
        title = stringResource(R.string.settings_map_match_theme),
        summary = stringResource(R.string.settings_map_match_theme_desc),
        checked = mapStyle == MapStyleSetting.AUTO,
        onCheckedChange = { matchTheme ->
            onSelect(
                when {
                    matchTheme -> MapStyleSetting.AUTO
                    appIsDark -> MapStyleSetting.DARK
                    else -> MapStyleSetting.LIGHT
                },
            )
        },
        shapes = shapes,
        modifier = modifier,
    )
}

// The accent picker: a title over a horizontally-scrolling row of color swatches.
// Selecting a swatch applies its seed immediately, so the picker (and the whole
// app) recolors live. DYNAMIC keeps Material You wallpaper color.
@Composable
private fun AccentRow(
    selected: AccentColor,
    onSelect: (AccentColor) -> Unit,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
) = SettingsSegment(shapes = shapes, modifier = modifier) {
    SegmentTitle(title = stringResource(R.string.settings_group_accent))
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AccentColor.entries.forEach { accent ->
            AccentSwatch(
                accent = accent,
                selected = accent == selected,
                onClick = { onSelect(accent) },
            )
        }
    }
}

// One accent swatch: a >= MinTouchTarget tap target around a circular color chip.
// A preset shows its seed; DYNAMIC shows a sweep gradient to read as "automatic".
// The selected chip grows and gains an onSurface ring (color-agnostic, unlike a
// tinted check that could vanish on a light seed).
@Composable
private fun AccentSwatch(
    accent: AccentColor,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(accent.labelRes())
    val seed = accent.accentSeedColor()
    val ringColor =
        if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier =
            modifier
                .size(FemtoDimens.MinTouchTarget)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        val fill =
            if (seed != null) {
                Modifier.background(seed)
            } else {
                Modifier.background(Brush.sweepGradient(DynamicAccentSweep))
            }
        Box(
            modifier =
                Modifier
                    .size(if (selected) 44.dp else 38.dp)
                    .clip(CircleShape)
                    .then(fill)
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = ringColor,
                        shape = CircleShape,
                    ),
        )
    }
}

// The human-readable label for an accent, used as each swatch's content
// description (the swatches are color-only, so they need an accessible name).
private fun AccentColor.labelRes(): Int =
    when (this) {
        AccentColor.DYNAMIC -> R.string.settings_accent_dynamic
        AccentColor.BLUE -> R.string.settings_accent_blue
        AccentColor.TEAL -> R.string.settings_accent_teal
        AccentColor.GREEN -> R.string.settings_accent_green
        AccentColor.AMBER -> R.string.settings_accent_amber
        AccentColor.ORANGE -> R.string.settings_accent_orange
        AccentColor.RED -> R.string.settings_accent_red
        AccentColor.VIOLET -> R.string.settings_accent_violet
        AccentColor.PINK -> R.string.settings_accent_pink
    }

@Composable
private fun mapCustomStyleUrlSummary(url: String): String =
    styleUrlShownPartOrNull(url)
        ?.let { stringResource(R.string.settings_map_custom_style_url_set, it) }
        ?: stringResource(R.string.settings_map_custom_style_url_unset)
