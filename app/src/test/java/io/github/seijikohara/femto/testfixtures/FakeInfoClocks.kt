package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.infopanel.InfoClocks

/** Both info panel clocks, advanced together by hand; the wall clock sits at a fixed offset from elapsed realtime. */
internal class FakeInfoClocks(
    var elapsedMs: Long = 1_000_000L,
    private val wallOffsetMs: Long = 1_700_000_000_000L,
) {
    val clocks = InfoClocks(elapsedRealtimeMs = { elapsedMs }, wallClockMs = { elapsedMs + wallOffsetMs })

    val wallMs: Long get() = elapsedMs + wallOffsetMs

    fun advance(ms: Long) {
        elapsedMs += ms
    }
}

/** A minimal valid payload with one entry per (key, value) pair. */
internal fun infoPayload(
    vararg entries: Pair<String, String>,
    channel: String? = null,
    replace: Boolean = true,
    ttlMs: Long? = null,
    extra: String = "",
): String =
    buildString {
        append("{\"v\":1")
        channel?.let { append(",\"channel\":\"$it\"") }
        ttlMs?.let { append(",\"ttl_ms\":$it") }
        append(",\"replace\":$replace")
        append(",\"entries\":[")
        append(entries.joinToString(",") { (k, v) -> "{\"key\":\"$k\",\"label\":\"$k\",\"value\":\"$v\"}" })
        append("]")
        append(extra)
        append("}")
    }
