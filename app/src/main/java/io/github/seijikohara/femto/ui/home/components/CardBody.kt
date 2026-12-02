package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.seijikohara.femto.ui.common.expandOnClick
import io.github.seijikohara.femto.ui.theme.FemtoDimens

/**
 * The body of the weather and calendar cards: a fixed [head] over a [body] that
 * scrolls beneath it, the whole card one expand tap ([expandLabel], [onExpand]).
 * The compact padding and gap pack both into the short head-unit info-pane
 * card. weight(1f) bounds the body to the card's leftover height, so the scroll
 * has a real viewport and every row renders: overflow scrolls rather than being
 * dropped whole (contrast FitWholeRows, still used by the maximize panels). The
 * body has no clickable children, so Compose routes a tap to the expand click
 * and a vertical drag to the scroll without a nested-gesture conflict.
 *
 * Call it inside the data branch of the card's state dissolve, never around the
 * dissolve: the scroll state then lives as long as that branch, so a refresh
 * keeps the user's scroll position and only a pass through another state resets
 * it. A fade keyed on the data goes in [head], above the scrolling body, for the
 * same reason (see [io.github.seijikohara.femto.ui.theme.Motion.ContentCrossfade]).
 */
@Composable
internal fun ExpandableCardBody(
    expandLabel: String,
    onExpand: () -> Unit,
    head: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    body: @Composable ColumnScope.() -> Unit,
) {
    val bodyScroll = rememberScrollState()
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .expandOnClick(expandLabel, onExpand)
                .padding(FemtoDimens.CardPaddingCompact),
        verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGapCompact),
    ) {
        head()
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(bodyScroll),
            verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGapCompact),
            content = body,
        )
    }
}
