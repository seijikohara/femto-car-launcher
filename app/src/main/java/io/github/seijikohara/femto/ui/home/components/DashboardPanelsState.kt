package io.github.seijikohara.femto.ui.home.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.seijikohara.femto.data.places.PlaceTarget

/**
 * The dashboard's eight maximize panels. The saved state stores the open one
 * by its constant's name ([DashboardPanelsState.Saver]), so a constant's name
 * must not change; the order may.
 */
internal enum class DashboardPanel { NOW_PLAYING, CALENDAR, WEATHER, INFO, TRIP, VIDEO, APPS, DESTINATION }

/**
 * Hold which maximize panel is [open], at most one, and the map point a long
 * press picked for the destination panel ([mapPick]). DashboardScaffold holds
 * one through [rememberDashboardPanelsState], one level above the overlay tree,
 * so one dismiss definition drives the outside-tap catchers on both sides of
 * the dock inset.
 */
internal class DashboardPanelsState(
    initiallyOpen: DashboardPanel? = null,
) {
    /** The open panel, or null while none is: the one an outside tap closes. */
    var open: DashboardPanel? by mutableStateOf(initiallyOpen)
        private set

    fun isOpen(panel: DashboardPanel): Boolean = open == panel

    /** Open [panel] in place of the open one, whose exit starts in the same frame. */
    fun open(panel: DashboardPanel) {
        open = panel
    }

    /**
     * Close [panel] if it is the open one. A panel that is leaving because
     * another replaced it (its exit still composes it) closes nothing.
     */
    fun close(panel: DashboardPanel) {
        if (open == panel) open = null
    }

    // Not saved: the destination panel's ViewModel takes the point and keeps it
    // from then on, across a rotation too (see DestinationRoute).
    var mapPick: PlaceTarget.Point? by mutableStateOf(null)

    companion object {
        // The open panel's constant name, nothing while none is open. A name
        // this build does not know (one saved before a rename) restores no
        // open panel rather than failing.
        val Saver: Saver<DashboardPanelsState, String> =
            Saver(
                save = { state -> state.open?.name },
                restore = { name -> DashboardPanelsState(DashboardPanel.entries.firstOrNull { it.name == name }) },
            )
    }
}

/** Remember a [DashboardPanelsState] that keeps an open panel open across a recreation (rotation). */
@Composable
internal fun rememberDashboardPanelsState(): DashboardPanelsState =
    rememberSaveable(saver = DashboardPanelsState.Saver) { DashboardPanelsState() }

/**
 * Carry the live map's camera between the map and the map controls: whether
 * the camera [following] the vehicle, the map's [bearingDeg], and the
 * [recenterNonce] the locate button bumps to ask the map to follow again.
 */
internal class MapCameraBridge {
    var following by mutableStateOf(true)
    var bearingDeg by mutableFloatStateOf(0f)
    var recenterNonce by mutableIntStateOf(0)
}
