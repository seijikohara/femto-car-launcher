package io.github.seijikohara.femto.data.dock

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.seijikohara.femto.data.common.catchIoAsDefaults
import io.github.seijikohara.femto.data.common.editOrLog
import io.github.seijikohara.femto.data.common.joinStoredList
import io.github.seijikohara.femto.data.common.resetOnCorruption
import io.github.seijikohara.femto.data.common.splitStoredList
import io.github.seijikohara.femto.data.common.toEnumOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.enums.enumEntries

/**
 * Stable identity for each dock nav destination, independent of its rendered
 * position. The declaration order is the factory default order (today's
 * Phone / Apps / Music / Navigation / Browser / Assistant / Settings dock) —
 * [DashboardDock][io.github.seijikohara.femto.ui.home.components.DashboardDock]
 * maps each id to its icon / label / action.
 */
internal enum class DockNavId { PHONE, APPS, MUSIC, NAVIGATION, BROWSER, ASSISTANT, SETTINGS }

/**
 * Stable identity for each dock status-cluster indicator, independent of its
 * rendered position. The declaration order is the factory default order
 * (today's cellular / Wi-Fi / Bluetooth / GPS / battery cluster) —
 * [StatusCluster][io.github.seijikohara.femto.ui.home.components.StatusCluster]
 * maps each id to its rendered icon(s).
 */
internal enum class DockStatusId { CELLULAR, WIFI, BLUETOOTH, GPS, BATTERY }

// A dock-id name can never contain a newline, so it is a safe join separator
// for a persisted order list (mirrors DrawerPreferences' PIN_SEPARATOR).
private const val ORDER_SEPARATOR = "\n"

/**
 * Resolve a persisted, newline-joined order string into the full ordered list
 * of [T]: entries named in [persisted] are kept in that order (a name that no
 * longer matches any [T] entry — a removed / renamed id — is silently
 * dropped), then every [T] entry absent from that list (added to the enum
 * since, or [persisted] itself null/blank) is appended in [T]'s own
 * declaration order. The read path therefore never loses or duplicates an
 * entry across an enum change, and a fresh / cleared store resolves to
 * exactly [T]'s declared order — today's factory default.
 */
internal inline fun <reified T : Enum<T>> resolveDockOrder(persisted: String?): List<T> {
    val all = enumEntries<T>()
    val kept =
        persisted
            ?.splitStoredList(ORDER_SEPARATOR)
            ?.mapNotNull { name -> name.toEnumOrNull<T>() }
            ?.distinct()
            ?: emptyList()
    return kept + all.filterNot { it in kept }
}

/**
 * Resolve a persisted name set into a [T] set, dropping any name that no
 * longer matches a [T] entry (a removed / renamed id).
 */
internal inline fun <reified T : Enum<T>> resolveDockHidden(persisted: Set<String>?): Set<T> =
    persisted
        ?.mapNotNull { name -> name.toEnumOrNull<T>() }
        ?.toSet()
        ?: emptySet()

/**
 * Swap [id] one step toward [direction] (-1 = left/earlier, +1 = right/later)
 * within the VISIBLE order — [order] with [hidden] filtered out — and return
 * the resulting full order. The two visible ids trade places; every hidden id
 * keeps its own slot in [order] exactly where it was, so a hidden id sitting
 * between them is unaffected. A no-op (returns [order] unchanged) when [id] is
 * missing from [order] or already at the visible edge in that direction —
 * the caller (the dock's long-press menu) is expected to omit the Move item
 * in that case, so this is a defensive fallback, not the primary guard.
 */
internal fun <T> moveWithinVisible(
    order: List<T>,
    hidden: Set<T>,
    id: T,
    direction: Int,
): List<T> {
    val visible = order.filterNot { it in hidden }
    val fromVisibleIndex = visible.indexOf(id)
    val toVisibleIndex = fromVisibleIndex + direction
    if (fromVisibleIndex == -1 || toVisibleIndex !in visible.indices) return order
    val neighbor = visible[toVisibleIndex]
    val fromIndex = order.indexOf(id)
    val neighborIndex = order.indexOf(neighbor)
    return order.toMutableList().apply {
        this[fromIndex] = neighbor
        this[neighborIndex] = id
    }
}

// Merge a reordered VISIBLE nav list back into the full order, keeping hidden
// ids at their original absolute slots (so an unhide later restores them where
// they were) — the same invariant DockPreferences.moveWithinVisible enforces for
// step-moves, here for a whole-list drag commit.
internal fun mergeVisibleOrder(
    fullOrder: List<DockNavId>,
    hidden: Set<DockNavId>,
    reorderedVisible: List<DockNavId>,
): List<DockNavId> {
    val next = reorderedVisible.iterator()
    return fullOrder.map { id -> if (id in hidden) id else next.next() }
}

/**
 * Return this hidden nav set with [id] shown again if hidden, or hidden if
 * shown — unless hiding it would hide every nav id: that hide is refused and
 * the set comes back unchanged. [DockPreferences.toggleNavHidden] and the
 * test fake both apply this one rule.
 */
internal fun Set<DockNavId>.toggledKeepingOneVisible(id: DockNavId): Set<DockNavId> =
    when {
        id in this -> this - id
        (this + id).containsAll(DockNavId.entries) -> this
        else -> this + id
    }

private val Context.dockDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "dock_preferences",
    corruptionHandler = resetOnCorruption(TAG),
)

private const val TAG = "DockPreferences"

/**
 * Read/write surface for the dock's nav-button and status-indicator layout:
 * each set's order plus which ids are hidden. [DockPreferences] is the
 * DataStore-backed production implementation, modelled on [DrawerPreferences]
 * [io.github.seijikohara.femto.data.apps.DrawerPreferences].
 */
internal interface DockSettingsStore {
    val navOrder: Flow<List<DockNavId>>
    val navHidden: Flow<Set<DockNavId>>
    val statusOrder: Flow<List<DockStatusId>>
    val statusHidden: Flow<Set<DockStatusId>>

    /** Replace the nav order wholesale (the dock's drag-reorder commit). */
    suspend fun setNavOrder(value: List<DockNavId>)

    /** Hide [id] if currently shown, show it again if currently hidden. */
    suspend fun toggleNavHidden(id: DockNavId)

    /**
     * Hide [id] if currently shown, show it again if currently hidden. Unlike
     * [toggleNavHidden] there is no keep-one floor: the status cluster is
     * read-only, so an empty one strands no action, and Settings > Screen can
     * bring the whole cluster back once no indicator is left to long-press.
     */
    suspend fun toggleStatusHidden(id: DockStatusId)

    /**
     * Show every status indicator, or hide every one — the whole-cluster switch
     * behind Settings > Screen. Showing clears the hidden set rather than
     * restoring a previous per-indicator selection: that set is the single home
     * for which indicators show, and remembering a pre-hide subset would need a
     * second one that could disagree with it.
     */
    suspend fun setStatusClusterVisible(visible: Boolean)

    /** Swap [id] one step left/earlier (-1) or right/later (+1) within the visible status order. */
    suspend fun moveStatus(
        id: DockStatusId,
        direction: Int,
    )

    /** Restore the nav and status order/hidden sets to their factory defaults. */
    suspend fun resetToDefaults()
}

internal class DockPreferences(
    private val context: Context,
) : DockSettingsStore {
    private val prefs: Flow<Preferences> = context.dockDataStore.data.catchIoAsDefaults(TAG)

    override val navOrder: Flow<List<DockNavId>> =
        prefs.map { prefs -> resolveDockOrder(prefs[NAV_ORDER_KEY]) }

    override val navHidden: Flow<Set<DockNavId>> =
        prefs.map { prefs -> resolveDockHidden(prefs[NAV_HIDDEN_KEY]) }

    override val statusOrder: Flow<List<DockStatusId>> =
        prefs.map { prefs -> resolveDockOrder(prefs[STATUS_ORDER_KEY]) }

    override val statusHidden: Flow<Set<DockStatusId>> =
        prefs.map { prefs -> resolveDockHidden(prefs[STATUS_HIDDEN_KEY]) }

    override suspend fun setNavOrder(value: List<DockNavId>) {
        context.dockDataStore.editOrLog(
            TAG,
        ) { it[NAV_ORDER_KEY] = value.map { id -> id.name }.joinStoredList(ORDER_SEPARATOR) }
    }

    override suspend fun toggleNavHidden(id: DockNavId) {
        context.dockDataStore.editOrLog(TAG) { prefs ->
            val current = resolveDockHidden<DockNavId>(prefs[NAV_HIDDEN_KEY])
            val updated = current.toggledKeepingOneVisible(id)
            // Never hide the last visible button — the dock must keep at least one
            // actionable id. The edit menu gates this too, but the invariant belongs
            // at the data SSOT so any future caller cannot empty the dock. A refused
            // hide is the only toggle that leaves the set equal; it writes nothing.
            if (updated == current) return@editOrLog
            prefs[NAV_HIDDEN_KEY] = updated.mapTo(mutableSetOf()) { it.name }
        }
    }

    override suspend fun toggleStatusHidden(id: DockStatusId) {
        context.dockDataStore.editOrLog(TAG) { prefs ->
            val current = resolveDockHidden<DockStatusId>(prefs[STATUS_HIDDEN_KEY])
            // No keep-one floor here, deliberately: toggleNavHidden's floor keeps the
            // dock ACTIONABLE, and read-only indicators have nothing to keep reachable.
            val updated = if (id in current) current - id else current + id
            prefs[STATUS_HIDDEN_KEY] = updated.mapTo(mutableSetOf()) { it.name }
        }
    }

    override suspend fun setStatusClusterVisible(visible: Boolean) {
        context.dockDataStore.editOrLog(TAG) { prefs ->
            prefs[STATUS_HIDDEN_KEY] =
                if (visible) mutableSetOf() else DockStatusId.entries.mapTo(mutableSetOf()) { it.name }
        }
    }

    override suspend fun moveStatus(
        id: DockStatusId,
        direction: Int,
    ) {
        context.dockDataStore.editOrLog(TAG) { prefs ->
            val order = resolveDockOrder<DockStatusId>(prefs[STATUS_ORDER_KEY])
            val hidden = resolveDockHidden<DockStatusId>(prefs[STATUS_HIDDEN_KEY])
            prefs[STATUS_ORDER_KEY] =
                moveWithinVisible(order, hidden, id, direction).map { it.name }.joinStoredList(ORDER_SEPARATOR)
        }
    }

    // Clearing every key makes the read path above fall back to each enum's
    // declared order with an empty hidden set — today's factory default dock.
    override suspend fun resetToDefaults() {
        context.dockDataStore.editOrLog(TAG) { it.clear() }
    }

    private companion object {
        val NAV_ORDER_KEY = stringPreferencesKey("dock_nav_order")
        val NAV_HIDDEN_KEY = stringSetPreferencesKey("dock_nav_hidden")
        val STATUS_ORDER_KEY = stringPreferencesKey("dock_status_order")
        val STATUS_HIDDEN_KEY = stringSetPreferencesKey("dock_status_hidden")
    }
}
