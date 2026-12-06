package io.github.seijikohara.femto.ui.drawer

import io.github.seijikohara.femto.data.apps.DrawerLayout
import io.github.seijikohara.femto.ui.common.matchesQuery

/**
 * Filter [items] by [query] against [labelOf], ranking prefix matches before
 * substring matches (both case-insensitive, both keeping input order) so one
 * typed letter surfaces the apps starting with it. A blank query returns
 * [items] unchanged.
 */
internal fun <T> filterAndRank(
    items: List<T>,
    query: String,
    labelOf: (T) -> String,
): List<T> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return items
    val (prefix, substring) =
        items
            .filter { labelOf(it).matchesQuery(trimmed) }
            .partition { labelOf(it).startsWith(trimmed, ignoreCase = true) }
    return prefix + substring
}

/**
 * Return the layout the drawer should render: the list layout while a query is
 * active (labels are the primary signal when searching), otherwise the
 * [persisted] preference. Never writes the persisted value.
 */
internal fun effectiveLayout(
    persisted: DrawerLayout,
    query: String,
): DrawerLayout = if (query.isBlank()) persisted else DrawerLayout.LIST

/**
 * Drop the [items] whose [keyOf] is in [hidden], unless [showHidden] (the
 * display option that reveals them so they can be unhidden) is on. The grid,
 * the list and the Recent row pass through here; the pinned dock does not, so
 * a hidden pin stays in the dock.
 */
internal fun <T> withoutHidden(
    items: List<T>,
    hidden: Set<String>,
    showHidden: Boolean,
    keyOf: (T) -> String,
): List<T> = if (showHidden) items else items.filterNot { keyOf(it) in hidden }

/**
 * Resolve [order] (component/package keys) against [items] via [keyOf],
 * preserving [order]'s sequence and silently dropping a key with no matching
 * item. Shared by the Pinned dock and the Recent row — both can reference an
 * app uninstalled since it was pinned / launched.
 */
internal fun <T> resolveByOrder(
    items: List<T>,
    order: List<String>,
    keyOf: (T) -> String,
): List<T> {
    val byKey = items.associateBy(keyOf)
    return order.mapNotNull { byKey[it] }
}
