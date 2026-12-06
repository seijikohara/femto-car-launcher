package io.github.seijikohara.femto.ui.settings

import io.github.seijikohara.femto.data.fonts.FontSlot

/**
 * Where Settings rows lead outside the sheet; the host activity resolves each one.
 *
 * Every callback is a required constructor parameter, so a host that forgets one does not compile. The host builds the
 * instance once with `remember`: each field compares by identity, and a rebuilt holder of fresh lambdas would make the
 * whole settings tree recompose. A data class, so a test can `copy` [None] with the one destination it observes.
 */
internal data class SettingsDestinations(
    val openNotificationAccess: () -> Unit,
    val openSystemSettings: () -> Unit,
    val openFontPicker: (FontSlot) -> Unit,
    val openOfflineRegions: () -> Unit,
    val openRoutingData: () -> Unit,
    val openDiagnostics: () -> Unit,
    val openLicenses: () -> Unit,
    val openDocument: (SettingsDocument) -> Unit,
) {
    companion object {
        /** Every destination a no-op: for previews and tests only, never for the host activity. */
        val None = SettingsDestinations({}, {}, {}, {}, {}, {}, {}, {})
    }
}
