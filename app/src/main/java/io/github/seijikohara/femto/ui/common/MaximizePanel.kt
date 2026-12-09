package io.github.seijikohara.femto.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Lucide
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.ui.locale.uppercaseInResourceLanguage
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.eyebrow

/**
 * Shared full-screen "maximize" glass panel for the calendar and weather cards
 * and the video window, mirroring the music Now Playing panel: one glass sheet
 * floated inside the dashboard's dock-inset overlay region (the map shows
 * through, the dock stays operable). Renders a [PanelTopBar] — collapse (left) +
 * uppercased [title] eyebrow + the panel's [actions] (right) — over the caller's
 * [content], which lays out inside a [BoxWithConstraints] so it can reflow
 * portrait vs landscape. The system back gesture collapses via [onClose].
 */
@Composable
internal fun MaximizePanel(
    title: String,
    onClose: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) = GlassPanelSurface(
    onBack = onClose,
    hazeState = hazeState,
    glassConfig = glassConfig,
    modifier = modifier,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(FemtoDimens.CardPadding),
        verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
    ) {
        PanelTopBar(
            title = title,
            collapseLabel = stringResource(R.string.panel_collapse),
            onCollapse = onClose,
            actions = actions,
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f), content = content)
    }
}

/**
 * The top bar of the maximize panels: the collapse button (announced as
 * [collapseLabel]), an optional [titleLeading] glyph, the uppercased [title]
 * eyebrow taking the free width, then the panel's own [actions]. Every button
 * is a [PanelIconButton], so the bar clears the automotive tap floor.
 */
@Composable
internal fun PanelTopBar(
    title: String,
    collapseLabel: String,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    titleLeading: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit,
) = Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    PanelIconButton(
        icon = Lucide.ChevronDown,
        description = collapseLabel,
        onClick = onCollapse,
    )
    titleLeading?.invoke()
    Text(
        text = title.uppercaseInResourceLanguage(),
        style = MaterialTheme.typography.eyebrow(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier.weight(1f),
    )
    actions()
}

/**
 * The tap that expands a card or an overlay into its full panel, announced as
 * [label]. The label is the node's content description, not an `onClickLabel`:
 * a click label names only the click action, so TalkBack users and the tests
 * would not find the entry by it. The caller resolves [label] first, since the
 * semantics block is not composable.
 */
internal fun Modifier.expandOnClick(
    label: String,
    onClick: () -> Unit,
): Modifier = clickable(onClick = onClick).semantics { contentDescription = label }
