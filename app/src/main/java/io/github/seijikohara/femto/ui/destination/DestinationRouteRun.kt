package io.github.seijikohara.femto.ui.destination

import io.github.seijikohara.femto.data.geocoding.PlaceLocator
import io.github.seijikohara.femto.data.geocoding.PlaceLookup
import io.github.seijikohara.femto.data.location.CurrentFixSource
import io.github.seijikohara.femto.data.location.isFresh
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.routing.ActiveRouteStore
import io.github.seijikohara.femto.data.routing.RouteConditions
import io.github.seijikohara.femto.data.routing.RouteConditionsStore
import io.github.seijikohara.femto.data.routing.RoutePlanner
import io.github.seijikohara.femto.data.routing.RoutePoint
import io.github.seijikohara.femto.data.routing.RouteResult
import io.github.seijikohara.femto.data.routing.RoutingTileStore
import io.github.seijikohara.femto.data.routing.TileCheckResult
import io.github.seijikohara.femto.data.routing.TileFetchResult
import io.github.seijikohara.femto.data.routing.TileRefreshResult
import io.github.seijikohara.femto.data.routing.routingTilesAround
import io.github.seijikohara.femto.data.routing.tilesDueForCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs a route on the launcher's own map (issue #389 phase 3) in [scope], and
 * holds where it stands in [step]: text becomes a position through
 * [placeLocator], missing routing data is sized and, on the driver's word,
 * fetched through [tiles], [planner] computes the route, and a found route
 * starts a new session in [activeRoute], with its destination and the
 * engine's reference, which the dashboard draws and the rerouter routes again
 * from. One route runs at a time; a new one or [stop] cancels the one under
 * way, and every route run stops a running reroute ([cancelReroute]) when it
 * starts and again right before each search, so it never waits for the
 * planner behind one. A route avoids the roads [conditionsStore] holds as the
 * run starts; a chip changed while it runs applies to the next route, and the
 * session keeps the run's conditions for its reroutes. A route starts
 * from a fix still fresh at [nowElapsedRealtimeNanos], else from the position
 * [currentFix] finds on request; with neither it says whether the position or
 * [hasLocationPermission] is missing.
 *
 * Before a route is computed, the installed tiles it may read whose weekly
 * check is due at [nowEpochMs] are asked about with a conditional request
 * ([tilesDueForCheck]); a tile the server has rebuilt joins the download the
 * driver confirms, as a missing tile does. An update never blocks a route:
 * with only newer data on offer, the driver may route with the stored data
 * ([useStoredData]). Nothing is checked in the background.
 *
 * A place another app hands over while a run is under way drops that run's
 * route ([ActiveRouteStore.supersedeSearches]): the run takes its mark as it
 * starts, and the mark travels with its two ends to the route's start.
 */
internal class DestinationRouteRun(
    private val scope: CoroutineScope,
    private val placeLocator: PlaceLocator,
    private val planner: RoutePlanner,
    private val tiles: RoutingTileStore,
    private val activeRoute: ActiveRouteStore,
    private val conditionsStore: RouteConditionsStore,
    private val nowElapsedRealtimeNanos: () -> Long,
    private val hasLocationPermission: () -> Boolean,
    private val currentFix: CurrentFixSource,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
    private val cancelReroute: () -> Unit = {},
    // Where the panel's own file work runs, off the main thread; tests pin it to their scheduler.
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    // The search for more routes once one is found (the CandidateFinder): started from the route's origin, and stopped
    // like a reroute before each search of the panel's own.
    private val startCandidates: (session: Long, origin: RoutePoint) -> Unit = { _, _ -> },
    private val cancelCandidates: () -> Unit = {},
    // The "Suggest other routes" setting, read as each route is found: off, the route starts with no choice and no
    // search for more.
    private val suggestOtherRoutes: suspend () -> Boolean = { true },
) {
    private val routeStep = MutableStateFlow<RouteStep>(RouteStep.Idle)
    val step: StateFlow<RouteStep> = routeStep.asStateFlow()

    private var routeJob: Job? = null

    // The two ends of the route under way and the tiles its download fetches,
    // kept for the steps that wait on the driver (a download to confirm, or to
    // redo after a version mismatch).
    private var routeEnds: RouteEnds? = null
    private var pendingDownload = TileDownload()

    fun useStoredData() {
        val confirm = routeStep.value as? RouteStep.ConfirmDownload
        val ends = routeEnds
        val declined = pendingDownload.refresh
        if (confirm?.kind == RouteDownload.NEWER && ends != null) {
            runRoute {
                declined.forEach { tiles.markChecked(it) }
                route(ends)
            }
        }
    }

    fun confirmDownload() {
        val confirm = routeStep.value as? RouteStep.ConfirmDownload
        val ends = routeEnds
        if (confirm != null && ends != null) runRoute { fetchThenRoute(ends, pendingDownload, confirm.bytes) }
    }

    fun downloadAgain() {
        val ends = routeEnds
        if (routeStep.value == RouteStep.Failed(RouteFailure.DATA_VERSION_MISMATCH) && ends != null) {
            runRoute {
                routingTilesAround(ends.origin, ends.destination).forEach { tiles.delete(it) }
                route(ends)
            }
        }
    }

    // Stop the route under way, or put its message away, and give the panel its entry back.
    fun stop() {
        routeJob?.cancel()
        routeJob = null
        routeEnds = null
        pendingDownload = TileDownload()
        routeStep.value = RouteStep.Idle
    }

    // The conditions are read once, as the run starts, and travel with its two
    // ends through a download and a retry: a chip changed meanwhile is for the
    // next route. So does the search mark, taken at the driver's tap before
    // anything suspends, so a place handed over at any point after it drops
    // the route.
    fun start(
        target: PlaceTarget,
        origin: LastFix?,
    ) = activeRoute.searchMark().let { searchMark ->
        runRoute {
            val conditions = conditionsStore.conditions.first()
            startOrNull(origin)?.let { start ->
                destinationOrNull(target)?.let { destination ->
                    RouteEnds(
                        origin = start,
                        destination = destination,
                        conditions = conditions,
                        searchMark = searchMark,
                    ).also { routeEnds = it }
                        .let { route(it) }
                }
            }
        }
    }

    // The location flow replays its last fix after the receiver goes quiet (a
    // head unit started in an underground car park holds yesterday's), so only
    // a fresh fix is a start: an old one would route from elsewhere and offer
    // routing data for the wrong area. An old fix is no sign of a lost position,
    // though. The flow forwards nothing until the vehicle has moved the minimum
    // distance the driver set, so a parked vehicle, which is where a route gets
    // planned, holds an old fix for good, and a coarse-only grant, whose fixes
    // the platform slows down, holds one most of the time. So the route asks
    // for the current position in place of an old fix. Null when there is no
    // start, whose reason is already on screen; without the grant nothing is
    // asked, since no position can come.
    private suspend fun startOrNull(origin: LastFix?): RoutePoint? {
        val fresh = origin?.takeIf { isFresh(it.elapsedRealtimeNanos, nowElapsedRealtimeNanos()) }
        return when {
            fresh != null -> {
                fresh.point.toRoutePoint()
            }

            !hasLocationPermission() -> {
                null.also { fail(RouteFailure.NO_LOCATION_PERMISSION) }
            }

            else -> {
                routeStep.value = RouteStep.FindingPosition
                currentFix.currentFixOrNull()?.let { RoutePoint(latitude = it.latitude, longitude = it.longitude) }
                    ?: null.also { fail(RouteFailure.NO_FIX) }
            }
        }
    }

    // A reroute and a search for more candidates both hold the planner, and both belong to the route this run replaces.
    private fun stopBackgroundSearches() {
        cancelReroute()
        cancelCandidates()
    }

    private fun runRoute(block: suspend () -> Unit) {
        routeJob?.cancel()
        stopBackgroundSearches()
        routeJob = scope.launch { block() }
    }

    // A point routes as it is; text goes through the geocoder first. Null after
    // a failed look-up, whose reason is already on screen.
    private suspend fun destinationOrNull(target: PlaceTarget): RoutePoint? =
        when (target) {
            is PlaceTarget.Point -> {
                target.toRoutePoint()
            }

            is PlaceTarget.Query -> {
                routeStep.value = RouteStep.Locating
                when (val lookup = placeLocator.locate(target.text)) {
                    is PlaceLookup.Found -> RoutePoint(lookup.latitude, lookup.longitude)
                    PlaceLookup.NotFound -> null.also { fail(RouteFailure.PLACE_NOT_FOUND) }
                    PlaceLookup.Failed -> null.also { fail(RouteFailure.LOOKUP_FAILED) }
                }
            }
        }

    // Computing from the start: the look at the tiles on the device is part of
    // it, and only a check that asks the server says so on its own.
    private suspend fun route(ends: RouteEnds) {
        routeStep.value = RouteStep.Computing
        val needed = routingTilesAround(ends.origin, ends.destination)
        val newer = newerTileSizes(needed)
        if (newer.isNotEmpty()) return offerDownload(ends, missing = tiles.missingTiles(needed), newer = newer)
        routeStep.value = RouteStep.Computing
        // Checking or downloading data takes time, during which a reroute of the old route may have started.
        stopBackgroundSearches()
        when (val result = planner.route(ends.origin, ends.destination, conditions = ends.conditions)) {
            is RouteResult.Found -> {
                val computingMs = planner.lastRunOrNull()?.computingMs ?: 0L
                val choosing = suggestOtherRoutesOrDelete(result)
                val session =
                    activeRoute.startUnlessSuperseded(
                        searchMark = ends.searchMark,
                        route = result.route,
                        destination = ends.destination,
                        conditions = ends.conditions,
                        reference = result.reference,
                        computingMs = computingMs,
                        choosing = choosing,
                    ) ?: return superseded(result)
                routeStep.value = RouteStep.Done
                if (choosing) startCandidates(session, ends.origin)
                // The new session replaced every earlier route, whose references no reroute reads again. The new
                // candidates' files are younger than the prune's grace.
                withContext(ioDispatcher) { planner.pruneReferences(setOfNotNull(result.reference)) }
            }

            is RouteResult.MissingTiles -> {
                offerDownload(ends, missing = result.names, newer = emptyMap())
            }

            RouteResult.NoRoadData -> {
                fail(RouteFailure.NO_ROAD_DATA)
            }

            RouteResult.DataVersionMismatch -> {
                fail(RouteFailure.DATA_VERSION_MISMATCH)
            }

            RouteResult.TimedOut -> {
                fail(if (ends.conditions.isDefault) RouteFailure.TIMED_OUT else RouteFailure.TIMED_OUT_UNDER_CONDITIONS)
            }

            // With a condition on, the condition may be what stands between the two ends.
            is RouteResult.Failed -> {
                fail(if (ends.conditions.isDefault) RouteFailure.NO_ROUTE else RouteFailure.NO_ROUTE_UNDER_CONDITIONS)
            }
        }
    }

    // Read as the route is found rather than as the run starts, so a switch changed during the search counts. A run
    // cancelled during the read loses the route, and with it the reference the engine wrote for it, which no session
    // holds and so nothing else would delete.
    private suspend fun suggestOtherRoutesOrDelete(found: RouteResult.Found): Boolean =
        try {
            suggestOtherRoutes()
        } catch (e: CancellationException) {
            found.reference?.delete()
            throw e
        }

    // A place another app handed over while this route was being searched: the
    // route never becomes the active one, and the reference the engine wrote for
    // it goes with it, since no session holds it. The active route and its
    // references stay. The entry comes back; the place reaches it once the
    // dashboard is on screen.
    private fun superseded(found: RouteResult.Found) {
        found.reference?.delete()
        routeStep.value = RouteStep.Idle
    }

    // The weekly check: the installed tiles among [needed] whose check is due,
    // asked about one at a time with a conditional request, which costs the
    // server nothing for a tile it has not rebuilt. A check without an answer
    // leaves the installed tile to route with. Returns the rebuilt tiles with
    // the sizes of their newer files, by name.
    private suspend fun newerTileSizes(needed: List<String>): Map<String, Long> {
        val due = tilesDueForCheck(needed, tiles.installedTiles(), nowEpochMs())
        if (due.isNotEmpty()) routeStep.value = RouteStep.CheckingData
        return due
            .mapNotNull { name -> (tiles.check(name) as? TileCheckResult.Changed)?.let { name to it.sizeBytes } }
            .toMap()
    }

    // The driver sees the size before anything is fetched: the missing tiles
    // as the server announces them, and the newer files of rebuilt ones. Tiles
    // the server has no data for weigh nothing, and fetching them only records
    // that, so a download of nothing goes ahead without asking.
    private suspend fun offerDownload(
        ends: RouteEnds,
        missing: List<String>,
        newer: Map<String, Long>,
    ) {
        val download = TileDownload(fetch = missing, refresh = newer.keys.toList())
        pendingDownload = download
        val missingBytes = tiles.downloadSizeBytes(missing) ?: return fail(RouteFailure.DOWNLOAD_FAILED)
        val bytes = missingBytes + newer.values.sum()
        if (bytes == 0L) {
            fetchThenRoute(ends, download, totalBytes = 0L)
        } else {
            routeStep.value = RouteStep.ConfirmDownload(bytes, downloadKind(missingBytes, newer.isNotEmpty()))
        }
    }

    // One tile at a time, as the plan promises brouter.de; the progress adds
    // each finished tile's bytes to the one under way.
    //
    // The transport reports from its own thread, and a blocking read can still
    // report after a cancel has put the entry back or started another route. A
    // report counts only while this route's job is active, and the job is read
    // inside the state's atomic update: a cancel always lands before the state
    // it writes, so one that slips between the read and the write fails the
    // update, whose retry then sees the job cancelled and drops the report.
    //
    // A rebuilt tile is replaced through the store's refresh, which asks once
    // more and keeps the installed file until the new one is whole. Newer data
    // never blocks a route: a replacement that fails leaves the installed tile
    // to route with, counted as checked so the next route does not ask at
    // once. Only a missing tile whose fetch fails stops the route.
    private suspend fun fetchThenRoute(
        ends: RouteEnds,
        download: TileDownload,
        totalBytes: Long,
    ) {
        val job = currentCoroutineContext().job
        var finishedBytes = 0L
        routeStep.value = RouteStep.Downloading(receivedBytes = 0L, totalBytes = totalBytes)
        for (name in download.fetch + download.refresh) {
            var tileBytes = 0L
            val onProgress = { received: Long, _: Long ->
                tileBytes = received
                routeStep.update { step ->
                    if (job.isActive) RouteStep.Downloading(finishedBytes + received, totalBytes) else step
                }
            }
            if (name in download.fetch) {
                tiles.fetch(name, onProgress).failureOrNull()?.let { return fail(it) }
            } else if (tiles.refresh(name, onProgress).failed()) {
                tiles.markChecked(name)
            }
            finishedBytes += tileBytes
        }
        route(ends)
    }

    private fun fail(reason: RouteFailure) {
        routeStep.value = RouteStep.Failed(reason)
    }
}

private data class RouteEnds(
    val origin: RoutePoint,
    val destination: RoutePoint,
    val conditions: RouteConditions,
    // The run's ActiveRouteStore.searchMark, taken as it started.
    val searchMark: Long,
)

// What a confirmed download fetches: missing tiles, and installed tiles the
// server has rebuilt.
private data class TileDownload(
    val fetch: List<String> = emptyList(),
    val refresh: List<String> = emptyList(),
)

// Why a tile's fetch stops the route, or null when the route goes on: the tile
// is installed, or the server has none for it and the route does without.
private fun TileFetchResult.failureOrNull(): RouteFailure? =
    when (this) {
        TileFetchResult.INSTALLED, TileFetchResult.NO_DATA -> null
        TileFetchResult.NO_SPACE -> RouteFailure.NO_SPACE
        TileFetchResult.NETWORK_FAILED, TileFetchResult.STORAGE_FAILED -> RouteFailure.DOWNLOAD_FAILED
    }

// Missing data the server sizes at nothing (tiles without data) needs no word,
// so only newer data left means an update the driver may decline.
private fun downloadKind(
    missingBytes: Long,
    hasNewer: Boolean,
): RouteDownload =
    when {
        !hasNewer -> RouteDownload.MISSING
        missingBytes == 0L -> RouteDownload.NEWER
        else -> RouteDownload.MISSING_AND_NEWER
    }

// Whether a rebuilt tile's replacement failed, leaving the installed tile in
// place: replaced, unchanged, or no longer due or installed is no failure.
private fun TileRefreshResult.failed(): Boolean =
    when (this) {
        TileRefreshResult.UPDATED,
        TileRefreshResult.UNCHANGED,
        TileRefreshResult.NOT_DUE,
        TileRefreshResult.NOT_INSTALLED,
        -> false

        TileRefreshResult.NETWORK_FAILED, TileRefreshResult.NO_SPACE, TileRefreshResult.STORAGE_FAILED -> true
    }

private fun PlaceTarget.Point.toRoutePoint(): RoutePoint = RoutePoint(latitude = latitude, longitude = longitude)
