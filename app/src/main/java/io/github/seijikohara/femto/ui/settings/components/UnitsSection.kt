package io.github.seijikohara.femto.ui.settings.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.ClockSetting
import io.github.seijikohara.femto.data.display.SpeedUnitSetting
import io.github.seijikohara.femto.data.display.TemperatureUnitSetting
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.bidiIsolated
import io.github.seijikohara.femto.ui.locale.label
import io.github.seijikohara.femto.ui.settings.SettingsAction
import io.github.seijikohara.femto.ui.settings.SettingsUiState

// The Units category's rows; see AppearanceSection's header comment on why
// there is no title / reset wiring here.
@Composable
internal fun UnitsSection(
    uiState: SettingsUiState,
    onAction: (SettingsAction) -> Unit,
    modifier: Modifier = Modifier,
) = SettingsGroup(modifier = modifier) {
    item { shapes ->
        ChoiceRow(
            title = stringResource(R.string.settings_group_speed),
            options =
                listOf(
                    SpeedUnitSetting.AUTO to stringResource(R.string.settings_option_auto),
                    SpeedUnitSetting.KILOMETERS to SpeedUnit.KILOMETERS_PER_HOUR.label(),
                    SpeedUnitSetting.MILES to SpeedUnit.MILES_PER_HOUR.label(),
                ),
            selected = uiState.display.speedUnit,
            onSelect = { onAction(SettingsAction.SetSpeedUnit(it)) },
            shapes = shapes,
        )
    }
    item { shapes ->
        ChoiceRow(
            title = stringResource(R.string.settings_group_temperature),
            options =
                listOf(
                    TemperatureUnitSetting.AUTO to stringResource(R.string.settings_option_auto),
                    TemperatureUnitSetting.CELSIUS to TemperatureUnit.CELSIUS.label().bidiIsolated(),
                    TemperatureUnitSetting.FAHRENHEIT to
                        TemperatureUnit.FAHRENHEIT.label().bidiIsolated(),
                ),
            selected = uiState.display.temperatureUnit,
            onSelect = { onAction(SettingsAction.SetTemperatureUnit(it)) },
            shapes = shapes,
        )
    }
    item { shapes ->
        ChoiceRow(
            title = stringResource(R.string.settings_group_clock),
            options =
                listOf(
                    ClockSetting.AUTO to stringResource(R.string.settings_option_auto),
                    ClockSetting.TWELVE_HOUR to stringResource(R.string.settings_clock_12),
                    ClockSetting.TWENTY_FOUR_HOUR to stringResource(R.string.settings_clock_24),
                ),
            selected = uiState.display.clock,
            onSelect = { onAction(SettingsAction.SetClock(it)) },
            shapes = shapes,
        )
    }
    item { shapes ->
        SwitchRow(
            title = stringResource(R.string.settings_group_clock_seconds),
            checked = uiState.display.showClockSeconds,
            onCheckedChange = { onAction(SettingsAction.SetShowClockSeconds(it)) },
            shapes = shapes,
        )
    }
}
