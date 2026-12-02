package io.github.seijikohara.femto.ui.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import io.github.seijikohara.femto.data.fonts.FontSlot
import io.github.seijikohara.femto.ui.assistant.AssistantSheet
import io.github.seijikohara.femto.ui.common.ModalSheetHost
import io.github.seijikohara.femto.ui.diagnostics.DiagnosticsSheet
import io.github.seijikohara.femto.ui.fontpicker.FontPickerSheet
import io.github.seijikohara.femto.ui.launch.ExternalIntents
import io.github.seijikohara.femto.ui.licenses.LicensesSheet
import io.github.seijikohara.femto.ui.offlinemap.OfflineRegionsSheet
import io.github.seijikohara.femto.ui.routingdata.RoutingDataSheet
import io.github.seijikohara.femto.ui.settings.SettingsDestinations
import io.github.seijikohara.femto.ui.settings.SettingsSheet

/**
 * Hold which of the launcher's modal sheets are open. The dashboard stays
 * composed; the assistant and settings are bottom-sheet overlays that slide up
 * over it, and the font picker, saved map regions, routing data, diagnostics
 * and licenses open over settings. The app launcher is a maximize panel inside
 * the dashboard, not a sheet.
 *
 * [Saver] keeps every sheet flag across an activity recreation;
 * [settingsStartsUpdate] stays out of it.
 */
internal class LauncherSheetsState {
    var showAssistant by mutableStateOf(false)
    var showSettings by mutableStateOf(false)

    // Whether the open settings sheet came from the update prompt's
    // "Update": it opens on Updates and starts the one-tap update
    // there. Kept out of the saved state, so a recreated activity
    // reopens the sheet without starting the update a second time.
    var settingsStartsUpdate by mutableStateOf(false)

    // The font picker opens over settings for one slot at a time; null = closed.
    var fontPickerSlot by mutableStateOf<FontSlot?>(null)

    // The saved map regions open over settings, like the font picker.
    var showOfflineRegions by mutableStateOf(false)

    // The routing data opens over settings, like the saved map regions.
    var showRoutingData by mutableStateOf(false)

    // Diagnostics opens over settings, like the font picker.
    var showDiagnostics by mutableStateOf(false)

    // The open-source licenses sheet opens over settings, like diagnostics.
    var showLicenses by mutableStateOf(false)

    val anyOpen: Boolean
        get() =
            showAssistant ||
                showSettings ||
                fontPickerSlot != null ||
                showOfflineRegions ||
                showRoutingData ||
                showDiagnostics ||
                showLicenses

    fun closeAll() {
        showAssistant = false
        showSettings = false
        fontPickerSlot = null
        showOfflineRegions = false
        showRoutingData = false
        showDiagnostics = false
        showLicenses = false
    }

    companion object {
        val Saver: Saver<LauncherSheetsState, Any> =
            listSaver(
                save = { state ->
                    listOf(
                        state.showAssistant,
                        state.showSettings,
                        state.fontPickerSlot,
                        state.showOfflineRegions,
                        state.showRoutingData,
                        state.showDiagnostics,
                        state.showLicenses,
                    )
                },
                restore = { saved ->
                    LauncherSheetsState().apply {
                        showAssistant = saved[0] as Boolean
                        showSettings = saved[1] as Boolean
                        fontPickerSlot = saved[2] as FontSlot?
                        showOfflineRegions = saved[3] as Boolean
                        showRoutingData = saved[4] as Boolean
                        showDiagnostics = saved[5] as Boolean
                        showLicenses = saved[6] as Boolean
                    }
                },
            )
    }
}

/**
 * Compose every open sheet of [state]. The sheets that open over settings come
 * after it, so their windows stack above the settings window.
 */
@Composable
internal fun LauncherSheetHost(
    state: LauncherSheetsState,
    destinations: SettingsDestinations,
    intents: ExternalIntents,
    fullscreen: Boolean,
) {
    // Every sheet is hosted at the platform density so adjusting UI scale
    // or font size cannot rebuild the open sheet's window — see
    // ModalSheetHost.
    ModalSheetHost {
        if (state.showAssistant) {
            AssistantSheet(
                onLaunchOption = { option ->
                    intents.launchAssistantOption(option)
                    state.showAssistant = false
                },
                onSubmitQuery = { query ->
                    intents.submitVoiceQuery(query)
                    state.showAssistant = false
                },
                onDismiss = { state.showAssistant = false },
                fullscreen = fullscreen,
            )
        }
        if (state.showSettings) {
            SettingsSheet(
                destinations = destinations,
                onDismiss = { state.showSettings = false },
                fullscreen = fullscreen,
                startUpdate = state.settingsStartsUpdate,
            )
        }
        state.fontPickerSlot?.let { slot ->
            FontPickerSheet(
                slot = slot,
                onDismiss = { state.fontPickerSlot = null },
                fullscreen = fullscreen,
            )
        }
        if (state.showOfflineRegions) {
            OfflineRegionsSheet(
                onDismiss = { state.showOfflineRegions = false },
                fullscreen = fullscreen,
            )
        }
        if (state.showRoutingData) {
            RoutingDataSheet(
                onDismiss = { state.showRoutingData = false },
                fullscreen = fullscreen,
            )
        }
        if (state.showDiagnostics) {
            DiagnosticsSheet(
                onDismiss = { state.showDiagnostics = false },
                fullscreen = fullscreen,
            )
        }
        if (state.showLicenses) {
            LicensesSheet(
                onDismiss = { state.showLicenses = false },
                fullscreen = fullscreen,
            )
        }
    }
}
