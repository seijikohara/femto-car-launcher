package io.github.seijikohara.femto.data.infopanel

import io.github.seijikohara.femto.testfixtures.FakeInfoClocks
import io.github.seijikohara.femto.testfixtures.infoPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class InfoPayloadTest {
    private val time = FakeInfoClocks()

    private fun parse(json: String) = parseInfoPayload(json, time.clocks)

    private fun refused(json: String): String =
        assertThrows(InvalidPayloadException::class.java) {
            parse(json)
        }.message.orEmpty()

    @Test
    fun parses_full_entry() {
        val entry =
            parse(
                """{"v":1,"title":"Engine","ttl_ms":5000,"entries":[{"key":"coolant","label":"Coolant","value":"88",
                |"unit":"°C","severity":"warning","order":3}]}
                """.trimMargin(),
            ).entries.single()
        assertEquals(
            InfoEntry("coolant", "Coolant", "88", "°C", InfoSeverity.WARNING, 3, Validity(time.elapsedMs, 5_000)),
            entry,
        )
    }

    @Test
    fun defaults_severity_to_info_and_ttl_to_default() {
        val entry = parse(infoPayload("a" to "1")).entries.single()
        assertEquals(InfoSeverity.INFO, entry.severity)
        assertEquals(InfoLimits.DEFAULT_TTL_MS, entry.validity.ttlMs)
    }

    @Test
    fun moves_wall_clock_stamp_onto_elapsed_clock() {
        val json = """{"v":1,"entries":[{"key":"a","label":"A","value":"1","ts_ms":${time.wallMs - 4_000}}]}"""
        assertEquals(
            time.elapsedMs - 4_000,
            parse(json)
                .entries
                .single()
                .validity.sampledAtMs,
        )
    }

    @Test
    fun future_stamp_counts_as_now() {
        val json = """{"v":1,"entries":[{"key":"a","label":"A","value":"1","ts_ms":${time.wallMs + 60_000}}]}"""
        assertEquals(
            time.elapsedMs,
            parse(json)
                .entries
                .single()
                .validity.sampledAtMs,
        )
    }

    @Test
    fun strips_control_characters() {
        val json = """{"v":1,"lines":[{"key":"l","text":"Door\nopen‮"}]}"""
        assertEquals("Dooropen", parse(json).lines.single().text)
    }

    @Test
    fun ignores_unknown_fields() {
        assertEquals(1, parse(infoPayload("a" to "1", extra = ",\"future\":{\"x\":1}")).entries.size)
    }

    @Test
    fun refuses_newer_version() {
        assertTrue(refused("""{"v":2}""").contains("version"))
    }

    @Test
    fun refuses_malformed_json() {
        assertTrue(refused("{").startsWith("malformed"))
    }

    @Test
    fun refuses_unknown_severity() {
        assertTrue(
            refused(
                """{"v":1,"entries":[{"key":"a","label":"A","value":"1","severity":"panic"}]}""",
            ).contains("severity"),
        )
    }

    @Test
    fun refuses_value_over_limit() {
        assertTrue(refused(infoPayload("a" to "x".repeat(InfoLimits.MAX_VALUE + 1))).contains("value"))
    }

    @Test
    fun refuses_too_many_entries() {
        val many = (0..InfoLimits.MAX_ENTRIES).map { "k$it" to "1" }.toTypedArray()
        assertTrue(refused(infoPayload(*many)).contains("entries"))
    }

    @Test
    fun refuses_duplicate_keys() {
        assertTrue(refused(infoPayload("a" to "1", "a" to "2")).contains("duplicate"))
    }

    @Test
    fun refuses_ttl_out_of_range() {
        assertTrue(refused(infoPayload("a" to "1", ttlMs = 10)).contains("ttl_ms"))
    }

    @Test
    fun refuses_oversized_payload() {
        assertTrue(refused(" ".repeat(InfoLimits.MAX_PAYLOAD_CHARS + 1)).contains("longer"))
    }

    @Test
    fun openings_default_to_warning_when_open() {
        val openings = parse("""{"v":1,"openings":{"known":["front_left","trunk"],"open":["trunk"]}}""").openings
        assertEquals(setOf(Opening.TRUNK), openings?.open)
        assertEquals(InfoSeverity.WARNING, openings?.severity)
    }

    @Test
    fun openings_default_to_ok_when_closed() {
        assertEquals(InfoSeverity.OK, parse("""{"v":1,"openings":{"known":["hood"]}}""").openings?.severity)
    }

    @Test
    fun refuses_open_opening_not_known() {
        assertTrue(refused("""{"v":1,"openings":{"known":["hood"],"open":["trunk"]}}""").contains("known"))
    }

    @Test
    fun blank_title_reads_as_none() {
        assertNull(parse("""{"v":1,"title":"  "}""").title)
    }
}
