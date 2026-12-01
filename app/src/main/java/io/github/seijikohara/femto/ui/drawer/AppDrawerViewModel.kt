package io.github.seijikohara.femto.ui.drawer

import android.content.ComponentName
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.seijikohara.femto.data.apps.AppEntry
import io.github.seijikohara.femto.data.apps.AppsRepository
import io.github.seijikohara.femto.data.apps.DrawerLayout
import io.github.seijikohara.femto.data.apps.DrawerPreferences
import io.github.seijikohara.femto.data.apps.DrawerSettingsStore
import io.github.seijikohara.femto.data.apps.RecentAppsPreferences
import io.github.seijikohara.femto.data.apps.appKey
import io.github.seijikohara.femto.data.apps.key
import io.github.seijikohara.femto.data.common.WhileUiSubscribed
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "AppDrawerViewModel"

/**
 * Owns the apps panel's state per `.claude/rules/compose.md`: the app query and
 * the stored display options of [drawerSettings], which it also writes.
 *
 * [queryApps] is injected as a plain suspend seam so JVM tests exercise the
 * Loading/Content/Error transitions without Android types; production wires
 * [AppsRepository.queryApps] via [AppDrawerViewModelFactory].
 *
 * [recentComponents] is the launch-history store's ordered component list
 * (most-recent-first). Unlike [queryApps] it is collected while the panel
 * shows, not just on [AppDrawerAction.Refresh]: a launch from the very panel
 * currently open should bump the Recent row immediately, without waiting for
 * the next full app re-query.
 *
 * [launchApp] and [recordLaunch] are the launch side effect: injected as plain
 * seams (production wires [AppsRepository.launch] and
 * [RecentAppsPreferences.recordLaunch]) so the panel is self-contained and JVM
 * tests can assert the resolved-launch-only recents rule without Android types.
 * [openAppInfo] and [requestUninstall] follow the same idiom for the
 * long-press management actions.
 *
 * [packageChanges] mirrors [AppsRepository.packageChanges]: every emission
 * re-queries in place (no Loading flash) so an uninstall completing — or an
 * install landing — while the panel is open updates the grid without blanking
 * it or resetting scroll.
 *
 * [uiState] is shared [WhileUiSubscribed], so the launch history, the package
 * changes and the options are read only while the panel shows (and for the
 * grace after it closes). The ViewModel outlives the panel, so a reopened
 * panel starts from the state it last showed, the stored options and the app
 * list included. A list already showing is then re-queried in place, with no
 * Loading in between: on the [AppDrawerAction.Refresh] sent on every open, and
 * on every restart of the shared upstream, which also covers a panel left open
 * while the launcher was stopped past the grace. The restart re-queries an
 * error in place too, so a panel left open on one recovers without a retry.
 * Either way the installs and uninstalls made while no package change was
 * collected appear.
 */
internal class AppDrawerViewModel(
    private val queryApps: suspend () -> List<AppEntry>,
    private val drawerSettings: DrawerSettingsStore,
    recentComponents: Flow<List<String>>,
    private val launchApp: (ComponentName) -> Boolean,
    private val recordLaunch: suspend (String) -> Unit,
    private val openAppInfo: (ComponentName) -> Unit,
    private val requestUninstall: (ComponentName) -> Unit,
    packageChanges: Flow<Unit>,
) : ViewModel() {
    // Written by refresh() and the query whether or not the panel shows: the
    // Refresh of an open must land even if it arrives before the panel
    // subscribes.
    private val appsState = MutableStateFlow<AppDrawerUiState>(AppDrawerUiState.Loading)

    // Snapshot of the latest launch-history read: resolved into Content the
    // next time a query succeeds, and re-resolved in place below whenever
    // it changes while Content is already showing.
    private var latestRecentComponents: List<String> = emptyList()

    // The app query is single-flight: at most one queryApps() runs. A Refresh
    // or an upstream restart that finds one running joins it, because a query
    // started on the open or on the restart reads every change made while no
    // package change was collected. A package change that finds one running
    // sets rerunQuery, and exactly one more query follows the running one
    // (several changes collapse into it), because the running query may have
    // read the list before the change. Both fields are read and written only
    // on the main thread: onAction comes from the UI, and the upstream-start
    // hook, the package-change collector and the query loop all run on
    // viewModelScope (Dispatchers.Main.immediate).
    private var queryJob: Job? = null
    private var rerunQuery = false

    val uiState: StateFlow<AppsPanelUiState> =
        channelFlow {
            // Runs on every start of the shared upstream. Package changes went
            // uncollected while it was stopped, and a panel left open across
            // the stop gets no Refresh on its return, so a list or an error
            // already showing is re-queried here, in place. Over Loading a
            // query is already running or the open's first Refresh is about
            // to come, so nothing starts here.
            if (appsState.value != AppDrawerUiState.Loading) requestQuery(rerunIfRunning = false)
            launch {
                recentComponents.collect { recent ->
                    latestRecentComponents = recent
                    appsState.update { state ->
                        when (state) {
                            is AppDrawerUiState.Content -> {
                                state.copy(
                                    recentApps =
                                        resolveByOrder(state.apps, recent) { it.key },
                                )
                            }

                            else -> {
                                state
                            }
                        }
                    }
                }
            }
            launch { packageChanges.collect { requestQuery(rerunIfRunning = true) } }
            combine(
                appsState,
                combine(
                    drawerSettings.layout,
                    drawerSettings.iconSize,
                    drawerSettings.pinned,
                    drawerSettings.hidden,
                    ::DrawerOptions,
                ),
                ::AppsPanelUiState,
            ).collect { send(it) }
        }.stateIn(
            viewModelScope,
            WhileUiSubscribed,
            AppsPanelUiState(apps = AppDrawerUiState.Loading, options = DrawerOptions.Default),
        )

    fun onAction(action: AppDrawerAction) =
        when (action) {
            AppDrawerAction.Refresh -> refresh()
            is AppDrawerAction.Launch -> launchAndRecord(action.componentName)
            is AppDrawerAction.OpenAppInfo -> openAppInfo(action.componentName)
            is AppDrawerAction.RequestUninstall -> requestUninstall(action.componentName)
            is AppDrawerAction.TogglePin -> writeSettings { togglePinned(action.componentName.appKey) }
            is AppDrawerAction.ToggleHide -> writeSettings { toggleHidden(action.componentName.appKey) }
            AppDrawerAction.ToggleLayout -> toggleLayout()
            is AppDrawerAction.SelectIconSize -> writeSettings { setIconSize(action.iconSize) }
            is AppDrawerAction.ReorderPins -> writeSettings { setPinnedOrder(action.order) }
        }

    // The flip starts from the layout the panel shows: the menu item offers the
    // other one.
    private fun toggleLayout() =
        (if (uiState.value.options.layout == DrawerLayout.GRID) DrawerLayout.LIST else DrawerLayout.GRID)
            .let { next -> writeSettings { setLayout(next) } }

    // viewModelScope outlives the panel, so a write made just before it closes
    // still lands. The store catches and logs its own failures.
    private fun writeSettings(write: suspend DrawerSettingsStore.() -> Unit) {
        viewModelScope.launch { drawerSettings.write() }
    }

    // Only a resolved launch feeds the Recent row — a stale tile (its app
    // uninstalled since it was listed) never opened anything worth surfacing
    // again. viewModelScope outlives the panel's collapse-on-launch, so the
    // DataStore write always completes even as the launched app foregrounds.
    private fun launchAndRecord(componentName: ComponentName) {
        if (launchApp(componentName)) {
            viewModelScope.launch { recordLaunch(componentName.appKey) }
        }
    }

    // A list already showing stays up while it is re-queried: the panel opens
    // on it and the new list replaces it in place. Without a list, flip to
    // Loading first so a retry shows progress rather than a stale error.
    private fun refresh() {
        if (appsState.value !is AppDrawerUiState.Content) appsState.value = AppDrawerUiState.Loading
        requestQuery(rerunIfRunning = false)
    }

    // rerunQuery resets as each query starts: a change that arrived before
    // the start is read by that query, so only a later one asks for a rerun.
    private fun requestQuery(rerunIfRunning: Boolean) {
        if (queryJob?.isActive == true) {
            if (rerunIfRunning) rerunQuery = true
        } else {
            queryJob =
                viewModelScope.launch {
                    do {
                        rerunQuery = false
                        queryOnce()
                    } while (rerunQuery)
                }
        }
    }

    // The outcome follows what shows when the query ends, not who asked for
    // it: a failure turns Loading into Error, so a retry that joined a package
    // change's query never stays on Loading, and keeps a list already showing,
    // since the stale list beats blanking an open panel.
    private suspend fun queryOnce() {
        runCatching { queryApps() }
            .onSuccess { apps ->
                appsState.value =
                    AppDrawerUiState.Content(
                        apps = apps,
                        recentApps =
                            resolveByOrder(apps, latestRecentComponents) { it.key },
                    )
            }.onFailure {
                // runCatching also traps cancellation; rethrow so it never
                // renders as the Error state.
                if (it is CancellationException) throw it
                Log.e(TAG, "app query failed", it)
                appsState.update { state ->
                    if (state == AppDrawerUiState.Loading) AppDrawerUiState.Error else state
                }
            }
    }
}

/**
 * Wires the production [AppsRepository], [RecentAppsPreferences] and
 * [DrawerPreferences] without an UNCHECKED_CAST factory.
 */
internal val AppDrawerViewModelFactory: ViewModelProvider.Factory =
    viewModelFactory {
        initializer {
            val application = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
            // One repository / store instance backs both the query and the launch
            // side effect so a launch records against the same recents store the
            // Recent row reads.
            val appsRepository = AppsRepository(application)
            val recentApps = RecentAppsPreferences(application)
            AppDrawerViewModel(
                queryApps = appsRepository::queryApps,
                drawerSettings = DrawerPreferences(application),
                recentComponents = recentApps.recentComponents,
                launchApp = appsRepository::launch,
                recordLaunch = recentApps::recordLaunch,
                openAppInfo = appsRepository::openAppDetails,
                requestUninstall = appsRepository::requestUninstall,
                packageChanges = appsRepository.packageChanges,
            )
        }
    }
