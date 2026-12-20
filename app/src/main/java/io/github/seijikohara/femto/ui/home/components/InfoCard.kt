package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.infopanel.Freshness
import io.github.seijikohara.femto.data.infopanel.InfoEntry
import io.github.seijikohara.femto.data.infopanel.InfoLine
import io.github.seijikohara.femto.data.infopanel.InfoOpenings
import io.github.seijikohara.femto.data.infopanel.InfoPanelSnapshot
import io.github.seijikohara.femto.data.infopanel.InfoSeverity
import io.github.seijikohara.femto.data.infopanel.Opening
import io.github.seijikohara.femto.data.infopanel.ShownSource
import io.github.seijikohara.femto.data.infopanel.SourceId
import io.github.seijikohara.femto.data.infopanel.Validity
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.GlassSurface
import io.github.seijikohara.femto.ui.locale.asciiPluralStringResource
import io.github.seijikohara.femto.ui.locale.asciiStringResource
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.Motion
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.theme.eyebrow
import io.github.seijikohara.femto.ui.theme.glanceBody
import io.github.seijikohara.femto.ui.theme.glanceCaption
import io.github.seijikohara.femto.ui.theme.glanceMetric
import io.github.seijikohara.femto.ui.theme.warningColor

// On the dashboard's info card (FloatingCardColumn), not on the card itself, so its height sample never carries it.
internal const val INFO_CARD_TAG = "info-card"

// How many rows the card shows when left to size itself; the rest scroll, and the full panel has everything.
internal const val INFO_GLANCE_ROWS = 4

// A stale value keeps its place but steps back, so the driver reads it as "last known", not as current.
private const val STALE_ALPHA = 0.45f

/**
 * The info card: values, text lines and vehicle openings other apps publish (see
 * [io.github.seijikohara.femto.data.infopanel.InfoPanelProvider]). Sources needing attention come first, and within
 * the card every item that is [InfoSeverity.WARNING] or worse moves to the top, so the rows a glance reaches are the
 * ones that matter. A tap opens the full panel with every source in its own section.
 *
 * While no approved source has anything on it, the card shows its empty state instead ([InfoEmptyHint]), and a tap
 * still opens the panel; the two states dissolve into each other keyed on their kind, as the other info cards do.
 * Glance text sizes follow the relaxation the other info cards use (AGENTS.md#automotive-overrides).
 */
@Composable
internal fun InfoCard(
    snapshot: InfoPanelSnapshot,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
) = GlassSurface(
    hazeState = hazeState,
    glassConfig = glassConfig,
    modifier = modifier,
) {
    Motion.ContentCrossfade(
        targetState = snapshot,
        label = "infoCardState",
        contentKey = { it.isEmpty },
        // The caller's minimum reaches every state, so the card fills the height the pair gives it.
        propagateMinConstraints = true,
    ) { shown ->
        ExpandableCardBody(
            expandLabel = stringResource(R.string.info_expand),
            onExpand = onExpand,
            head = {
                Text(
                    text = shown.sources.singleOrNull()?.title ?: stringResource(R.string.info_card_title),
                    style = MaterialTheme.typography.eyebrow(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // In the head, above the scrolling rows, so its fade never recreates them.
                if (shown.isEmpty) InfoEmptyHint(shown.pendingApps)
            },
            preferredRows = INFO_GLANCE_ROWS,
        ) {
            glanceRows(shown).forEach { row -> InfoItemRow(row, shown.nowMs) }
        }
    }
}

/**
 * The empty state's message: nothing to show yet, and how many apps wait for the driver's approval in Settings, whose
 * data would show once approved. The count dissolves in place when it changes.
 */
@Composable
internal fun InfoEmptyHint(
    pendingApps: Int,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
) = Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGapCompact)) {
    Text(
        text = stringResource(R.string.info_empty),
        style = MaterialTheme.typography.glanceBody(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = textAlign,
        modifier = Modifier.fillMaxWidth(),
    )
    Motion.ContentCrossfade(targetState = pendingApps, label = "infoPending") { pending ->
        if (pending > 0) {
            Text(
                text = asciiPluralStringResource(R.plurals.info_pending_count, pending, pending),
                style = MaterialTheme.typography.glanceBody(),
                color = MaterialTheme.colorScheme.primary,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * A measured-only copy of the info card, for the pair beside the calendar ([FloatingCardColumn]): the calendar takes
 * the height the info card would take at a glance, and the info card then that of the calendar. Never placed, so it is
 * neither drawn nor hit-testable; its semantics are cleared, so neither a screen reader nor a test finds a second card.
 */
@Composable
internal fun InfoHeightSample(
    snapshot: InfoPanelSnapshot,
    modifier: Modifier = Modifier,
) = Box(modifier = modifier.clearAndSetSemantics {}) {
    InfoCard(snapshot = snapshot, onExpand = {})
}

/** One item of a source, flattened for the card and the panel. */
internal sealed interface InfoItem {
    val severity: InfoSeverity
    val validity: Validity
    val order: Int

    data class Value(
        val entry: InfoEntry,
    ) : InfoItem {
        override val severity get() = entry.severity
        override val validity get() = entry.validity
        override val order get() = entry.order
    }

    data class Line(
        val line: InfoLine,
    ) : InfoItem {
        override val severity get() = line.severity
        override val validity get() = line.validity
        override val order get() = line.order
    }

    data class Openings(
        val openings: InfoOpenings,
    ) : InfoItem {
        override val severity get() = openings.severity
        override val validity get() = openings.validity
        override val order get() = Int.MIN_VALUE
    }
}

/** A source's items in its own order: openings first, then values and lines by `order`. */
internal fun ShownSource.items(): List<InfoItem> =
    listOfNotNull(openings?.let(InfoItem::Openings)) +
        (entries.map(InfoItem::Value) + lines.map(InfoItem::Line)).sortedBy { it.order }

// Every source's items, those that call for attention (and are still fresh) lifted to the top, most urgent first.
private fun glanceRows(snapshot: InfoPanelSnapshot): List<InfoItem> =
    snapshot.sources.flatMap { it.items() }.let { all ->
        val urgent =
            all
                .filter {
                    it.severity <= InfoSeverity.WARNING &&
                        it.validity.freshness(snapshot.nowMs) == Freshness.FRESH
                }.sortedBy { it.severity }
        urgent + (all - urgent.toSet())
    }

/** One row: the label and its value, a text line, or the openings view; dimmed with its age once stale. */
@Composable
internal fun InfoItemRow(
    item: InfoItem,
    nowMs: Long,
    modifier: Modifier = Modifier,
) {
    val freshness = item.validity.freshness(nowMs)
    val stale = freshness != Freshness.FRESH
    val tint = severityColor(item.severity, stale)
    val caption = MaterialTheme.typography.glanceCaption()
    val dimmed = MaterialTheme.colorScheme.onSurfaceVariant.let { if (stale) it.copy(alpha = STALE_ALPHA) else it }
    when (item) {
        is InfoItem.Openings -> {
            InfoOpeningsRow(item.openings, outline = dimmed, alert = tint, textStyle = caption, modifier = modifier)
        }

        is InfoItem.Line -> {
            Text(
                text = item.line.text,
                style = caption,
                color = if (item.severity <= InfoSeverity.WARNING) tint else dimmed,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = modifier.fillMaxWidth(),
            )
        }

        is InfoItem.Value -> {
            Row(
                modifier = modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGapCompact),
            ) {
                Text(
                    text = item.entry.label,
                    style = caption,
                    color = dimmed,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (stale) {
                    Text(
                        text = ageLabel(nowMs - item.validity.sampledAtMs),
                        style = caption,
                        color = dimmed,
                        maxLines = 1,
                    )
                }
                Text(
                    text = valueWithUnit(item.entry.value, item.entry.unit),
                    style = MaterialTheme.typography.glanceMetric(),
                    color = if (item.severity <= InfoSeverity.WARNING ||
                        stale
                    ) {
                        tint
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    modifier = Modifier.padding(start = FemtoDimens.CardSectionGapCompact),
                )
            }
        }
    }
}

/**
 * The color of a severity: error (red) for critical, the curated warning orange ([warningColor], Material 3 has no
 * warning role) for warning, primary for ok, the plain content color for info. A stale value fades whatever its
 * severity.
 */
@Composable
@ReadOnlyComposable
internal fun severityColor(
    severity: InfoSeverity,
    stale: Boolean,
): Color =
    when (severity) {
        InfoSeverity.CRITICAL -> MaterialTheme.colorScheme.error
        InfoSeverity.WARNING -> warningColor()
        InfoSeverity.OK -> MaterialTheme.colorScheme.primary
        InfoSeverity.INFO -> MaterialTheme.colorScheme.onSurface
    }.let { if (stale) it.copy(alpha = STALE_ALPHA) else it }

/** "12 s", "3 min", "2 h": how long ago a stale value was measured. */
@Composable
internal fun ageLabel(ageMs: Long): String =
    (ageMs / 1_000).coerceAtLeast(0).let { s ->
        when {
            s < 60 -> asciiStringResource(R.string.info_age_seconds, s)
            s < 3_600 -> asciiStringResource(R.string.info_age_minutes, s / 60)
            else -> asciiStringResource(R.string.info_age_hours, s / 3_600)
        }
    }

/** A sample snapshot for previews and screenshot tests: one source with a warning, an open trunk and a stale value. */
internal fun sampleInfoSnapshot(nowMs: Long = 100_000L): InfoPanelSnapshot =
    InfoPanelSnapshot(
        nowMs = nowMs,
        sources =
            listOf(
                ShownSource(
                    id = SourceId("com.example.vehicle"),
                    title = "Vehicle",
                    entries =
                        listOf(
                            InfoEntry("outside", "Outside", "4.5", "°C", InfoSeverity.INFO, 0, Validity(nowMs, 30_000)),
                            InfoEntry(
                                "supply",
                                "Battery",
                                "11.6",
                                "V",
                                InfoSeverity.WARNING,
                                1,
                                Validity(nowMs, 30_000),
                            ),
                            InfoEntry("coolant", "Coolant", "88", "°C", InfoSeverity.OK, 2, Validity(nowMs, 30_000)),
                            InfoEntry("oil", "Oil", "96", "°C", InfoSeverity.INFO, 3, Validity(nowMs - 60_000, 30_000)),
                        ),
                    lines = listOf(
                        InfoLine("service", "Oil service in 900 km", InfoSeverity.INFO, 9, Validity(nowMs, 30_000)),
                    ),
                    openings =
                        InfoOpenings(
                            known = setOf(
                                Opening.FRONT_LEFT,
                                Opening.FRONT_RIGHT,
                                Opening.REAR_LEFT,
                                Opening.REAR_RIGHT,
                                Opening.TRUNK,
                            ),
                            open = setOf(Opening.TRUNK),
                            severity = InfoSeverity.WARNING,
                            validity = Validity(nowMs, 30_000),
                        ),
                ),
            ),
    )

@PreviewLightDark
@Preview(name = "Info card", widthDp = 165, heightDp = 207)
@Composable
private fun InfoCardPreview() {
    FemtoTheme {
        InfoCard(snapshot = sampleInfoSnapshot(), onExpand = {})
    }
}

@PreviewLightDark
@Preview(name = "Info card, empty", widthDp = 165, heightDp = 207)
@Composable
private fun InfoCardEmptyPreview() {
    FemtoTheme {
        InfoCard(snapshot = InfoPanelSnapshot(nowMs = 0, sources = emptyList(), pendingApps = 1), onExpand = {})
    }
}
