package io.github.seijikohara.femto.data.infopanel

// The info panel: a dashboard card other apps fill through [InfoPanelProvider] with whatever the driver should see
// at a glance (vehicle diagnostics from an OBD or bus adapter, a charger's state, a trailer sensor). The launcher
// knows nothing about what a value means; a source sends finished text, and the launcher only orders, ages and
// draws it. The wire format and its limits are documented in `docs/src/content/pages/info-panel-api.mdx`.

/** How much a value asks for the driver's attention; the declaration order is the panel's sort order, most urgent first. */
internal enum class InfoSeverity { CRITICAL, WARNING, OK, INFO }

/**
 * A vehicle opening a source can report as open or closed, by physical position (not driver / passenger), so
 * left- and right-hand-drive cars report alike. The panel draws them on a top view of a car.
 */
internal enum class Opening { FRONT_LEFT, FRONT_RIGHT, REAR_LEFT, REAR_RIGHT, TRUNK, HOOD, SUNROOF }

/** One publishing app, or one of its channels when it sends independent groups (an app may send several). */
internal data class SourceId(
    val packageName: String,
    val channel: String = DEFAULT_CHANNEL,
) {
    companion object {
        const val DEFAULT_CHANNEL = ""
    }
}

/**
 * When a value was measured and how long it stays valid. Times are on the elapsed-realtime clock, so a wall-clock
 * change (GPS time sync after a cold start) never ages or rejuvenates a value.
 */
internal data class Validity(
    val sampledAtMs: Long,
    val ttlMs: Long,
) {
    fun freshness(nowMs: Long): Freshness =
        (nowMs - sampledAtMs).let { age ->
            when {
                age <= ttlMs -> Freshness.FRESH
                age <= ttlMs * EXPIRY_TTL_MULTIPLE -> Freshness.STALE
                else -> Freshness.EXPIRED
            }
        }

    /** The next instant at which [freshness] changes, or null once expired. */
    fun nextChangeAtMs(nowMs: Long): Long? =
        listOf(sampledAtMs + ttlMs, sampledAtMs + ttlMs * EXPIRY_TTL_MULTIPLE).firstOrNull { it >= nowMs }
}

/** Fresh: within its time to live. Stale: shown greyed with its age. Expired: dropped. */
internal enum class Freshness { FRESH, STALE, EXPIRED }

/** A value that outlives its time to live this many times over is dropped rather than shown stale. */
internal const val EXPIRY_TTL_MULTIPLE = 10

/** A labelled value: "Coolant 88 °C". [value] is finished text; the source decides rounding and number format. */
internal data class InfoEntry(
    val key: String,
    val label: String,
    val value: String,
    val unit: String?,
    val severity: InfoSeverity,
    val order: Int,
    val validity: Validity,
)

/** A free text line: "Driver door open", "Service due in 900 km". */
internal data class InfoLine(
    val key: String,
    val text: String,
    val severity: InfoSeverity,
    val order: Int,
    val validity: Validity,
)

/** The openings a vehicle reports ([known]) and which of them are open ([open] ⊆ [known]). */
internal data class InfoOpenings(
    val known: Set<Opening>,
    val open: Set<Opening>,
    val severity: InfoSeverity,
    val validity: Validity,
)

/** Everything one source has published, as last merged. */
internal data class InfoSource(
    val id: SourceId,
    val title: String?,
    val entries: List<InfoEntry>,
    val lines: List<InfoLine>,
    val openings: InfoOpenings?,
) {
    val isEmpty: Boolean get() = entries.isEmpty() && lines.isEmpty() && openings == null

    /** The source without what expired at [nowMs]. */
    fun withoutExpired(nowMs: Long): InfoSource =
        copy(
            entries = entries.filterNot { it.validity.freshness(nowMs) == Freshness.EXPIRED },
            lines = lines.filterNot { it.validity.freshness(nowMs) == Freshness.EXPIRED },
            openings = openings?.takeUnless { it.validity.freshness(nowMs) == Freshness.EXPIRED },
        )

    /** Every validity in this source, for scheduling the next freshness change. */
    val validities: List<Validity>
        get() = entries.map { it.validity } + lines.map { it.validity } + listOfNotNull(openings?.validity)
}

/** Whether the driver let a source onto the panel. A pending source's data is kept but not shown. */
internal enum class SourceApproval { APPROVED, PENDING, DENIED }

/** An app as Settings lists it under the info panel's sources: its name and the driver's decision. */
internal data class KnownInfoSource(
    val packageName: String,
    val label: String,
    val approval: SourceApproval,
)
