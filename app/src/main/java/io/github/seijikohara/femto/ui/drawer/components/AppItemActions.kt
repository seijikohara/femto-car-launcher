package io.github.seijikohara.femto.ui.drawer.components

import android.content.ComponentName

/**
 * The per-app callbacks every drawer app surface (grid tile, list row, recent
 * tile) and its long-press [AppItemMenu] hand up, grouped so a new menu action
 * changes one type instead of every composable between the panel and the tile.
 *
 * No defaults: a surface that forgets a callback fails to compile. Callers
 * `remember` the instance, because equality compares the lambdas and a fresh
 * instance per recomposition would stop every child from skipping.
 */
internal data class AppItemActions(
    val launch: (ComponentName) -> Unit,
    val togglePin: (ComponentName) -> Unit,
    val toggleHide: (ComponentName) -> Unit,
    val openAppInfo: (ComponentName) -> Unit,
    val requestUninstall: (ComponentName) -> Unit,
)
