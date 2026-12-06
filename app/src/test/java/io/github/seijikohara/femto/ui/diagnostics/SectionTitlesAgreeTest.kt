package io.github.seijikohara.femto.ui.diagnostics

import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.diagnostics.SectionId
import io.github.seijikohara.femto.testfixtures.stringRes
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * The diagnostics screen and the clipboard report name every section alike, so a user reading the screen finds the
 * same heading in a pasted report. The screen's titles are read from the default-locale resources: a later
 * translation of the screen is not held to the English report.
 */
@RunWith(RobolectricTestRunner::class)
class SectionTitlesAgreeTest {
    @Test
    fun `every section's screen title equals its report title`() {
        val screenTitles =
            mapOf(
                SectionId.APP to stringRes(R.string.diagnostics_section_app),
                SectionId.CRASH_HISTORY to stringRes(R.string.diagnostics_section_crash_history),
                SectionId.DEVICE to stringRes(R.string.diagnostics_section_device),
                SectionId.DISPLAY to stringRes(R.string.diagnostics_section_display),
                SectionId.GRAPHICS to stringRes(R.string.diagnostics_section_graphics),
                SectionId.PERMISSIONS to stringRes(R.string.diagnostics_section_permissions),
                SectionId.MUSIC to stringRes(R.string.diagnostics_section_music),
                SectionId.NETWORK to stringRes(R.string.diagnostics_section_network),
                SectionId.LOCATION to stringRes(R.string.diagnostics_section_location),
                SectionId.LOCALE_TIME to stringRes(R.string.diagnostics_section_locale_time),
                SectionId.PERFORMANCE to stringRes(R.string.diagnostics_section_performance),
                SectionId.STORAGE to stringRes(R.string.diagnostics_section_storage),
                SectionId.INPUT to stringRes(R.string.diagnostics_section_input),
                SectionId.WEBVIEW to stringRes(R.string.diagnostics_section_webview),
                SectionId.MAP to stringRes(R.string.diagnostics_section_map),
                SectionId.SETTINGS to stringRes(R.string.diagnostics_section_settings),
                // The screen appends the tail's line count; the report's title carries none.
                SectionId.LOGS to stringRes(R.string.diagnostics_section_logs, LOG_LINES).removeSuffix(" ($LOG_LINES)"),
            )

        assertEquals(SectionId.entries.associateWith { it.reportTitle() }, screenTitles)
    }

    private companion object {
        const val LOG_LINES = 7
    }
}
