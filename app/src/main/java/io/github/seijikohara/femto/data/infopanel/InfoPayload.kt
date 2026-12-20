package io.github.seijikohara.femto.data.infopanel

import io.github.seijikohara.femto.data.common.LenientJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/** The payload schema version this build reads; a payload naming a newer major version is refused. */
internal const val INFO_PAYLOAD_VERSION = 1

/**
 * Limits on what one source may publish. They keep a misbehaving source from crowding out the others or from
 * costing the dashboard frame time; the API page documents them, so a change here is a change there.
 */
internal object InfoLimits {
    const val MAX_PAYLOAD_CHARS = 16 * 1024
    const val MAX_ENTRIES = 32
    const val MAX_LINES = 8
    const val MAX_KEY = 64
    const val MAX_CHANNEL = 32
    const val MAX_TITLE = 32
    const val MAX_LABEL = 32
    const val MAX_VALUE = 24
    const val MAX_UNIT = 8
    const val MAX_LINE = 120
    const val MIN_TTL_MS = 1_000L
    const val MAX_TTL_MS = 3_600_000L
    const val DEFAULT_TTL_MS = 30_000L

    /** Sources held at once (approved and pending together), and channels one app may open. */
    const val MAX_SOURCES = 16
    const val MAX_CHANNELS_PER_APP = 4

    /** Token bucket per source: sustained publishes per second, and the burst on top. */
    const val PUBLISH_RATE_PER_SECOND = 5
    const val PUBLISH_BURST = 10
}

@Serializable
internal data class InfoPayloadWire(
    val v: Int = INFO_PAYLOAD_VERSION,
    val channel: String = SourceId.DEFAULT_CHANNEL,
    val title: String? = null,
    @SerialName("ttl_ms") val ttlMs: Long? = null,
    // True (the default): the payload is the source's whole state. False: entries and lines merge by key.
    val replace: Boolean = true,
    val entries: List<EntryWire> = emptyList(),
    val lines: List<LineWire> = emptyList(),
    val openings: OpeningsWire? = null,
)

@Serializable
internal data class EntryWire(
    val key: String,
    val label: String,
    val value: String,
    val unit: String? = null,
    val severity: String? = null,
    val order: Int = 0,
    @SerialName("ts_ms") val tsMs: Long? = null,
    @SerialName("ttl_ms") val ttlMs: Long? = null,
)

@Serializable
internal data class LineWire(
    val key: String,
    val text: String,
    val severity: String? = null,
    val order: Int = 0,
    @SerialName("ts_ms") val tsMs: Long? = null,
    @SerialName("ttl_ms") val ttlMs: Long? = null,
)

@Serializable
internal data class OpeningsWire(
    val known: List<String>,
    val open: List<String> = emptyList(),
    val severity: String? = null,
    @SerialName("ts_ms") val tsMs: Long? = null,
    @SerialName("ttl_ms") val ttlMs: Long? = null,
)

/** A payload checked against the schema and the limits, its times moved onto the elapsed-realtime clock. */
internal data class InfoUpdate(
    val channel: String,
    val title: String?,
    val replace: Boolean,
    val entries: List<InfoEntry>,
    val lines: List<InfoLine>,
    val openings: InfoOpenings?,
)

/** Why a payload was refused; [message] goes back to the publishing app verbatim. */
internal class InvalidPayloadException(
    message: String,
) : Exception(message)

/**
 * The two clocks a payload's times cross: a source stamps a value with wall-clock milliseconds (the only clock two
 * processes share meaningfully), the panel ages it on elapsed realtime.
 */
internal data class InfoClocks(
    val elapsedRealtimeMs: () -> Long,
    val wallClockMs: () -> Long,
)

/** Parses and validates [json]; throws [InvalidPayloadException] with a message meant for the source's developer. */
internal fun parseInfoPayload(
    json: String,
    clocks: InfoClocks,
): InfoUpdate {
    ensure(json.length <= InfoLimits.MAX_PAYLOAD_CHARS) { "payload longer than ${InfoLimits.MAX_PAYLOAD_CHARS} chars" }
    val wire =
        try {
            LenientJson.decodeFromString<InfoPayloadWire>(json)
        } catch (e: SerializationException) {
            throw InvalidPayloadException("malformed payload: ${e.message}")
        } catch (e: IllegalArgumentException) {
            throw InvalidPayloadException("malformed payload: ${e.message}")
        }
    ensure(wire.v == INFO_PAYLOAD_VERSION) {
        "unsupported payload version ${wire.v} (this launcher reads $INFO_PAYLOAD_VERSION)"
    }
    ensure(wire.channel.length <= InfoLimits.MAX_CHANNEL) { "channel longer than ${InfoLimits.MAX_CHANNEL}" }
    ensure(wire.entries.size <= InfoLimits.MAX_ENTRIES) { "more than ${InfoLimits.MAX_ENTRIES} entries" }
    ensure(wire.lines.size <= InfoLimits.MAX_LINES) { "more than ${InfoLimits.MAX_LINES} lines" }
    val nowElapsed = clocks.elapsedRealtimeMs()
    val nowWall = clocks.wallClockMs()
    val sourceTtl = wire.ttlMs?.let(::checkedTtl) ?: InfoLimits.DEFAULT_TTL_MS
    // A value stamped in the future (a source with a skewed clock) counts as measured now, never as younger.
    val validity = { tsMs: Long?, ttlMs: Long? ->
        Validity(
            sampledAtMs = nowElapsed - (tsMs?.let { (nowWall - it).coerceAtLeast(0) } ?: 0),
            ttlMs = ttlMs?.let(::checkedTtl) ?: sourceTtl,
        )
    }
    return InfoUpdate(
        channel = wire.channel,
        title = wire.title?.let { checkedText("title", it, InfoLimits.MAX_TITLE) }?.takeIf { it.isNotEmpty() },
        replace = wire.replace,
        entries =
            wire.entries
                .map { e ->
                    InfoEntry(
                        key = checkedKey(e.key),
                        label = checkedText("label", e.label, InfoLimits.MAX_LABEL),
                        value = checkedText("value", e.value, InfoLimits.MAX_VALUE),
                        unit = e.unit?.let { checkedText("unit", it, InfoLimits.MAX_UNIT) }?.takeIf { it.isNotEmpty() },
                        severity = parseSeverity(e.severity),
                        order = e.order,
                        validity = validity(e.tsMs, e.ttlMs),
                    )
                }.also { requireUniqueKeys(it.map(InfoEntry::key), "entry") },
        lines =
            wire.lines
                .map { l ->
                    InfoLine(
                        key = checkedKey(l.key),
                        text = checkedText("text", l.text, InfoLimits.MAX_LINE),
                        severity = parseSeverity(l.severity),
                        order = l.order,
                        validity = validity(l.tsMs, l.ttlMs),
                    )
                }.also { requireUniqueKeys(it.map(InfoLine::key), "line") },
        openings =
            wire.openings?.let { o ->
                val known = o.known.map(::parseOpening).toSet()
                val open = o.open.map(::parseOpening).toSet()
                ensure(known.containsAll(open)) { "openings.open names an opening missing from openings.known" }
                InfoOpenings(
                    known = known,
                    open = open,
                    // An open door is worth a glance unless the source says otherwise.
                    severity =
                        o.severity?.let(::parseSeverity)
                            ?: if (open.isEmpty()) InfoSeverity.OK else InfoSeverity.WARNING,
                    validity = validity(o.tsMs, o.ttlMs),
                )
            },
    )
}

private fun ensure(
    condition: Boolean,
    message: () -> String,
) {
    if (!condition) throw InvalidPayloadException(message())
}

private fun checkedTtl(ttlMs: Long): Long =
    ttlMs.also {
        ensure(it in InfoLimits.MIN_TTL_MS..InfoLimits.MAX_TTL_MS) {
            "ttl_ms $it outside ${InfoLimits.MIN_TTL_MS}..${InfoLimits.MAX_TTL_MS}"
        }
    }

private fun checkedKey(key: String): String =
    key.also {
        ensure(
            it.isNotEmpty() && it.length <= InfoLimits.MAX_KEY,
        ) { "key must be 1..${InfoLimits.MAX_KEY} chars" }
    }

// Control characters (a stray newline, a bidi override) would break the one-line glance layout; trimmed text that
// still exceeds the limit is refused rather than cut, so the source's developer sees the problem.
private fun checkedText(
    field: String,
    text: String,
    max: Int,
): String =
    text.filterNot { it.isISOControl() || it in BIDI_CONTROLS }.trim().also {
        ensure(it.length <= max) { "$field longer than $max chars: \"$it\"" }
    }

private val BIDI_CONTROLS = "\u202A\u202B\u202C\u202D\u202E\u2066\u2067\u2068\u2069"

private fun requireUniqueKeys(
    keys: List<String>,
    what: String,
) = ensure(keys.size == keys.toSet().size) { "duplicate $what key" }

private fun parseSeverity(raw: String?): InfoSeverity =
    raw?.let { name ->
        InfoSeverity.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: throw InvalidPayloadException("unknown severity \"$name\" (one of info, ok, warning, critical)")
    } ?: InfoSeverity.INFO

private fun parseOpening(raw: String): Opening =
    Opening.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
        ?: throw InvalidPayloadException(
            "unknown opening \"$raw\" (one of ${Opening.entries.joinToString { it.name.lowercase() }})",
        )
