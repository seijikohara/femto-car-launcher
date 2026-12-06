package io.github.seijikohara.femto.data.apps

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

// The drawerDataStore delegate is a process-wide singleton bound to the first
// Application's filesDir, while Robolectric hands each test method a fresh
// Application. The store has no reset of its own, so every test clears the raw
// store first and never sees a prior test's writes.
@RunWith(RobolectricTestRunner::class)
class DrawerPreferencesTest {
    @Test
    fun `pins keep the order they were pinned in`() =
        runTest {
            val store = clearedStore()

            // Pins keep insertion order, not label/alphabetical order.
            store.togglePinned(OTHER)
            store.togglePinned(COMPONENT)

            assertEquals(listOf(OTHER, COMPONENT), store.pinned.first())
        }

    @Test
    fun `a wholesale reorder replaces the pin order verbatim`() =
        runTest {
            val store = clearedStore()
            store.togglePinned(OTHER)
            store.togglePinned(COMPONENT)

            // A wholesale reorder (drag commit) replaces the order verbatim.
            store.setPinnedOrder(listOf(COMPONENT, OTHER))
            assertEquals(listOf(COMPONENT, OTHER), store.pinned.first())
            store.setPinnedOrder(listOf(OTHER, COMPONENT))
            assertEquals(listOf(OTHER, COMPONENT), store.pinned.first())
        }

    @Test
    fun `unpinning removes the pin and re-pinning appends it at the end`() =
        runTest {
            val store = clearedStore()
            store.togglePinned(OTHER)
            store.togglePinned(COMPONENT)

            store.togglePinned(COMPONENT)
            assertEquals(listOf(OTHER), store.pinned.first())

            // Re-pinning appends at the end.
            store.togglePinned(COMPONENT)
            assertEquals(listOf(OTHER, COMPONENT), store.pinned.first())
        }

    @Test
    fun `the icon size reads MEDIUM when unset and round-trips every preset`() =
        runTest {
            val store = clearedStore()

            assertEquals(DrawerIconSize.MEDIUM, store.iconSize.first())
            DrawerIconSize.entries.forEach { size ->
                store.setIconSize(size)
                assertEquals(size, store.iconSize.first())
            }
        }

    @Test
    fun `the layout reads GRID when unset and round-trips every layout`() =
        runTest {
            val store = clearedStore()

            assertEquals(DrawerLayout.GRID, store.layout.first())
            DrawerLayout.entries.forEach { layout ->
                store.setLayout(layout)
                assertEquals(layout, store.layout.first())
            }
        }

    @Test
    fun `toggleHidden hides a component and a second toggle shows it again`() =
        runTest {
            val store = clearedStore()

            assertEquals(emptySet(), store.hidden.first())
            store.toggleHidden(COMPONENT)
            store.toggleHidden(OTHER)
            assertEquals(setOf(COMPONENT, OTHER), store.hidden.first())

            store.toggleHidden(COMPONENT)
            assertEquals(setOf(OTHER), store.hidden.first())
        }

    private suspend fun clearedStore(): DrawerPreferences {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.drawerDataStore.edit { it.clear() }
        return DrawerPreferences(context)
    }

    private companion object {
        const val COMPONENT = "com.example.music/.MainActivity"
        const val OTHER = "com.example.maps/.MapsActivity"
    }
}

class ResolvePinnedOrderTest {
    @Test
    fun `returns ordered entries from the order string`() =
        assertEquals(
            listOf("b/.B", "a/.A"),
            resolvePinnedOrder(order = "b/.B\na/.A", legacy = setOf("z/.Z")),
        )

    @Test
    fun `falls back to the legacy set sorted when no order exists`() =
        assertEquals(
            listOf("a/.A", "b/.B"),
            resolvePinnedOrder(order = null, legacy = setOf("b/.B", "a/.A")),
        )

    @Test
    fun `returns empty when neither key exists`() =
        assertEquals(emptyList(), resolvePinnedOrder(order = null, legacy = null))

    @Test
    fun `drops empty segments from a blank order string`() =
        assertEquals(emptyList(), resolvePinnedOrder(order = "", legacy = null))
}
