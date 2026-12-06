package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.apps.DrawerIconSize
import io.github.seijikohara.femto.data.apps.DrawerLayout
import io.github.seijikohara.femto.data.apps.DrawerSettingsStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory [DrawerSettingsStore] for view-model tests: every setter mutates a
 * [MutableStateFlow] synchronously, so a test sees the write with no DataStore
 * IO and no cross-dispatcher timing. Defaults match the read-path fallback
 * (grid, medium icons, nothing pinned or hidden).
 */
internal class FakeDrawerSettingsStore : DrawerSettingsStore {
    private val layoutState = MutableStateFlow(DrawerLayout.GRID)
    private val iconSizeState = MutableStateFlow(DrawerIconSize.MEDIUM)
    private val pinnedState = MutableStateFlow<List<String>>(emptyList())
    private val hiddenState = MutableStateFlow<Set<String>>(emptySet())

    override val layout: Flow<DrawerLayout> = layoutState
    override val iconSize: Flow<DrawerIconSize> = iconSizeState
    override val pinned: Flow<List<String>> = pinnedState
    override val hidden: Flow<Set<String>> = hiddenState

    override suspend fun setLayout(value: DrawerLayout) {
        layoutState.value = value
    }

    override suspend fun setIconSize(value: DrawerIconSize) {
        iconSizeState.value = value
    }

    override suspend fun togglePinned(flattenedComponent: String) {
        pinnedState.update { if (flattenedComponent in it) it - flattenedComponent else it + flattenedComponent }
    }

    override suspend fun setPinnedOrder(value: List<String>) {
        pinnedState.value = value
    }

    override suspend fun toggleHidden(flattenedComponent: String) {
        hiddenState.update { if (flattenedComponent in it) it - flattenedComponent else it + flattenedComponent }
    }
}
