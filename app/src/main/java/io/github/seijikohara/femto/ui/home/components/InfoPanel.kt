package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.infopanel.InfoPanelSnapshot
import io.github.seijikohara.femto.data.infopanel.ShownSource
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.MaximizePanel
import io.github.seijikohara.femto.ui.common.ScrollEdgeFrame
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.Motion
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.theme.eyebrow

// A section narrower than this would truncate its labels, so a landscape panel holds as many columns as fit it.
private val SectionMinWidth = FemtoDimens.MinTouchTarget * 4

/**
 * The full info panel: every source in its own section, titled by the source, its items in the source's order and
 * every stale value with its age. Sections flow into as many columns as the panel's width holds. With nothing to show
 * it shows the card's empty state ([InfoEmptyHint]).
 */
@Composable
internal fun InfoPanel(
    snapshot: InfoPanelSnapshot,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
) = MaximizePanel(
    title = stringResource(R.string.info_card_title),
    onClose = onClose,
    actions = {},
    modifier = modifier,
    hazeState = hazeState,
    glassConfig = glassConfig,
) {
    // The same states as the card, dissolving the same way.
    Motion.ContentCrossfade(
        targetState = snapshot,
        label = "infoPanelState",
        contentKey = { it.isEmpty },
        modifier = Modifier.fillMaxSize(),
    ) { shown ->
        if (shown.isEmpty) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                InfoEmptyHint(shown.pendingApps, textAlign = TextAlign.Center)
            }
        } else {
            InfoSections(shown, columns = (maxWidth / SectionMinWidth).toInt().coerceIn(1, shown.sources.size))
        }
    }
}

// Every source in its own section, flowing into [columns] columns.
@Composable
private fun InfoSections(
    snapshot: InfoPanelSnapshot,
    columns: Int,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    ScrollEdgeFrame(scroll = scroll, modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
        ) {
            snapshot.sources.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap)) {
                    row.forEach { source -> SourceSection(source, snapshot.nowMs, Modifier.weight(1f)) }
                    // A short last row keeps the column width of the rows above it.
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun SourceSection(
    source: ShownSource,
    nowMs: Long,
    modifier: Modifier = Modifier,
) = Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGapCompact),
) {
    Text(
        text = source.title,
        style = MaterialTheme.typography.eyebrow(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    source.items().forEach { item -> InfoItemRow(item, nowMs) }
}

@PreviewLightDark
@Preview(name = "Info panel", widthDp = 853, heightDp = 512)
@Composable
private fun InfoPanelPreview() {
    FemtoTheme {
        InfoPanel(snapshot = sampleInfoSnapshot(), onClose = {})
    }
}
