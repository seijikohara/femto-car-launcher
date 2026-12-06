package io.github.seijikohara.femto.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.ui.common.ScreenHeader
import io.github.seijikohara.femto.ui.settings.components.AppearanceSection
import io.github.seijikohara.femto.ui.settings.components.LocationSection
import io.github.seijikohara.femto.ui.settings.components.MapSection
import io.github.seijikohara.femto.ui.settings.components.NavigationSection
import io.github.seijikohara.femto.ui.settings.components.PanelsSection
import io.github.seijikohara.femto.ui.settings.components.ScreenSection
import io.github.seijikohara.femto.ui.settings.components.SettingsCategoryDetail
import io.github.seijikohara.femto.ui.settings.components.SettingsCategoryList
import io.github.seijikohara.femto.ui.settings.components.SettingsCategoryRail
import io.github.seijikohara.femto.ui.settings.components.SystemSection
import io.github.seijikohara.femto.ui.settings.components.UnitsSection
import io.github.seijikohara.femto.ui.settings.components.UpdatesSection
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.PreviewLightDark

/**
 * In-app settings, laid out as a master-detail pair: a category rail / list
 * (see [SettingsCategoryRail], [SettingsCategoryList]) and a detail pane for
 * the selected category's rows (see [SettingsCategoryDetail]).
 * [BoxWithConstraints] reads the available width to pick the shape — never a
 * specific device: **wide** shows the navigation rail and the detail pane side
 * by side; **narrow** shows the category list until one is tapped, then
 * replaces it with the detail view (a back arrow returns to the list) — the
 * two-pane-to-list-detail fallback Android's own Settings app uses between a
 * tablet and a phone.
 *
 * Rows sit in segmented groups. A row carries a title plus the current value
 * as a summary; short single choices are connected toggle buttons and longer
 * ones open a radio dialog, boolean rows toggle an inline switch, numeric rows
 * host an inline slider, and the System rows link out.
 *
 * Pure UI — persisted changes flow up via [onAction]; host-level navigation and
 * system intents flow up via [onBack] and [destinations] so the screen stays
 * previewable and testable in isolation.
 */
@Composable
internal fun SettingsScreen(
    uiState: SettingsUiState,
    onAction: (SettingsAction) -> Unit,
    onBack: () -> Unit,
    destinations: SettingsDestinations,
    modifier: Modifier = Modifier,
    // The category to open on, with its detail showing in the narrow layout;
    // null opens on the category list (the first category, wide).
    initialCategory: SettingsCategoryId? = null,
) = Surface(
    modifier = modifier.fillMaxSize(),
    // Hosted in the settings bottom sheet: match the M3 sheet container colour so the
    // surface reads as the sheet rather than painting the opaque app background.
    color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(FemtoDimens.ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        ScreenHeader(title = stringResource(R.string.settings_title), onBack = onBack, titleGap = 12.dp)

        val categories = visibleSettingsCategories(uiState)
        val entries =
            settingsCategoryEntries(
                uiState = uiState,
                categories = categories,
                onAction = onAction,
                destinations = destinations,
            ).filter { it.id in categories }
        // Hoisted here (not the ViewModel): which category is showing is pure
        // navigation state, not a persisted setting. rememberSaveable keeps it
        // across rotation the same way the old per-section expand flags did.
        var selectedId by rememberSaveable { mutableStateOf(initialCategory ?: SettingsCategoryId.entries.first()) }
        // A selected category that is not listed gives way to the first one.
        // Navigation is the one that can be missing: it is listed only once the
        // routing data summary has arrived, which a sheet restored on Navigation
        // waits for, and not at all when reading that summary failed.
        val shownId = selectedId.takeIf { it in categories } ?: categories.first()
        // Narrow list-detail only — whether the detail view covers the list.
        // Meaningless in the wide layout, where the rail and detail pane are
        // always both visible side by side.
        var showDetail by rememberSaveable { mutableStateOf(initialCategory != null) }
        // The Updates entry carries the dock's update dot whenever an update is
        // on offer. Unlike the dock's, this one is not motion-gated: the person is
        // already in Settings, where the section itself holds the steps that
        // must wait.
        val badged = if (uiState.updates.updateOffered) setOf(SettingsCategoryId.UPDATES) else emptySet()

        BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
            if (maxWidth >= SettingsWidePaneBreakpoint) {
                SettingsWidePane(
                    categories = categories,
                    entries = entries,
                    selectedId = shownId,
                    onSelect = { selectedId = it },
                    onAction = onAction,
                    badged = badged,
                )
            } else {
                SettingsNarrowPane(
                    categories = categories,
                    entries = entries,
                    selectedId = shownId,
                    showDetail = showDetail,
                    badged = badged,
                    onSelect = {
                        selectedId = it
                        showDetail = true
                    },
                    onBack = { showDetail = false },
                    onAction = onAction,
                )
            }
        }
    }
}

// The wide shape: the category rail (at the expanded rail's own width) beside
// a detail pane filling the rest of the row, both spanning the full available
// height so each scrolls independently of the other.
@Composable
private fun SettingsWidePane(
    categories: List<SettingsCategoryId>,
    entries: List<SettingsCategoryEntry>,
    selectedId: SettingsCategoryId,
    onSelect: (SettingsCategoryId) -> Unit,
    onAction: (SettingsAction) -> Unit,
    modifier: Modifier = Modifier,
    badged: Set<SettingsCategoryId> = emptySet(),
) = Row(
    modifier = modifier.fillMaxSize(),
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.ScreenPadding),
) {
    SettingsCategoryRail(
        categories = categories,
        selectedId = selectedId,
        onSelect = onSelect,
        modifier = Modifier.fillMaxHeight(),
        badged = badged,
    )
    SelectedCategoryDetail(
        entry = entries.first { it.id == selectedId },
        onAction = onAction,
        modifier = Modifier.weight(1f).fillMaxHeight(),
    )
}

// The narrow list-detail shape: the category list fills the pane until a
// category is selected, then the detail view (with a back arrow to return)
// replaces it — only one of the two is ever composed at a time.
@Composable
private fun SettingsNarrowPane(
    categories: List<SettingsCategoryId>,
    entries: List<SettingsCategoryEntry>,
    selectedId: SettingsCategoryId,
    showDetail: Boolean,
    onSelect: (SettingsCategoryId) -> Unit,
    onBack: () -> Unit,
    onAction: (SettingsAction) -> Unit,
    modifier: Modifier = Modifier,
    badged: Set<SettingsCategoryId> = emptySet(),
) = Box(modifier = modifier.fillMaxSize()) {
    if (showDetail) {
        SelectedCategoryDetail(
            entry = entries.first { it.id == selectedId },
            onAction = onAction,
            modifier = Modifier.fillMaxSize(),
            onBack = onBack,
        )
    } else {
        SettingsCategoryList(
            categories = categories,
            selectedId = selectedId,
            onSelect = onSelect,
            modifier = Modifier.fillMaxSize(),
            badged = badged,
        )
    }
}

// The selected category's detail, shared by both panes so the header's reset
// sends the same action whatever the window width; only the narrow pane passes
// [onBack], for the arrow that returns to the category list.
@Composable
private fun SelectedCategoryDetail(
    entry: SettingsCategoryEntry,
    onAction: (SettingsAction) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) = SettingsCategoryDetail(
    title = stringResource(entry.id.titleRes),
    onBack = onBack,
    onReset = entry.id.sectionId?.let { sectionId -> { onAction(SettingsAction.ResetSection(sectionId)) } },
    content = entry.content,
    modifier = modifier,
)

// One entry per Settings category: pairs a [SettingsCategoryId] with the rows
// composable it drives. Built once per SettingsScreen composition so the wide
// and narrow shapes above look up the very same selected entry. The per-
// category *Section composables (AppearanceSection, ScreenSection, ...) own
// only their rows now — title and reset wiring live once here (via
// SettingsCategoryId.titleRes / sectionId), not duplicated per section as
// they were when each section wrapped itself in the old collapsible card.
private data class SettingsCategoryEntry(
    val id: SettingsCategoryId,
    val content: @Composable () -> Unit,
)

@Composable
private fun settingsCategoryEntries(
    uiState: SettingsUiState,
    categories: List<SettingsCategoryId>,
    onAction: (SettingsAction) -> Unit,
    destinations: SettingsDestinations,
): List<SettingsCategoryEntry> =
    listOf(
        SettingsCategoryEntry(SettingsCategoryId.APPEARANCE) {
            AppearanceSection(uiState = uiState, onAction = onAction, onOpenFontPicker = destinations.openFontPicker)
        },
        SettingsCategoryEntry(SettingsCategoryId.SCREEN) {
            ScreenSection(uiState = uiState, onAction = onAction)
        },
        SettingsCategoryEntry(SettingsCategoryId.UNITS) {
            UnitsSection(uiState = uiState, onAction = onAction)
        },
        SettingsCategoryEntry(SettingsCategoryId.MAP) {
            MapSection(
                uiState = uiState,
                onAction = onAction,
                onOpenDocument = destinations.openDocument,
                onOpenOfflineRegions = destinations.openOfflineRegions,
                onOpenRoutingData = destinations.openRoutingData,
            )
        },
        SettingsCategoryEntry(SettingsCategoryId.NAVIGATION) {
            NavigationSection(uiState = uiState, onAction = onAction)
        },
        SettingsCategoryEntry(SettingsCategoryId.LOCATION) {
            LocationSection(uiState = uiState, onAction = onAction)
        },
        SettingsCategoryEntry(SettingsCategoryId.PANELS) {
            PanelsSection(
                uiState = uiState,
                onAction = onAction,
                onOpenSystemSettings = destinations.openSystemSettings,
            )
        },
        SettingsCategoryEntry(SettingsCategoryId.UPDATES) {
            UpdatesSection(uiState = uiState, onAction = onAction, onOpenDocument = destinations.openDocument)
        },
        SettingsCategoryEntry(SettingsCategoryId.SYSTEM) {
            SystemSection(
                categories = categories,
                onAction = onAction,
                onOpenNotificationAccess = destinations.openNotificationAccess,
                onOpenSystemSettings = destinations.openSystemSettings,
                onOpenDiagnostics = destinations.openDiagnostics,
                onOpenLicenses = destinations.openLicenses,
                onOpenDocument = destinations.openDocument,
            )
        },
    )

@PreviewLightDark
@Composable
private fun SettingsScreenPreview() {
    FemtoTheme {
        SettingsScreen(
            uiState = SettingsUiState.Initial,
            onAction = {},
            onBack = {},
            destinations = SettingsDestinations.None,
        )
    }
}

// The width above which the rail + detail pane both fit comfortably: the
// expanded navigation rail's 220 dp minimum width plus a detail pane wide
// enough to host a slider row's title/value pair without crowding.
private val SettingsWidePaneBreakpoint: Dp = 640.dp
