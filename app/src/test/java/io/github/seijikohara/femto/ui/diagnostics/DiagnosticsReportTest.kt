package io.github.seijikohara.femto.ui.diagnostics

import io.github.seijikohara.femto.data.diagnostics.DiagnosticFact
import io.github.seijikohara.femto.data.diagnostics.DiagnosticSection
import io.github.seijikohara.femto.data.diagnostics.FactHealth
import io.github.seijikohara.femto.data.diagnostics.FactValue
import io.github.seijikohara.femto.data.diagnostics.PermissionRow
import io.github.seijikohara.femto.data.diagnostics.SectionId
import io.github.seijikohara.femto.data.diagnostics.SectionPayload
import io.github.seijikohara.femto.data.diagnostics.formatEpochMillis
import io.github.seijikohara.femto.data.diagnostics.weatherFact
import io.github.seijikohara.femto.data.weather.WeatherAttempt
import io.github.seijikohara.femto.data.weather.WeatherOutcome
import org.junit.Test
import java.util.TimeZone
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DiagnosticsReportTest {
    // 2026-06-22 03:04:05 UTC — the assertion checks presence/shape, not zone.
    private val generatedAt = 1_782_097_445_000L

    // A minute before generatedAt: the weather refresh the report describes.
    private val weatherAttemptMs = generatedAt - 60_000L

    private fun sections(vararg overrides: DiagnosticSection): List<DiagnosticSection> {
        val byId = overrides.associateBy { it.id }
        return SectionId.entries.map { byId[it] ?: DiagnosticSection(it, SectionPayload.Facts(emptyList())) }
    }

    @Test
    fun `report opens with the title, timestamp, and privacy note`() {
        val report = diagnosticsReport(sections(), generatedAt)
        assertTrue(report.startsWith("# Femto Car Launcher diagnostics"))
        assertTrue(report.contains("- Generated: "))
        assertTrue(report.contains("review the log section for personal data before pasting publicly"))
    }

    @Test
    fun `issues block lists warning and error facts or the all-clear line`() {
        val bad =
            DiagnosticSection(
                SectionId.NETWORK,
                SectionPayload.Facts(listOf(DiagnosticFact("Online", FactValue.Status("OFFLINE", FactHealth.ERROR)))),
            )
        assertTrue(diagnosticsReport(sections(bad), generatedAt).contains("- Network: Online: OFFLINE"))
        assertTrue(diagnosticsReport(sections(), generatedAt).contains("No issues detected."))
    }

    @Test
    fun `sections render in SectionId order with facts as bullets`() {
        val report =
            diagnosticsReport(
                sections(
                    DiagnosticSection(
                        SectionId.APP,
                        SectionPayload.Facts(listOf(DiagnosticFact("App", FactValue.Text("1.0 (debug)")))),
                    ),
                ),
                generatedAt,
            )
        assertTrue(report.contains("## App\n\n- App: 1.0 (debug)"))
        assertTrue(report.indexOf("## App") < report.indexOf("## Device"))
        assertTrue(report.indexOf("## Performance") < report.indexOf("## Recent warnings"))
    }

    @Test
    fun `a blank map surfaces its reason in the issues block and the Map section`() {
        // The whole point of the MAP section: "my map is blank" has to be
        // answerable from the pasted report alone, without reading the log tail.
        val report =
            diagnosticsReport(
                sections(
                    DiagnosticSection(
                        SectionId.MAP,
                        SectionPayload.Facts(
                            listOf(
                                DiagnosticFact(
                                    "WebGL 2",
                                    FactValue.Status("unavailable (OpenGL ES 2.0, needs 3.0)", FactHealth.WARNING),
                                ),
                                DiagnosticFact(
                                    "Last failure",
                                    FactValue.Status("no-webgl-context (12s ago)", FactHealth.ERROR),
                                ),
                            ),
                        ),
                    ),
                ),
                generatedAt,
            )

        assertTrue(report.contains("- Map: WebGL 2: unavailable (OpenGL ES 2.0, needs 3.0)"))
        assertTrue(report.contains("- Map: Last failure: no-webgl-context (12s ago)"))
        assertTrue(report.contains("## Map\n\n- WebGL 2: unavailable (OpenGL ES 2.0, needs 3.0)"))
        assertTrue(report.indexOf("## WebView") < report.indexOf("## Map"))
    }

    @Test
    fun `permission table keeps the v1 shape with denied shouted`() {
        val report =
            diagnosticsReport(
                sections(
                    DiagnosticSection(
                        SectionId.PERMISSIONS,
                        SectionPayload.PermissionTable(
                            rows =
                                listOf(
                                    PermissionRow("ACCESS_FINE_LOCATION", granted = true, dangerous = true),
                                    PermissionRow("RECORD_AUDIO", granted = false, dangerous = true),
                                ),
                            extras = listOf(
                                DiagnosticFact("Notification listener", FactValue.Status("enabled", FactHealth.OK)),
                            ),
                        ),
                    ),
                ),
                generatedAt,
            )
        assertTrue(report.contains("| Permission | State |"))
        assertTrue(report.contains("| ACCESS_FINE_LOCATION | granted |"))
        assertTrue(report.contains("| RECORD_AUDIO | DENIED |"))
        assertTrue(report.contains("| Notification listener | enabled |"))
    }

    @Test
    fun `log tail is fenced, capped at 50 with the cap named, and wrapped in details`() {
        val lines = List(80) { "06-12 12:00:${"%02d".format(it % 60)}.000 W/Tag: line $it" }
        val report =
            diagnosticsReport(
                sections(DiagnosticSection(SectionId.LOGS, SectionPayload.LogTail(lines))),
                generatedAt,
            )
        assertTrue(report.contains("## Recent warnings (last 50 of 80)"))
        assertTrue(report.contains("```text"))
        assertTrue(report.contains("<details><summary>Log tail</summary>"))
        assertFalse(report.contains("line 29"))
        assertTrue(report.contains("line 30"))
        assertTrue(report.contains("line 79"))
    }

    @Test
    fun `a short log tail keeps the v1 heading shape`() {
        val report =
            diagnosticsReport(
                sections(DiagnosticSection(SectionId.LOGS, SectionPayload.LogTail(listOf("only line")))),
                generatedAt,
            )
        assertTrue(report.contains("## Recent warnings (1)"))
    }

    @Test
    fun `settings dump is wrapped in details`() {
        val report =
            diagnosticsReport(
                sections(
                    DiagnosticSection(
                        SectionId.SETTINGS,
                        SectionPayload.Facts(listOf(DiagnosticFact("Map backend", FactValue.Text("OSM")))),
                    ),
                ),
                generatedAt,
            )
        assertTrue(report.contains("## Settings\n\n<details><summary>Settings dump</summary>\n\n- Map backend: OSM"))
    }

    @Test
    fun `fixed fake sections render to the exact report text`() {
        // The report is a frozen, grep-able format: this pins the whole text so
        // a change to how a fact value, a permission row, or an issue renders
        // shows up as one byte-level diff. The zone is pinned because the
        // Generated line formats the instant in the default zone.
        val sections =
            listOf(
                DiagnosticSection(
                    SectionId.APP,
                    SectionPayload.Facts(listOf(DiagnosticFact("App", FactValue.Text("1.0 (debug)")))),
                ),
                DiagnosticSection(SectionId.CRASH_HISTORY, SectionPayload.Facts(emptyList())),
                DiagnosticSection(
                    SectionId.DEVICE,
                    SectionPayload.Facts(listOf(DiagnosticFact("Device", FactValue.Text("Acme TBox")))),
                ),
                DiagnosticSection(SectionId.DISPLAY, SectionPayload.Facts(emptyList())),
                DiagnosticSection(SectionId.GRAPHICS, payload = null),
                DiagnosticSection(
                    SectionId.PERMISSIONS,
                    SectionPayload.PermissionTable(
                        rows =
                            listOf(
                                PermissionRow("ACCESS_FINE_LOCATION", granted = true, dangerous = true),
                                PermissionRow("RECORD_AUDIO", granted = false, dangerous = true),
                                PermissionRow("INTERNET", granted = true, dangerous = false),
                                PermissionRow("WRITE_SETTINGS", granted = false, dangerous = false),
                            ),
                        extras =
                            listOf(
                                DiagnosticFact(
                                    "Notification listener",
                                    FactValue.Status("disabled", FactHealth.WARNING),
                                ),
                                DiagnosticFact("Battery optimisation", FactValue.Text("exempt")),
                            ),
                    ),
                ),
                DiagnosticSection(SectionId.MUSIC, SectionPayload.Facts(emptyList())),
                DiagnosticSection(
                    SectionId.NETWORK,
                    SectionPayload.Facts(
                        listOf(
                            DiagnosticFact("Online", FactValue.Status("OFFLINE", FactHealth.ERROR)),
                            DiagnosticFact("Metered", FactValue.Status("yes", FactHealth.WARNING)),
                            DiagnosticFact("VPN", FactValue.Status("none", FactHealth.OK)),
                            DiagnosticFact("Note", FactValue.Status("steady", FactHealth.INFO)),
                            DiagnosticFact("Transports", FactValue.Text("Wi-Fi")),
                            weatherFact(WeatherAttempt(WeatherOutcome.Refused(403), weatherAttemptMs)),
                        ),
                    ),
                ),
                DiagnosticSection(SectionId.LOCATION, SectionPayload.Facts(emptyList())),
                DiagnosticSection(SectionId.LOCALE_TIME, SectionPayload.Facts(emptyList())),
                DiagnosticSection(
                    SectionId.PERFORMANCE,
                    SectionPayload.Facts(
                        listOf(DiagnosticFact("Device memory", FactValue.Text("1024 / 3962 MB free"))),
                    ),
                ),
                DiagnosticSection(SectionId.STORAGE, SectionPayload.Unavailable),
                DiagnosticSection(SectionId.INPUT, SectionPayload.Facts(emptyList())),
                DiagnosticSection(SectionId.WEBVIEW, SectionPayload.Facts(emptyList())),
                DiagnosticSection(
                    SectionId.MAP,
                    SectionPayload.Facts(
                        listOf(
                            DiagnosticFact(
                                "WebGL 2",
                                FactValue.Status("unavailable (OpenGL ES 2.0, needs 3.0)", FactHealth.WARNING),
                            ),
                            DiagnosticFact("Page frames (30)", FactValue.Text("median 16 ms, worst 40 ms, 12s ago")),
                            DiagnosticFact("Saved regions", FactValue.Text("2, 864 MB")),
                            DiagnosticFact(
                                "Last failure",
                                FactValue.Status("no-webgl-context (90s ago)", FactHealth.ERROR),
                            ),
                        ),
                    ),
                ),
                DiagnosticSection(
                    SectionId.SETTINGS,
                    SectionPayload.Facts(listOf(DiagnosticFact("Map backend", FactValue.Text("OSM")))),
                ),
                DiagnosticSection(
                    SectionId.LOGS,
                    SectionPayload.LogTail(
                        listOf("06-12 12:00:00.000 W/Tag: first", "06-12 12:00:01.000 W/Tag: second"),
                    ),
                ),
            )
        val expected =
            listOf(
                "# Femto Car Launcher diagnostics",
                "",
                "- Generated: 2026-06-22 03:04 +00:00",
                "- Note: review the log section for personal data before pasting publicly.",
                "",
                "## Issues",
                "",
                "- Permissions: RECORD_AUDIO: DENIED",
                "- Permissions: Notification listener: disabled",
                "- Network: Online: OFFLINE",
                "- Network: Metered: yes",
                "- Network: Weather: refused: HTTP 403 (last refresh ${formatEpochMillis(weatherAttemptMs)})",
                "- Storage: Collection: UNAVAILABLE",
                "- Map: WebGL 2: unavailable (OpenGL ES 2.0, needs 3.0)",
                "- Map: Last failure: no-webgl-context (90s ago)",
                "",
                "## App",
                "",
                "- App: 1.0 (debug)",
                "",
                "## Crash history",
                "",
                "(none)",
                "",
                "## Device",
                "",
                "- Device: Acme TBox",
                "",
                "## Display",
                "",
                "(none)",
                "",
                "## Graphics",
                "",
                "(still collecting)",
                "",
                "## Permissions",
                "",
                "| Permission | State |",
                "| --- | --- |",
                "| ACCESS_FINE_LOCATION | granted |",
                "| RECORD_AUDIO | DENIED |",
                "| INTERNET | granted |",
                "| WRITE_SETTINGS | DENIED |",
                "| Notification listener | disabled |",
                "| Battery optimisation | exempt |",
                "",
                "## Music",
                "",
                "(none)",
                "",
                "## Network",
                "",
                "- Online: OFFLINE",
                "- Metered: yes",
                "- VPN: none",
                "- Note: steady",
                "- Transports: Wi-Fi",
                "- Weather: refused: HTTP 403 (last refresh ${formatEpochMillis(weatherAttemptMs)})",
                "",
                "## Location & sensors",
                "",
                "(none)",
                "",
                "## Locale & time",
                "",
                "(none)",
                "",
                "## Performance",
                "",
                "- Device memory: 1024 / 3962 MB free",
                "",
                "## Storage",
                "",
                "Section UNAVAILABLE (collection failed; see app logs)",
                "",
                "## Input",
                "",
                "(none)",
                "",
                "## WebView",
                "",
                "(none)",
                "",
                "## Map",
                "",
                "- WebGL 2: unavailable (OpenGL ES 2.0, needs 3.0)",
                "- Page frames (30): median 16 ms, worst 40 ms, 12s ago",
                "- Saved regions: 2, 864 MB",
                "- Last failure: no-webgl-context (90s ago)",
                "",
                "## Settings",
                "",
                "<details><summary>Settings dump</summary>",
                "",
                "- Map backend: OSM",
                "</details>",
                "",
                "## Recent warnings (2)",
                "",
                "<details><summary>Log tail</summary>",
                "",
                "```text",
                "06-12 12:00:00.000 W/Tag: first",
                "06-12 12:00:01.000 W/Tag: second",
                "```",
                "</details>",
                "",
            ).joinToString(separator = "\n", postfix = "\n")

        val defaultZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            assertEquals(expected, diagnosticsReport(sections, generatedAt))
        } finally {
            TimeZone.setDefault(defaultZone)
        }
    }

    @Test
    fun `pending and unavailable sections say so explicitly`() {
        val report =
            diagnosticsReport(
                sections(
                    DiagnosticSection(SectionId.GRAPHICS, payload = null),
                    DiagnosticSection(SectionId.STORAGE, SectionPayload.Unavailable),
                ),
                generatedAt,
            )
        assertTrue(report.contains("## Graphics\n\n(still collecting)"))
        assertTrue(report.contains("## Storage\n\nSection UNAVAILABLE (collection failed; see app logs)"))
    }
}
