package io.github.seijikohara.femto.ui.host

import androidx.compose.runtime.saveable.SaverScope
import io.github.seijikohara.femto.data.fonts.FontSlot
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Each of the launcher's seven sheets, one at a time: [LauncherSheetsState.anyOpen] reports it, `closeAll` closes it,
 * and a save-and-restore round trip through [LauncherSheetsState.Saver] (an activity recreation) brings back exactly
 * the open sheet.
 */
@RunWith(Parameterized::class)
internal class LauncherSheetsStateTest(
    private val sheet: String,
    private val open: (LauncherSheetsState) -> Unit,
    private val isOpen: (LauncherSheetsState) -> Boolean,
) {
    @Test
    fun `anyOpen is true while only this sheet is open`() {
        val state = LauncherSheetsState().also(open)

        assertTrue(state.anyOpen, sheet)
    }

    @Test
    fun `closeAll closes this sheet`() {
        val state = LauncherSheetsState().also(open)

        state.closeAll()

        assertFalse(isOpen(state), sheet)
    }

    @Test
    fun `a round trip through the saver brings back exactly this sheet`() {
        val state = LauncherSheetsState().also(open)

        assertEquals(state.sheetFlags(), state.roundTrip().sheetFlags(), sheet)
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> =
            listOf(
                sheetCase("assistant", { it.showAssistant = true }) { it.showAssistant },
                sheetCase("settings", { it.showSettings = true }) { it.showSettings },
                // CJK, not the first slot, so a restore that falls back to the first entry is caught.
                sheetCase("font picker", { it.fontPickerSlot = FontSlot.CJK }) { it.fontPickerSlot != null },
                sheetCase("offline regions", { it.showOfflineRegions = true }) { it.showOfflineRegions },
                sheetCase("routing data", { it.showRoutingData = true }) { it.showRoutingData },
                sheetCase("diagnostics", { it.showDiagnostics = true }) { it.showDiagnostics },
                sheetCase("licenses", { it.showLicenses = true }) { it.showLicenses },
            )

        private fun sheetCase(
            sheet: String,
            open: (LauncherSheetsState) -> Unit,
            isOpen: (LauncherSheetsState) -> Boolean,
        ): Array<Any> = arrayOf(sheet, open, isOpen)
    }
}

/**
 * The update start the settings sheet can be opened with is not a sheet: it never makes
 * [LauncherSheetsState.anyOpen] true, and a recreation does not bring it back.
 */
internal class LauncherSheetsUpdateStartTest {
    @Test
    fun `the update start alone is not an open sheet`() {
        val state = LauncherSheetsState().apply { settingsStartsUpdate = true }

        assertFalse(state.anyOpen)
    }

    @Test
    fun `a round trip through the saver brings back the settings sheet without the update start`() {
        val state =
            LauncherSheetsState().apply {
                showSettings = true
                settingsStartsUpdate = true
            }

        val restored = state.roundTrip()

        assertTrue(restored.showSettings)
        assertFalse(restored.settingsStartsUpdate)
    }
}

private fun LauncherSheetsState.sheetFlags(): List<Any?> =
    listOf(
        showAssistant,
        showSettings,
        fontPickerSlot,
        showOfflineRegions,
        showRoutingData,
        showDiagnostics,
        showLicenses,
    )

private fun LauncherSheetsState.roundTrip(): LauncherSheetsState =
    with(LauncherSheetsState.Saver) {
        checkNotNull(restore(checkNotNull(SaverScope { true }.save(this@roundTrip))))
    }
