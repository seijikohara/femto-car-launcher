package io.github.seijikohara.femto.testfixtures

import android.content.ComponentName
import io.github.seijikohara.femto.data.apps.AppEntry
import io.github.seijikohara.femto.data.apps.DrawerSettingsStore
import io.github.seijikohara.femto.ui.drawer.AppDrawerViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Build an [AppDrawerViewModel] for tests. Every collaborator but the query and the store defaults to an inert one: no
 * launch history, no package changes, a launch that resolves nothing, and launch records, app-info and uninstall
 * requests that go nowhere; a test passes only the ones it reads or stages.
 */
internal fun appDrawerViewModel(
    queryApps: suspend () -> List<AppEntry>,
    drawerSettings: DrawerSettingsStore,
    recentComponents: Flow<List<String>> = emptyFlow(),
    launchApp: (ComponentName) -> Boolean = { false },
    recordLaunch: suspend (String) -> Unit = {},
    openAppInfo: (ComponentName) -> Unit = {},
    requestUninstall: (ComponentName) -> Unit = {},
    packageChanges: Flow<Unit> = emptyFlow(),
): AppDrawerViewModel =
    AppDrawerViewModel(
        queryApps = queryApps,
        drawerSettings = drawerSettings,
        recentComponents = recentComponents,
        launchApp = launchApp,
        recordLaunch = recordLaunch,
        openAppInfo = openAppInfo,
        requestUninstall = requestUninstall,
        packageChanges = packageChanges,
    )
