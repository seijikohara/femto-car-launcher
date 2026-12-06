package io.github.seijikohara.femto.ui.drawer

import android.content.ComponentName
import io.github.seijikohara.femto.data.apps.AppEntry
import io.github.seijikohara.femto.data.apps.DEFAULT_DRAWER_ICON_SIZE
import io.github.seijikohara.femto.data.apps.DEFAULT_DRAWER_LAYOUT
import io.github.seijikohara.femto.data.apps.DrawerIconSize
import io.github.seijikohara.femto.data.apps.DrawerLayout
import io.github.seijikohara.femto.data.apps.DrawerSettingsStore

/** Render state for the apps panel: the app query's [apps] and the stored display [options]. */
internal data class AppsPanelUiState(
    val apps: AppDrawerUiState,
    val options: DrawerOptions,
)

/** The apps panel's stored display options, as [DrawerSettingsStore] reads them. */
internal data class DrawerOptions(
    val layout: DrawerLayout,
    val iconSize: DrawerIconSize,
    /** Flattened component names in dock order. */
    val pinned: List<String>,
    /** Flattened component names left out of the list. */
    val hidden: Set<String>,
) {
    companion object {
        /**
         * The store's own fallbacks. The first open after the process starts shows
         * them until the stored values land (the pinned dock appears then); a later
         * open starts from the values the panel last showed.
         */
        val Default =
            DrawerOptions(
                layout = DEFAULT_DRAWER_LAYOUT,
                iconSize = DEFAULT_DRAWER_ICON_SIZE,
                pinned = emptyList(),
                hidden = emptySet(),
            )
    }
}

/**
 * Render state for the app drawer.
 *
 * [Content] with an empty [Content.apps] list is the legitimate
 * "no apps installed" case — it is distinct from [Loading], which
 * means the query has not finished yet, and from [Error], which means
 * the query failed. The drawer surface previously collapsed all three
 * into a blank grid, leaving the user unable to tell a slow or failed
 * query from a genuinely empty device.
 */
internal sealed interface AppDrawerUiState {
    data object Loading : AppDrawerUiState

    data class Content(
        val apps: List<AppEntry>,
        /**
         * Top-N most-recently-launched apps, most-recent-first (see
         * `RecentAppsPreferences.RECENT_APPS_MAX_COUNT`). Empty on a fresh
         * install / before the first drawer launch — the Recent row hides
         * itself entirely in that case rather than rendering blank.
         */
        val recentApps: List<AppEntry> = emptyList(),
    ) : AppDrawerUiState

    data object Error : AppDrawerUiState
}

/**
 * Drawer events handled by [AppDrawerViewModel].
 *
 * [Refresh] re-runs the app query: dispatched on every panel open (so
 * installs/uninstalls since the last open appear) and from the error state's
 * retry affordance.
 *
 * [Launch] starts an app and, on a resolved launch, records it in the recent
 * history — the panel is self-contained, so the launch side effect lives with
 * the query state rather than being threaded up to the Activity.
 *
 * [OpenAppInfo] and [RequestUninstall] are the long-press management actions:
 * both hand off to system UI (the App-info page, the uninstall confirmation)
 * through the same self-contained seam idiom as [Launch].
 *
 * [TogglePin], [ToggleHide], [ToggleLayout], [SelectIconSize] and
 * [ReorderPins] write the stored [DrawerOptions]. The ViewModel runs each
 * write on its own scope, so a write made just before the panel closes still
 * lands.
 */
internal sealed interface AppDrawerAction {
    data object Refresh : AppDrawerAction

    data class Launch(
        val componentName: ComponentName,
    ) : AppDrawerAction

    data class OpenAppInfo(
        val componentName: ComponentName,
    ) : AppDrawerAction

    data class RequestUninstall(
        val componentName: ComponentName,
    ) : AppDrawerAction

    data class TogglePin(
        val componentName: ComponentName,
    ) : AppDrawerAction

    data class ToggleHide(
        val componentName: ComponentName,
    ) : AppDrawerAction

    /** Switch to the layout the panel does not show (grid to list, list to grid). */
    data object ToggleLayout : AppDrawerAction

    data class SelectIconSize(
        val iconSize: DrawerIconSize,
    ) : AppDrawerAction

    /** Store [order] (flattened component names) as the dock's new order. */
    data class ReorderPins(
        val order: List<String>,
    ) : AppDrawerAction
}
