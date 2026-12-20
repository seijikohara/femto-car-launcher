package io.github.seijikohara.femto.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/**
 * The warning colour: an orange between the scheme's `error` red and its content colours.
 *
 * Material 3 has no warning role, and the nearest stand-in, `tertiary`, follows the wallpaper or the accent: on a
 * dark dynamic scheme it often comes out as a pale tint a driver cannot tell from plain text at a glance. A warning
 * has to read as "attention" in every scheme, so its colour is curated, one tone per theme, each with enough
 * contrast on the card surfaces of its theme.
 */
private val DarkWarning = Color(0xFFFFA24C)
private val LightWarning = Color(0xFFB85400)

/**
 * The warning colour for the current theme. Reads [LocalFemtoDarkTheme] (not `isSystemInDarkTheme()`), so it
 * follows the rendered theme when the user forces a ThemeMode in Settings.
 */
@Composable
@ReadOnlyComposable
internal fun warningColor(): Color = if (LocalFemtoDarkTheme.current) DarkWarning else LightWarning
