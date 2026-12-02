package io.github.seijikohara.femto.ui.destination

import androidx.annotation.StringRes
import io.github.seijikohara.femto.data.location.VehicleMotion
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.ReceivedPlace
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.data.routing.RouteConditions
import io.github.seijikohara.femto.data.voice.VoiceState
import java.util.Locale

/**
 * State for the destination panel. [motion] is the shared vehicle-motion
 * verdict (`LocationGraph.vehicleMotion()`); [typingAllowed] derives from it
 * the gate on every edit that involves typing — the text field, saving,
 * renaming and deleting places — while voice and a tap on a saved place work in every
 * motion state (issue #389, Safety).
 *
 * [handOffAvailable] is false when no installed app takes a destination; the
 * panel then hands off nothing and says why. It reads true until checked, so a
 * hand-off that works is never blocked by a check that has not run.
 *
 * [routeAvailable] says whether this build and map backend offer a route on
 * the launcher's own map (`routingAvailableFlow`); off, the panel shows
 * nothing about routes. [geocoderAvailable] says whether text can become a
 * position on this device at all; without a geocoder only a saved point can be
 * routed to. [route] is where a route the panel asked for stands. [conditions] are the roads the next route
 * avoids, as the driver last picked them.
 *
 * [pickedPoint] is a point picked with a long press on the map, or received
 * from another app, which the panel offers in place of the text entry until the
 * driver goes back to the search or the panel closes. It is not saved unless
 * the driver saves it. [pickedLabel] is the name a received point came with
 * ("" for a long press): the panel shows it above the coordinates, Save point
 * saves the point under it, and Open in maps app names the pin with it.
 *
 * [receivedUnreadable] says the last place another app sent held no position
 * and no name (a bare link): the panel says so under the search field until the
 * driver types, speaks, picks a point, receives another place, or closes the
 * panel.
 *
 * [renaming] is the name being typed for one saved place, or null. Renaming is typing, so it follows
 * [typingAllowed]: it never starts while moving, and a rename open when the vehicle starts to move closes without
 * saving, as the panel's own field would have stopped taking text.
 */
internal data class DestinationUiState(
    val query: String,
    val voice: VoiceState,
    val places: List<SavedPlace>,
    val motion: VehicleMotion,
    val handOffAvailable: Boolean = true,
    val routeAvailable: Boolean = false,
    val geocoderAvailable: Boolean = false,
    val route: RouteStep = RouteStep.Idle,
    val pickedPoint: PlaceTarget.Point? = null,
    val pickedLabel: String = "",
    val receivedUnreadable: Boolean = false,
    val conditions: RouteConditions = RouteConditions(),
    val renaming: RenameDraft? = null,
) {
    /**
     * Whether [target] can be routed to: a point always, text only through a
     * geocoder. Like a tap on a saved place, a route needs no typing, so it
     * works in every motion state.
     */
    fun canRoute(target: PlaceTarget): Boolean = routeAvailable && (target is PlaceTarget.Point || geocoderAvailable)

    /**
     * True unless the verdict is [VehicleMotion.MOVING]. The gate fails open:
     * [VehicleMotion.UNKNOWN] (no fix yet, a cached or network-only fix, no
     * location permission) allows typing. A phone without a fix or the
     * permission reads UNKNOWN for good, and voice plus saved places alone
     * would leave it no way to enter a new destination. MOVING still catches
     * the first live fix's own speed, which `TripState.stationary` alone
     * misses because that fix only anchors the trip math.
     */
    val typingAllowed: Boolean get() = motion != VehicleMotion.MOVING

    companion object {
        // UNKNOWN until the verdict arrives, so the gate fails open in the
        // same direction as typingAllowed describes.
        val Initial: DestinationUiState =
            DestinationUiState(
                query = "",
                voice = VoiceState.Idle,
                places = emptyList(),
                motion = VehicleMotion.UNKNOWN,
                handOffAvailable = true,
            )
    }
}

/** The name typed so far ([text]) for the saved place [id], while its row is a field. */
internal data class RenameDraft(
    val id: Long,
    val text: String,
)

/** The one line the search entry shows under its field; [statusMessageOrNull] picks it. */
internal sealed interface StatusMessage {
    /** Recognition is listening; [partial] is the transcript so far. */
    data class Voice(
        val partial: String,
    ) : StatusMessage

    /** Recognition failed for the reason [messageRes] names. */
    data class VoiceFailed(
        @StringRes val messageRes: Int,
    ) : StatusMessage

    data object ReceivedUnreadable : StatusMessage

    data object NoHandler : StatusMessage

    data object MovingHint : StatusMessage
}

// One line under the field: the voice step (live transcript or failure), else
// a received place that could not be read, else the missing hand-off app, else
// the motion gate's explanation while moving; nothing when idle. The unreadable
// place answers what the driver just did in another app, so it comes first. The
// missing app outranks the motion line, whose promise that saved places work now
// would not hold.
internal fun DestinationUiState.statusMessageOrNull(): StatusMessage? =
    when {
        voice is VoiceState.Listening -> StatusMessage.Voice(voice.partial)
        voice is VoiceState.Failed -> StatusMessage.VoiceFailed(voice.messageRes)
        receivedUnreadable -> StatusMessage.ReceivedUnreadable
        !handOffAvailable -> StatusMessage.NoHandler
        !typingAllowed -> StatusMessage.MovingHint
        else -> null
    }

/**
 * Where a route the panel asked for stands. Every step but [Idle] takes the
 * panel's body over, so the driver sees one thing at a time.
 */
internal sealed interface RouteStep {
    data object Idle : RouteStep

    /** The last fix is missing or old, and the device is asked where it is now. */
    data object FindingPosition : RouteStep

    /** Routing data on the device whose weekly check is due is being checked against the server. */
    data object CheckingData : RouteStep

    /** The geocoder is turning the destination's text into a position. */
    data object Locating : RouteStep

    /**
     * The route needs routing data the device lacks, or the server has rebuilt data the device holds: [bytes] to
     * download, on the driver's word. [kind] says which.
     */
    data class ConfirmDownload(
        val bytes: Long,
        val kind: RouteDownload = RouteDownload.MISSING,
    ) : RouteStep

    data class Downloading(
        val receivedBytes: Long,
        val totalBytes: Long,
    ) : RouteStep

    /** BRouter is searching; a long route can take up to its time limit. */
    data object Computing : RouteStep

    /** The route is the active route now; the panel closes. */
    data object Done : RouteStep

    data class Failed(
        val reason: RouteFailure,
    ) : RouteStep
}

/**
 * The last position fix the dashboard holds: where it was ([point]) and when, on
 * the elapsed-realtime clock ([elapsedRealtimeNanos], as the fix's
 * `Location.getElapsedRealtimeNanos`). The location flow keeps replaying its
 * last fix after the receiver goes quiet, so the fix may be old; a route judges
 * its age (`isFresh`) as it starts, and asks for the current position in place
 * of an old fix.
 */
internal data class LastFix(
    val point: PlaceTarget.Point,
    val elapsedRealtimeNanos: Long,
)

/** What a [RouteStep.ConfirmDownload] would fetch, which decides its sentence and its buttons. */
internal enum class RouteDownload {
    /** Data the route cannot do without: Download, or Cancel the route. */
    MISSING,

    /**
     * Only newer data for areas already on the device, so an update never blocks the route: Update, or route with
     * the stored data ([DestinationAction.UseStoredData]), which asks again a week later.
     */
    NEWER,

    /** Both: the missing data is required, so one confirmation covers both, with Download or Cancel. */
    MISSING_AND_NEWER,
}

/** Why a route did not come about; each has its own sentence in the panel. */
internal enum class RouteFailure {
    /** No current position: the last fix is missing or old, and asking for the current one brought none. */
    NO_FIX,

    /** No location permission, so no fix will come: a route starts from the current position. */
    NO_LOCATION_PERMISSION,

    /** The geocoder answered and knows no such place. */
    PLACE_NOT_FOUND,

    /** The geocoder could not answer, as without a network. */
    LOOKUP_FAILED,

    /** The start or the destination lies where the routing data has no roads, such as open sea. */
    NO_ROAD_DATA,

    /** The routing data would not leave the free space the system keeps. */
    NO_SPACE,

    /** The search ran out of time; a closer destination may work. */
    TIMED_OUT,

    /**
     * [TIMED_OUT] for a route with a condition on: a search that rules roads out can take far longer, as one that
     * finds no way round a toll road does, so turning the condition off may help.
     */
    TIMED_OUT_UNDER_CONDITIONS,

    /** The installed routing data was built for another version of the app's lookup table. */
    DATA_VERSION_MISMATCH,

    /** The server could not say what to download, or a download broke off. */
    DOWNLOAD_FAILED,

    /** Anything else the engine reports, such as no road connecting the two ends. */
    NO_ROUTE,

    /**
     * [NO_ROUTE] for a route with a condition on: avoiding tolls rules out every toll road, so a destination only a
     * toll road reaches gets no route, and turning the condition off may find one.
     */
    NO_ROUTE_UNDER_CONDITIONS,
}

/** Intents the destination panel reports up to its ViewModel. */
internal sealed interface DestinationAction {
    /** The text field changed; ignored while moving. */
    data class QueryChanged(
        val text: String,
    ) : DestinationAction

    data object StartListening : DestinationAction

    data object StopListening : DestinationAction

    /**
     * Cancel recognition and discard any pending result: a hand-off and a
     * closing panel use it, so a late transcript can neither refill the query
     * nor leave the microphone open behind another app.
     */
    data object CancelListening : DestinationAction

    /** Keep the current query as a saved place labelled with it; not while moving. */
    data object SaveQuery : DestinationAction

    /**
     * Keep [point] (the current fix) as a saved place; not while moving. The
     * label is [address] (the address the dashboard shows), else the
     * coordinates, never the typed query: a query left over from a search
     * would name the spot after somewhere else.
     */
    data class SaveCurrentLocation(
        val point: PlaceTarget.Point,
        val address: String,
    ) : DestinationAction

    /** Remove a saved place; not while moving. */
    data class DeletePlace(
        val id: Long,
    ) : DestinationAction

    /**
     * Turn the row of the saved place [id] into a name field; not while moving, and ignored for a place that is not
     * there. The field starts with the place's name, or empty for an unnamed place (the panel's placeholder shows
     * what it was saved as). Another row's open field closes without saving.
     */
    data class StartRename(
        val id: Long,
    ) : DestinationAction

    /** The name field changed; cut to the name cap, and ignored while moving or with no field open. */
    data class RenameChanged(
        val text: String,
    ) : DestinationAction

    /**
     * Store the typed name for the open field's place and close the field; not while moving. A blank name, or one
     * equal to the place's label, removes the name: an unnamed place stays as it was, a named one loses its name.
     */
    data object SaveRename : DestinationAction

    /** Close the name field without saving. Allowed in every motion state: it types nothing. */
    data object CancelRename : DestinationAction

    /**
     * Empty the query after a hand-off, so the next open starts fresh. Allowed
     * in every motion state: it types nothing.
     */
    data object ClearQuery : DestinationAction

    /**
     * Look again for an app that takes the hand-off. The panel's host sends it
     * on opening and on every return to the launcher, since a maps app may have
     * been installed or removed in between.
     */
    data object CheckHandOff : DestinationAction

    /**
     * Compute a route from [origin] (the last fix, null without one) to
     * [target] on the launcher's own map. A fix that is no longer fresh counts
     * as none, and the route then starts from the current position it asks
     * for. Ignored unless [DestinationUiState.canRoute] holds; allowed in every
     * motion state.
     */
    data class RouteTo(
        val target: PlaceTarget,
        val origin: LastFix?,
    ) : DestinationAction

    /**
     * Offer [point], picked with a long press on the map, as the destination, in place of the text entry. Nothing
     * is saved.
     */
    data class PickPoint(
        val point: PlaceTarget.Point,
    ) : DestinationAction

    /** Put the picked point away and give the panel its text entry back; the panel sends it as it closes too. */
    data object ClearPickedPoint : DestinationAction

    /**
     * Keep the picked point as a saved place labelled with the name it came with ([DestinationUiState.pickedLabel]),
     * else its coordinates; not while moving.
     */
    data object SavePickedPoint : DestinationAction

    /**
     * Show [place], which another app sent: a point as a picked point with its name, a search text in the search
     * field, or the line that nothing could be read from it. It replaces what an earlier place showed. Allowed in every
     * motion state: the driver chose it in the other app, and a filled field still takes no typing while moving.
     * A route under way stops as [DismissRoute] stops it, and recognition is cancelled, so neither a route's status
     * nor a late transcript can hide or overwrite the place. A name longer than the name cap is cut to it.
     */
    data class Receive(
        val place: ReceivedPlace,
    ) : DestinationAction

    /** Put away the line that nothing could be read from a received place; the panel sends it as it closes. */
    data object ClearReceivedUnreadable : DestinationAction

    /**
     * The driver declined newer data ([RouteDownload.NEWER]): the route is computed with the stored data at once, and
     * the declined areas count as checked, so the question comes back after a week rather than on the next route.
     */
    data object UseStoredData : DestinationAction

    /** The driver agreed to the download [RouteStep.ConfirmDownload] asked about. */
    data object ConfirmDownload : DestinationAction

    /** After [RouteFailure.DATA_VERSION_MISMATCH]: delete the route's routing data and fetch it again. */
    data object DownloadAgain : DestinationAction

    /**
     * Have the next route avoid motorways, or stop avoiding them; remembered for the routes after it. A tap, like a
     * saved place, so allowed in every motion state. A route under way keeps the conditions it started with.
     */
    data class SetAvoidMotorways(
        val on: Boolean,
    ) : DestinationAction

    /** As [SetAvoidMotorways], for toll roads. */
    data class SetAvoidTolls(
        val on: Boolean,
    ) : DestinationAction

    /**
     * Stop the route under way, or put its message away, and give the panel
     * its entry back: Cancel, OK, a closing panel, and the host once a route
     * is [RouteStep.Done].
     */
    data object DismissRoute : DestinationAction
}

/**
 * The point as the panel names it: five decimals (about 1 m) of latitude and longitude. Locale.ROOT keeps the
 * separator a dot in every locale, matching the hand-off URI.
 */
internal fun PlaceTarget.Point.coordinateLabel(): String = String.format(Locale.ROOT, "%.5f, %.5f", latitude, longitude)
