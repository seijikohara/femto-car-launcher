package io.github.seijikohara.femto.ui.settings.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.AssistantLaunchSetting
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DockWidth
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.data.display.FullscreenSetting
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.data.display.OrientationSetting
import io.github.seijikohara.femto.data.display.UiScale
import io.github.seijikohara.femto.ui.settings.SettingsAction
import io.github.seijikohara.femto.ui.settings.SettingsUiState

// The Screen category's rows; see AppearanceSection's header comment on why
// there is no title / reset wiring here.
@Composable
internal fun ScreenSection(
    uiState: SettingsUiState,
    onAction: (SettingsAction) -> Unit,
    modifier: Modifier = Modifier,
) = SettingsGroup(modifier = modifier) {
    item { shapes ->
        SliderRow(
            title = stringResource(R.string.settings_group_ui_scale),
            valueLabel = stringResource(uiState.display.uiScale.labelRes()),
            value = UiScale.entries.indexOf(uiState.display.uiScale),
            range = 0..UiScale.entries.lastIndex,
            onValueChange = { onAction(SettingsAction.SetUiScale(UiScale.entries[it])) },
            shapes = shapes,
        )
    }
    item { shapes ->
        ChoiceRow(
            title = stringResource(R.string.settings_group_orientation),
            options =
                listOf(
                    OrientationSetting.AUTO to stringResource(R.string.settings_option_auto),
                    OrientationSetting.LANDSCAPE to stringResource(R.string.settings_orientation_landscape),
                    OrientationSetting.PORTRAIT to stringResource(R.string.settings_orientation_portrait),
                ),
            selected = uiState.display.orientation,
            onSelect = { onAction(SettingsAction.SetOrientation(it)) },
            shapes = shapes,
        )
    }
    // The whole dashboard layout (floating cards, clock, speed reserve, self-marker)
    // anchors to the driver's side, and the map controls go opposite the cards, so
    // the row sits with the other whole-screen layout choices.
    item { shapes ->
        ChoiceRow(
            title = stringResource(R.string.settings_group_driver_side),
            options =
                listOf(
                    DriverSide.RIGHT to stringResource(R.string.settings_driver_side_right),
                    DriverSide.LEFT to stringResource(R.string.settings_driver_side_left),
                ),
            selected = uiState.display.driverSide,
            onSelect = { onAction(SettingsAction.SetDriverSide(it)) },
            shapes = shapes,
        )
    }
    item { shapes ->
        SwitchRow(
            title = stringResource(R.string.settings_group_fullscreen),
            checked = uiState.display.fullscreen == FullscreenSetting.ON,
            onCheckedChange = { onAction(SettingsAction.SetFullscreen(it.toFullscreen())) },
            shapes = shapes,
        )
    }
    item { shapes ->
        SwitchRow(
            title = stringResource(R.string.settings_keep_screen_on),
            checked = uiState.display.keepScreenOn,
            onCheckedChange = { onAction(SettingsAction.SetKeepScreenOn(it)) },
            shapes = shapes,
        )
    }
    item { shapes ->
        ChoiceRow(
            title = stringResource(R.string.settings_group_dock_position),
            options =
                listOf(
                    DockPosition.BOTTOM to stringResource(R.string.settings_dock_bottom),
                    DockPosition.TOP to stringResource(R.string.settings_dock_top),
                    DockPosition.LEFT to stringResource(R.string.settings_dock_left),
                    DockPosition.RIGHT to stringResource(R.string.settings_dock_right),
                ),
            selected = uiState.display.dockPosition,
            onSelect = { onAction(SettingsAction.SetDockPosition(it)) },
            shapes = shapes,
        )
    }
    // Only the horizontal bar has two widths; a rail is a fixed thickness and
    // ignores the setting, so the row is hidden there rather than left as a
    // control that does nothing — the same gating MapSection gives its
    // backend-specific rows. The stored choice is untouched meanwhile, so moving
    // the dock back to a bar edge restores it.
    //
    // Compact means "pill where it fits" — a bar too narrow for the pill still
    // draws extended, since the pill would clip its end buttons (see DockWidth).
    animatedItem(visible = uiState.display.dockPosition.hostsHorizontalBar) { shapes ->
        ChoiceRow(
            title = stringResource(R.string.settings_group_dock_width),
            options =
                listOf(
                    DockWidth.COMPACT to stringResource(R.string.settings_dock_width_compact),
                    DockWidth.EXTENDED to stringResource(R.string.settings_dock_width_extended),
                ),
            selected = uiState.display.dockWidth,
            onSelect = { onAction(SettingsAction.SetDockWidth(it)) },
            shapes = shapes,
        )
    }
    // The whole read-only cluster, in one switch. Per-indicator visibility stays
    // on the dock's own long-press menu — a second surface for it here could
    // disagree with the hidden set both of them write. This row is also the only
    // way back once every indicator is hidden and there is nothing left to
    // long-press, which is why it sits beside Reset dock.
    item { shapes ->
        SwitchRow(
            title = stringResource(R.string.settings_group_dock_status),
            checked = uiState.dockStatusVisible,
            onCheckedChange = { onAction(SettingsAction.SetDockStatusVisible(it)) },
            shapes = shapes,
            summary = stringResource(R.string.settings_dock_status_summary),
        )
    }
    // Restores the dock's own nav/status order + hidden sets (a separate
    // DockPreferences store, not this section's DisplaySettings fields), so it
    // is a standalone action rather than folded into the Screen category's
    // whole-section reset — see SettingsAction.ResetDock.
    item { shapes ->
        ResetRow(
            onConfirm = { onAction(SettingsAction.ResetDock) },
            shapes = shapes,
            title = stringResource(R.string.settings_reset_dock),
            confirmTitle = stringResource(R.string.settings_reset_dock_confirm_title),
            confirmMessage = stringResource(R.string.settings_reset_dock_confirm_message),
        )
    }
    item { shapes ->
        ChoiceRow(
            title = stringResource(R.string.settings_group_assistant),
            options =
                listOf(
                    AssistantLaunchSetting.SYSTEM to stringResource(R.string.settings_assistant_system),
                    AssistantLaunchSetting.IN_APP to stringResource(R.string.settings_assistant_in_app),
                ),
            selected = uiState.display.assistantLaunch,
            onSelect = { onAction(SettingsAction.SetAssistantLaunch(it)) },
            shapes = shapes,
        )
    }
    item { shapes ->
        ChoiceRow(
            title = stringResource(R.string.settings_group_motion),
            options =
                listOf(
                    MotionTier.STANDARD to stringResource(R.string.settings_motion_standard),
                    MotionTier.REDUCED to stringResource(R.string.settings_motion_reduced),
                    MotionTier.OFF to stringResource(R.string.settings_motion_off),
                ),
            selected = uiState.display.motionTier,
            onSelect = { onAction(SettingsAction.SetMotionTier(it)) },
            shapes = shapes,
        )
    }
}

private fun Boolean.toFullscreen(): FullscreenSetting = if (this) FullscreenSetting.ON else FullscreenSetting.OFF

// The human-readable label for a display-size step, shown as the slider's current
// value (the row title already reads "Display size", so this names only the step).
private fun UiScale.labelRes(): Int =
    when (this) {
        UiScale.SMALL -> R.string.settings_ui_scale_small
        UiScale.COMPACT -> R.string.settings_ui_scale_compact
        UiScale.MEDIUM -> R.string.settings_ui_scale_medium
        UiScale.COMFORTABLE -> R.string.settings_ui_scale_comfortable
        UiScale.LARGE -> R.string.settings_ui_scale_large
    }
