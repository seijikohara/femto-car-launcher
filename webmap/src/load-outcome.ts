// How a map page's load failures are reported, so the host can tell the
// failures a reload cures from the ones it cannot, and how the OSM page
// reports that its data arrived. Pure (timers are injected, as in
// createBearingReporter), so every decision is unit-tested; osm.ts,
// googlemaps.ts and main.ts only wire events into it.
//
// The host (LiveMapReloadPolicy.kt, liveReloadRetryDelayMsOrNull) keeps reloading the
// NETWORK kinds — tile-host-unreachable, style-load-failed and
// backend-load-failed — for as long as the outage lasts, and every other kind
// only within a small budget. A page therefore reports a network kind only
// when the data could not be reached: no response at all, a server error, or
// a throttle. A server that answered and refused the request (a mistyped
// style URL's 404, a rejected key's 401/403) is a configuration failure that
// no reload fixes, and so is an exception thrown once the map library has
// loaded — on Google, every reload after the map object exists is a billed
// map load on the user's key.
import type { PageReporter, Schedule } from "./bridge";
import { defaultSchedule, errorMessage, MAX_DETAIL_CHARS } from "./bridge";

// Whether a failed request's HTTP status (MapLibre's AJAXError `status`) says
// the data could not be reached: 0 is fetch failing without any response
// (offline, DNS, a refused connection, a timeout), 5xx a server error, 408 and
// 429 a server-side timeout and throttle. Every other status is a refusal,
// and null (an error without a status, such as a response that does not
// parse) means the server answered: configuration failures, both.
export function isNetworkStatus(status: number | null): boolean {
    return status === 0 || status === 408 || status === 429 || (status !== null && status >= 500);
}

// One outcome gate's evidence: the error that armed it (the fatal's detail)
// and whether any error it counted was a network failure. Mixed signals count
// as network, so the page keeps retrying: stopping during an outage is the
// costly mistake, and a refused request retried once a minute costs nothing.
interface GateEvidence {
    detail: string;
    network: boolean;
}

interface OutcomeGate {
    // Count an error the watchdog judges: the first arms the grace timer, a
    // later one can only turn the evidence into a network failure.
    onError(detail: string, status: number | null): void;
    // Judge afresh: retire the armed timer and forget the evidence.
    reset(): void;
}

// The outcome gate both watchdogs share: one grace timer per judgment, armed
// by the first error, which hands the evidence to [onFatal] only if the
// failure still stands when it fires and no reset came in between. Each
// watchdog keeps its own fatal (its kinds and its log line), where
// FailureKindContractTest reads the kinds.
function createOutcomeGate(deps: {
    graceMs: number;
    schedule: Schedule;
    stillFailing: () => boolean;
    onFatal: (evidence: GateEvidence) => void;
}): OutcomeGate {
    // Mutable state in a const holder (let/var are banned — see the lint block
    // in vite.config.ts and no-let.js).
    const state = {
        // Bumped by every reset, retiring the timers armed before it.
        generation: 0,
        evidence: null as GateEvidence | null,
    };
    return {
        onError(detail: string, status: number | null): void {
            if (state.evidence) {
                state.evidence.network ||= isNetworkStatus(status);
                return;
            }
            const evidence: GateEvidence = { detail, network: isNetworkStatus(status) };
            state.evidence = evidence;
            const generation = state.generation;
            deps.schedule(() => {
                if (generation !== state.generation || !deps.stillFailing()) return;
                deps.onFatal(evidence);
            }, deps.graceMs);
        },
        reset(): void {
            state.generation += 1;
            state.evidence = null;
        },
    };
}

export interface NoTileWatchdog {
    // Feed every map error with its HTTP status; the first one naming the
    // tile host arms the timer.
    onError(detail: string, status: number | null): void;
    // A tile of [sourceId] arrived: unless that source is served from
    // elsewhere, the tile host answers, until the next style swap. The first
    // such tile of a style is reported to the host as `tile`.
    onTile(sourceId: string): void;
    // setStyleUrl switched to another style: judge it like a fresh page. A
    // swap can re-create the vector source (a hosted and a bundled style
    // declare it differently), which fetches its TileJSON again, so tiles of
    // the replaced style prove nothing, and a timer armed for that style has
    // nothing left to judge.
    onStyleSwap(): void;
    // The swapped-in style is now set on the map. setStyleUrl defers the
    // actual setStyle past a render, so tiles between onStyleSwap and this
    // call still belong to the outgoing style: they neither stand the
    // watchdog down nor report the new style's data.
    onStyleApplied(): void;
}

// An unreachable tile host does NOT fail the style load: the bundled styles
// come from appassets and only their sources fail, so the style loads and the
// style-load watchdog never arms. MapLibre fetches a source's TileJSON once
// and, after a failure, marks the source loaded and ignores it for the page's
// life, so a page opened without data sits blank for good. This watchdog arms
// one grace timer on the first error naming the tile host and reports a
// `fatal` only if NO tile has arrived when it fires: tile-host-unreachable,
// or tile-host-rejected when the host refused every request. The fatal is
// what makes the host reload the page (on the next tile host, when there is
// one), with one host as with several. A tile arriving at any point from a
// source the tile host serves stands the watchdog down until the next style
// swap, so a flaky tile on a map that has drawn never reaches the UI.
//
// That first tile of each style is also the page's success signal: it goes to
// the host as `tile`, and the host restarts its retry backoff on it, so the
// next failure after an outage starts at the short first step. Only the OSM
// page reports it. A Google page's tile events can fire on a page that then
// reports a credential failure, and a reset there would turn the host's
// bounded retries — each one a billed map load — into an endless billed loop.
export function createNoTileWatchdog(deps: {
    // The origin serving the page's tiles. An error naming another origin (a
    // terrain DEM, a hosted style) never arms: it must not rotate the tile host.
    tileHost: string;
    // Sources served from another origin (the terrain DEM): their tiles say
    // nothing about the tile host, so they never stand the watchdog down.
    ignoredSourceIds: readonly string[];
    graceMs: number;
    // A style that never loaded is the style-load watchdog's to report.
    styleLoaded: () => boolean;
    reporter: Pick<PageReporter, "log" | "report">;
    schedule?: Schedule;
}): NoTileWatchdog {
    // Mutable state in a const holder (let/var are banned — see the lint block
    // in vite.config.ts and no-let.js).
    const state = {
        tileArrived: false,
        // Set by a style swap until the new style is set on the map: tiles
        // meanwhile are the outgoing style's.
        swapPending: false,
    };
    const gate = createOutcomeGate({
        graceMs: deps.graceMs,
        schedule: deps.schedule ?? defaultSchedule,
        stillFailing: () => !state.tileArrived && deps.styleLoaded(),
        onFatal: (evidence) => {
            const kind = evidence.network ? "tile-host-unreachable" : "tile-host-rejected";
            deps.reporter.log(`no tile arrived (${kind}): ${evidence.detail}`);
            deps.reporter.report("fatal", `${kind}: ${evidence.detail}`.slice(0, MAX_DETAIL_CHARS));
        },
    });
    return {
        onError(detail: string, status: number | null): void {
            if (state.tileArrived || !detail.includes(deps.tileHost)) return;
            gate.onError(detail, status);
        },
        onTile(sourceId: string): void {
            if (
                state.swapPending ||
                state.tileArrived ||
                deps.ignoredSourceIds.includes(sourceId)
            ) {
                return;
            }
            state.tileArrived = true;
            deps.reporter.log(`first tile of the style (${sourceId})`);
            deps.reporter.report("tile", sourceId);
        },
        onStyleSwap(): void {
            state.tileArrived = false;
            state.swapPending = true;
            gate.reset();
        },
        onStyleApplied(): void {
            state.swapPending = false;
        },
    };
}

export interface StyleLoadWatchdog {
    // Feed every map error with its HTTP status; one before the style has
    // loaded arms the timer.
    onError(detail: string, status: number | null): void;
    // The style is in: the map's `load`, any `style.load`, or a painted frame.
    onStyleLoaded(): void;
    // setStyleUrl switched to another style: a fresh load, judged like a cold
    // start. A timer armed for the replaced style has nothing left to judge.
    onStyleSwap(): void;
    // A function-typed property, not a method: the OSM backend hands it to
    // the no-tile watchdog unbound, which is safe because it reads no `this`.
    styleLoaded: () => boolean;
}

// An error before the style has loaded CAN mean the style fetch itself failed,
// and MapLibre never re-fetches a failed style, so the map would stay blank
// for good. But a pre-load error can also be a single flaky request on an
// otherwise healthy load, so the fatal is outcome-gated, not message-gated:
// one grace timer, and a fatal only if the style has STILL not loaded when it
// fires — style-load-failed, or style-load-rejected when the server refused
// the style (a mistyped custom URL's 404).
export function createStyleLoadWatchdog(deps: {
    graceMs: number;
    reporter: Pick<PageReporter, "log" | "report">;
    schedule?: Schedule;
}): StyleLoadWatchdog {
    const state = {
        styleLoaded: false,
    };
    const gate = createOutcomeGate({
        graceMs: deps.graceMs,
        schedule: deps.schedule ?? defaultSchedule,
        stillFailing: () => !state.styleLoaded,
        onFatal: (evidence) => {
            const kind = evidence.network ? "style-load-failed" : "style-load-rejected";
            deps.reporter.log(`style never loaded (${kind}): ${evidence.detail}`);
            deps.reporter.report("fatal", `${kind}: ${evidence.detail}`.slice(0, MAX_DETAIL_CHARS));
        },
    });
    return {
        onError(detail: string, status: number | null): void {
            if (state.styleLoaded) return;
            gate.onError(detail, status);
        },
        onStyleLoaded(): void {
            state.styleLoaded = true;
        },
        onStyleSwap(): void {
            state.styleLoaded = false;
            gate.reset();
        },
        styleLoaded: () => state.styleLoaded,
    };
}

// Thrown by a backend whose map library's script could not be fetched: the
// one init failure that a reload cures once data is back.
export class ScriptLoadError extends Error {}

// The fatal detail for a failure that escaped a backend's init. Only a script
// that could not be fetched is backend-load-failed, a network kind. Anything
// else — an exception thrown once the library has loaded, or a failed import
// of the page's own chunk, which is a local asset — is map-init-exception,
// which the host retries only within its budget.
export function initFailureDetail(error: unknown): string {
    const message = errorMessage(error);
    const kind = error instanceof ScriptLoadError ? "backend-load-failed" : "map-init-exception";
    return `${kind}: ${message}`.slice(0, MAX_DETAIL_CHARS);
}
