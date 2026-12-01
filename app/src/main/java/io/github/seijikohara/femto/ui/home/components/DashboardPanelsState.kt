package io.github.seijikohara.femto.ui.home.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.seijikohara.femto.data.places.PlaceTarget

/**
 * The dashboard's seven maximize panels. The order is the order an outside tap
 * dismisses them in ([DashboardPanelsState.firstOpen]) and the order the saved
 * state lists them in.
 */
internal enum class DashboardPanel { NOW_PLAYING, CALENDAR, WEATHER, TRIP, VIDEO, APPS, DESTINATION }

/**
 * Hold which maximize panels are open, one flag per [DashboardPanel], and the
 * map point a long press picked for the destination panel ([mapPick]).
 * DashboardScaffold holds one through [rememberDashboardPanelsState], one level
 * above the overlay tree, so one dismiss definition drives the outside-tap
 * catchers on both sides of the dock inset.
 */
@Stable
internal class DashboardPanelsState(
    open: List<Boolean> = DashboardPanel.entries.map { false },
) {
    // One snapshot state per panel, so a reader of one panel's flag does not
    // recompose when another panel opens or closes.
    private val flags = DashboardPanel.entries.map { mutableStateOf(open[it.ordinal]) }

    fun isOpen(panel: DashboardPanel): Boolean = flags[panel.ordinal].value

    fun open(panel: DashboardPanel) {
        flags[panel.ordinal].value = true
    }

    fun close(panel: DashboardPanel) {
        flags[panel.ordinal].value = false
    }

    /** The panel an outside tap closes: the first open one, in [DashboardPanel] order. */
    val firstOpen: DashboardPanel? get() = DashboardPanel.entries.firstOrNull(::isOpen)

    /** Close every panel but [keep]: what opening a dock panel does to the one underneath. */
    fun closeAllBut(keep: DashboardPanel) = DashboardPanel.entries.filter { it != keep }.forEach(::close)

    // Not saved: the destination panel's ViewModel takes the point and keeps it
    // from then on, across a rotation too (see DestinationPanelHost).
    var mapPick: PlaceTarget.Point? by mutableStateOf(null)

    companion object {
        // The flags as booleans in [DashboardPanel] order, so no enum name
        // enters the saved state.
        val Saver: Saver<DashboardPanelsState, Any> =
            listSaver(
                save = { state -> DashboardPanel.entries.map(state::isOpen) },
                restore = ::DashboardPanelsState,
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
@Stable
internal class MapCameraBridge {
    var following by mutableStateOf(true)
    var bearingDeg by mutableFloatStateOf(0f)
    var recenterNonce by mutableIntStateOf(0)
}
