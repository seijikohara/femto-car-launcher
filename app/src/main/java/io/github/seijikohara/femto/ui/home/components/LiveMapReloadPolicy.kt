package io.github.seijikohara.femto.ui.home.components

import androidx.annotation.StringRes
import io.github.seijikohara.femto.R

// The tile hosts the OSM page may load from, in preference order: the user's
// override (Settings → Map → Tile host) when set, then the build-time default.
// Trailing slashes are dropped so the page's prefix rewrite lines up, and an
// override that merely repeats the default collapses to one entry — otherwise
// half the retry budget would reload the same dead host.
internal fun mapTileHosts(
    override: String,
    default: String,
): List<String> =
    listOf(override.trim().trimEnd('/'), default.trimEnd('/'))
        .filter { it.isNotBlank() }
        .distinct()

// The host the page loads with at a given point of WebMapView's host rotation:
// the list is walked round-robin, so an unreachable override gives way to the
// default on the next reload and a reconnect's reload starts over at the
// override. Empty (a build that blanked MAP_TILE_HOST with no override set)
// yields no host, and the page falls back to the upstream origin its styles are
// written against.
internal fun tileHostAt(
    hosts: List<String>,
    rotation: Int,
): String = if (hosts.isEmpty()) "" else hosts[rotation % hosts.size]

// Auto-retry backoff for failed live pages: 5 s, 10 s, 20 s, 40 s, then the
// cap for every later attempt. The cap bounds how long a driver waits for the
// map once data is back but no offline->online edge reloads it at once.
internal fun liveReloadRetryDelayMs(attempt: Int): Long =
    (LIVE_RELOAD_RETRY_BASE_MS shl attempt.coerceAtMost(LIVE_RELOAD_RETRY_MAX_SHIFT))
        .coerceAtMost(LIVE_RELOAD_RETRY_MAX_DELAY_MS)

// The delay before reloading a page that reported [failureDetail] after
// [attempt] earlier retries, or null to stop retrying. A network failure
// retries for as long as it lasts, online or not: data can die and return
// while the network stays VALIDATED (a hotspot that lost its upstream, a unit
// with validation disabled), so no offline->online edge ever reloads the page,
// and a reload costs nothing while no data flows. Every other failure keeps
// the bounded budget and waits for a validated network: a rejected BYO key
// must not hammer the provider (repeated reloads have tripped gm_authFailure
// before), a URL the server refused does not heal by itself, and on Google
// every reload after the map object exists is a billed map load.
internal fun liveReloadRetryDelayMsOrNull(
    failureDetail: String,
    attempt: Int,
    online: Boolean,
): Long? =
    liveReloadRetryDelayMs(attempt).takeIf {
        isNetworkFailure(failureDetail) || (online && attempt < MAX_LIVE_RELOAD_RETRIES)
    }

// What WebMapView's reload effect does next.
internal sealed interface LiveReloadStep {
    // Nothing is due.
    data object None : LiveReloadStep

    // A reload came due while the launcher is hidden; it waits for the return.
    data object Held : LiveReloadStep

    // Reload for an offline->online edge, at once, restarting the backoff.
    data object Reconnect : LiveReloadStep

    // An offline->online edge that reaches a page still loading: restart the
    // backoff, reload nothing.
    data object CoveredReconnect : LiveReloadStep

    // Retry the failed page after [delayMs]; [onReturn] for the reload that
    // runs at once when the launcher comes back on screen.
    data class Retry(
        val delayMs: Long,
        val onReturn: Boolean,
    ) : LiveReloadStep
}

// The next reload step, given what is due: a reconnect ([reconnectPending],
// an offline->online edge) or a retry of a failed page ([retryDelayMs], from
// [liveReloadRetryDelayMsOrNull]; null when none is due). Nothing reloads
// while the launcher is hidden ([started] false); what came due meanwhile is
// held, and the return reloads once, at once ([heldWhileHidden]), after which
// the backoff resumes from the next attempt. A reconnect wins over a retry:
// it reloads just the same and also restarts the backoff.
//
// An edge that reaches a page still loading ([pageLoading]: neither failed nor
// past onPageFinished) reloads nothing: that page's fetches already go out on
// the network as it is now. This covers a page built at the launcher's return
// (a return reload, a rebuild held while hidden) however late the reading
// that brings the edge arrives, and since it asks only about the page on
// screen now, no state can outlive the page it describes. The accepted cost:
// an edge inside the loading window of a page built while truly offline is
// skipped; that page recovers through its own fatal and the backoff's first
// step.
internal fun liveReloadStep(
    started: Boolean,
    reconnectPending: Boolean,
    retryDelayMs: Long?,
    heldWhileHidden: Boolean,
    pageLoading: Boolean,
): LiveReloadStep =
    when {
        reconnectPending && !started -> LiveReloadStep.Held
        reconnectPending && pageLoading -> LiveReloadStep.CoveredReconnect
        reconnectPending -> LiveReloadStep.Reconnect
        retryDelayMs == null -> LiveReloadStep.None
        !started -> LiveReloadStep.Held
        heldWhileHidden -> LiveReloadStep.Retry(delayMs = 0L, onReturn = true)
        else -> LiveReloadStep.Retry(delayMs = retryDelayMs, onReturn = false)
    }

// Whether a page `fatal` says the page's map data could not be reached — its
// style, its tile host, or its backend's script got no response, a server
// error or a throttle — rather than a failure a reload cannot fix: a request
// the server refused (style-load-rejected, tile-host-rejected) or an
// exception thrown once the map library loaded (map-init-exception). Read
// from the detail's leading kind, which webmap/src/load-outcome.ts assigns;
// the kinds are a compatibility contract with the page, which
// FailureKindContractTest guards.
internal fun isNetworkFailure(failureDetail: String): Boolean = failureKind(failureDetail) in NetworkFailureKinds

// Whether a page `fatal` says the map server answered the OSM page and
// refused its requests (a 4xx): a tile host or a hosted style that only a
// setting or the provider can change.
internal fun isRefusedFailure(failureDetail: String): Boolean = failureKind(failureDetail) in RefusedFailureKinds

private fun failureKind(failureDetail: String): String = failureDetail.substringBefore(':').trim()

// The host's mirror of the kinds webmap/src/load-outcome.ts reports: the
// network kinds (the true side of each of its classifying ternaries) and the
// refused-request kinds (the false side of its two outcome gates).
internal val NetworkFailureKinds = setOf("tile-host-unreachable", "style-load-failed", "backend-load-failed")
internal val RefusedFailureKinds = setOf("tile-host-rejected", "style-load-rejected")

// The failure notice's title and hint. [reloadsPage] when the notice offers a
// Reload that loads the failed page again with a fresh retry budget.
internal data class LiveMapNoticeText(
    @StringRes val title: Int,
    @StringRes val hint: Int,
    val reloadsPage: Boolean = false,
)

// Which notice replaces a failed live page. [fatalDetail] is the page's
// `fatal`, or null when the page reported none (a renderer give-up, a
// missing key).
internal fun liveMapNoticeText(
    rendererGaveUp: Boolean,
    googleMapsKeyMissing: Boolean,
    googleMapsBackend: Boolean,
    customStyleActive: Boolean,
    fatalDetail: String?,
): LiveMapNoticeText =
    when {
        // Only the Google page gets the advice to switch to OpenStreetMap: on
        // OpenStreetMap that advice names the provider already in use.
        rendererGaveUp && googleMapsBackend -> {
            LiveMapNoticeText(R.string.map_live_renderer_gone, R.string.map_live_renderer_gone_hint)
        }

        rendererGaveUp -> {
            LiveMapNoticeText(R.string.map_live_renderer_gone, R.string.map_live_renderer_gone_hint_osm)
        }

        // Before the fatal: a blank key also makes the page report one, so both
        // hold at once.
        googleMapsKeyMissing -> {
            LiveMapNoticeText(R.string.map_googlemaps_no_key, R.string.map_googlemaps_no_key_hint)
        }

        googleMapsBackend -> {
            LiveMapNoticeText(R.string.map_googlemaps_failed, R.string.map_googlemaps_failed_hint)
        }

        // A custom style that never loaded is a Settings problem under
        // Appearance, not a provider problem.
        customStyleActive -> {
            LiveMapNoticeText(R.string.map_custom_style_failed, R.string.map_custom_style_failed_hint)
        }

        // The retry recovers unreachable data by itself, so the notice says so
        // instead of sending the driver to Settings.
        fatalDetail?.let(::isNetworkFailure) == true -> {
            LiveMapNoticeText(R.string.map_live_data_unavailable, R.string.map_live_data_unavailable_hint)
        }

        fatalDetail?.let(::isRefusedFailure) == true -> {
            LiveMapNoticeText(R.string.map_live_data_refused, R.string.map_live_data_refused_hint)
        }

        // Its retries are bounded and may be spent while it shows, so the
        // person gets a Reload in every state of it. OpenStreetMap only: the
        // Google page took its own notice above, and each of its page loads is
        // billed.
        else -> {
            LiveMapNoticeText(R.string.map_live_init_failed, R.string.map_live_init_failed_hint, reloadsPage = true)
        }
    }

private const val LIVE_RELOAD_RETRY_BASE_MS = 5_000L
private const val LIVE_RELOAD_RETRY_MAX_DELAY_MS = 60_000L

// coerceAtMost on the shift keeps the Long shift well-defined for any attempt.
private const val LIVE_RELOAD_RETRY_MAX_SHIFT = 5
internal const val MAX_LIVE_RELOAD_RETRIES = 6

// One renderer death rebuilds the WebView silently (a lone death is usually the
// system reclaiming memory, not a fault in the map); a second death on screen
// inside this window means a crash loop, so the rebuild stops and the notice
// shows instead. A death while the launcher is hidden is never counted.
internal const val RENDERER_DEATH_WINDOW_MS = 5 * 60_000L
private const val MAX_RENDERER_DEATHS = 2

// How long the renderer give-up holds before a return to the launcher may lift
// it: the crash-loop window itself, so the deaths that tripped it have aged out
// of the window and the crash-loop rule judges afresh. A map that still crashes
// then needs two new deaths inside the window to give up again, so a genuine
// crash loop costs at most two rebuilds per return, while a give-up tripped by
// an unlucky pair of kills on screen does not outlast the next return after the
// window.
internal const val RENDERER_GIVE_UP_SETTLE_MS = RENDERER_DEATH_WINDOW_MS

// The renderer deaths WebMapView's crash-loop rule counts, at the times the
// caller passes in (SystemClock.elapsedRealtime()). Plain state, not Compose
// state: only the death callback and the renderer effect read it, and the
// give-up they derive from it is the composable's.
internal class RendererDeathLog {
    private val deathsMs = mutableListOf<Long>()

    // Records a death at [nowMs] and returns whether the rebuilds must stop.
    // Only a death [onScreen] counts: it first drops the deaths older than
    // the window, then joins the log. A death behind another app is neither
    // recorded nor a reason to stop.
    fun record(
        nowMs: Long,
        onScreen: Boolean,
    ): Boolean {
        if (onScreen) {
            deathsMs.removeAll { nowMs - it > RENDERER_DEATH_WINDOW_MS }
            deathsMs += nowMs
        }
        return onScreen && deathsMs.size >= MAX_RENDERER_DEATHS
    }

    // Whether a give-up may lift at [nowMs]: its settle period has passed
    // since the last recorded death, the one that tripped it. Asked only
    // while a give-up holds, so the log is never empty here.
    fun canLift(nowMs: Long): Boolean = nowMs - deathsMs.last() >= RENDERER_GIVE_UP_SETTLE_MS

    // Forgets every death, when a give-up lifts.
    fun clear() {
        deathsMs.clear()
    }
}
