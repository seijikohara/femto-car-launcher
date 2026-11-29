// Drives the OSM backend's follow engine against a fake MapLibre map that
// records each camera call, pinning the reflow choreography it shares with
// the Google Maps page (camera.ts and marker-motion.ts) and its detached zoom
// step. The test environment has no DOM, so the chevron element is a stub.
import { afterEach, beforeEach, describe, expect, it, vi } from "vite-plus/test";
import {
    AUTO_REFOLLOW_MS,
    DETACHED_ZOOM_STEP_MOTION,
    LAYOUT_REFLOW_MS,
    OVERVIEW_MARGIN_PX,
    OVERVIEW_MAX_ZOOM,
    OVERVIEW_MIN_ZOOM,
    overviewFit,
    REFOLLOW_MOTION,
    ROUTE_OVERVIEW_MOTION,
} from "./camera";
import { createFollowEngine, type FollowCameraOpts } from "./follow-camera";

const FIX = { lat: 35.681, lon: 139.767 };

// The test environment has no DOM, so this class stands in for the
// HTMLElement global (stubbed in beforeEach): the detached-mode clone is an
// instance of it, which passes geoMarkerElement's `instanceof HTMLElement`
// check, and carries the members geoMarkerElement touches.
class StubHTMLElement {
    readonly style: Record<string, string> = {};
    readonly removeAttribute = vi.fn();
}

// Turn a plain stub into an HTMLElement without a cast: give it the stubbed
// HTMLElement prototype, then narrow it through the same `instanceof` check
// production code uses. The stub implements only what the engine touches.
function asElement<T extends object>(stub: T): T & HTMLElement {
    Object.setPrototypeOf(stub, StubHTMLElement.prototype);
    if (!(stub instanceof HTMLElement)) throw new Error("HTMLElement is not stubbed");
    return stub;
}

function setup() {
    // The chevron's inline style, recording every property written.
    const styleWrites: string[] = [];
    const style = {
        left: "50%",
        top: "50%",
        transform: "",
        transition: "",
        display: "none",
        setProperty: vi.fn<(name: string, value: string) => void>(),
        getPropertyValue: () => "",
    };
    const marker = asElement({
        style: new Proxy(style, {
            set(target, property, value) {
                styleWrites.push(String(property));
                return Reflect.set(target, property, value);
            },
        }),
        classList: { remove: vi.fn(), toggle: vi.fn(), contains: () => false },
        querySelector: () => null,
        // The detached-mode clone (geoMarkerElement).
        cloneNode: () => new StubHTMLElement(),
    });
    const listeners = new Map<string, (ev: { originalEvent?: unknown }) => void>();
    const map = {
        eases: [] as FollowCameraOpts[],
        jumps: [] as FollowCameraOpts[],
        // What the camera getters read; a test sets it to where the user
        // left the map.
        camera: {
            center: { lng: 0, lat: 0 },
            zoom: 1,
            bearing: 0,
            pitch: 0,
            padding: { top: 0, bottom: 0, left: 0, right: 0 },
        },
        easeTo(opts: FollowCameraOpts) {
            this.eases.push(opts);
        },
        jumpTo(opts: FollowCameraOpts) {
            this.jumps.push(opts);
        },
        on(type: string, listener: (ev: { originalEvent?: unknown }) => void) {
            listeners.set(type, listener);
        },
        getBearing() {
            return this.camera.bearing;
        },
        getCenter() {
            return this.camera.center;
        },
        getZoom() {
            return this.camera.zoom;
        },
        getPitch() {
            return this.camera.pitch;
        },
        getPadding() {
            return this.camera.padding;
        },
        getContainer: () => ({ clientWidth: 853, clientHeight: 512 }),
        resize: vi.fn(),
        triggerRepaint: vi.fn(),
    };
    const reporter = { log: vi.fn(), report: vi.fn(), reportErrorThrottled: vi.fn() };
    const engine = createFollowEngine({
        reporter,
        chevron: { el: marker, path: null },
        map,
        createGeoMarker: () => ({
            setLngLat: vi.fn(),
            setRotation: vi.fn(),
            getElement: () => marker,
            remove: vi.fn(),
        }),
    });
    const push = (
        fix: { lat: number; lon: number },
        rightSafe = 0.428,
        zoom = 16,
        bottomSafe = 0.1,
    ): void =>
        engine.updateCamera(
            fix.lat,
            fix.lon,
            90,
            zoom,
            55,
            70,
            bottomSafe,
            rightSafe,
            0,
            "#3367d6",
        );
    const gesture = (type: string): void => listeners.get(type)?.({ originalEvent: {} });
    // A camera event without a user's input, as the end of any ease fires.
    const cameraEvent = (type: string): void => listeners.get(type)?.({});
    return { engine, map, marker, reporter, styleWrites, push, gesture, cameraEvent };
}

// The follow states the page has reported to the host, in order.
function followReports(page: ReturnType<typeof setup>): unknown[] {
    return page.reporter.report.mock.calls
        .filter(([kind]) => kind === "follow")
        .map(([, value]) => value);
}

beforeEach(() => {
    vi.useFakeTimers({
        toFake: ["Date", "setTimeout", "clearTimeout", "setInterval", "clearInterval"],
    });
    vi.setSystemTime(1_000_000);
    vi.stubGlobal("HTMLElement", StubHTMLElement);
});

afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
});

describe("the OSM follow engine", () => {
    it("lands the chevron and the camera together when a fix arrives mid-reflow", () => {
        const page = setup();
        page.push(FIX);
        vi.advanceTimersByTime(1_000);
        // The cards go away: the chevron glides to the centre line with the
        // camera's padding.
        page.push(FIX, 0);
        expect(page.map.eases.at(-1)?.duration).toBe(LAYOUT_REFLOW_MS);
        vi.advanceTimersByTime(100);
        page.push({ lat: FIX.lat + 1e-4, lon: FIX.lon }, 0);
        // The chevron keeps gliding, and the camera moves over the time its
        // transition has left rather than the 100 ms since the last fix.
        expect(page.marker.style.transition).toContain(`${LAYOUT_REFLOW_MS}ms linear`);
        expect(page.map.eases.at(-1)?.duration).toBe(LAYOUT_REFLOW_MS - 100);
        vi.advanceTimersByTime(LAYOUT_REFLOW_MS);
        expect(page.marker.style.transition).toBe("");
    });

    it("lets a fix after the reflow jump the chevron again", () => {
        const page = setup();
        page.push(FIX);
        vi.advanceTimersByTime(1_000);
        page.push(FIX, 0);
        vi.advanceTimersByTime(LAYOUT_REFLOW_MS + 40);
        page.push({ lat: FIX.lat + 1e-4, lon: FIX.lon }, 0);
        expect(page.marker.style.transition).toBe("");
        expect(page.map.eases.at(-1)?.duration).toBe(LAYOUT_REFLOW_MS + 40);
    });

    it("leaves the chevron's style alone on a fix that does not move it", () => {
        // develop wrote left, top, display, the turn and the transition on
        // every fix; an unchanged chevron must not dirty its style each time.
        const page = setup();
        page.push(FIX);
        vi.advanceTimersByTime(1_000);
        page.styleWrites.length = 0;
        // Nor its colour: the host sends the same one with every fix.
        vi.mocked(page.marker.style.setProperty).mockClear();
        page.push({ lat: FIX.lat + 1e-4, lon: FIX.lon });
        expect(page.styleWrites).toEqual([]);
        expect(page.marker.style.setProperty).not.toHaveBeenCalled();
    });

    it("raises the chevron and the padded centre above the middle when the overlays pass it", () => {
        // The bottom overlays cover 70 % of the 512 px map: the chevron sits
        // at their top edge, 30 % down, and the camera's bottom padding puts
        // the fix there.
        const page = setup();
        page.push(FIX, 0, 16, 0.7);
        expect(page.marker.style.top).toMatch(/%$/);
        expect(Number.parseFloat(page.marker.style.top)).toBeCloseTo(30);
        const padding = page.map.jumps.at(-1)?.padding;
        expect(padding?.top).toBe(0);
        expect(padding?.bottom).toBeCloseTo(2 * 0.2 * 512);
        // A re-follow eases home with the same padding.
        page.gesture("dragstart");
        page.engine.setFollow(true);
        expect(page.map.eases.at(-1)?.padding).toEqual(padding);
    });

    it("zooms a detached map about the padded centre, where the chevron was", () => {
        // MapLibre keeps the camera padding the follow eases set, and a zoom
        // with no centre zooms about the padded centre: the Google page's
        // detached zoom step matches this.
        const page = setup();
        page.push(FIX);
        page.gesture("dragstart");
        page.push(FIX, 0.428, 17);
        expect(page.map.eases.at(-1)).toEqual({
            zoom: 17,
            duration: DETACHED_ZOOM_STEP_MOTION.durationMs,
            easing: DETACHED_ZOOM_STEP_MOTION.easing,
            essential: true,
        });
    });
});

describe("the route overview", () => {
    const ROUTE: [number, number][] = [
        [FIX.lon, FIX.lat],
        [139.7, 35.66],
    ];
    const ALTERNATIVE: [number, number][] = [
        [FIX.lon, FIX.lat],
        [139.8, 35.72],
    ];
    // setRouteOverview's fractions, and the same in px of the 853 × 512 map.
    const INSETS = [0.1, 0.428, 0.2, 0] as const;
    const PADDING = { top: 0.1 * 512, bottom: 0.2 * 512, left: 0, right: 0.428 * 853 };
    // The ease that shows [points]. overviewFit's own arithmetic is pinned in
    // camera.test.ts; this pins what the engine hands it and how it moves.
    const overviewEase = (points: [number, number][], padding = PADDING): FollowCameraOpts => {
        const fit = overviewFit({
            widthPx: 853,
            heightPx: 512,
            insetsPx: padding,
            marginPx: OVERVIEW_MARGIN_PX,
            minZoom: OVERVIEW_MIN_ZOOM,
            maxZoom: OVERVIEW_MAX_ZOOM,
            points,
        });
        if (!fit) throw new Error("the test's routes must fit");
        return {
            center: fit.center,
            zoom: fit.zoom,
            bearing: 0,
            pitch: 0,
            padding,
            duration: ROUTE_OVERVIEW_MOTION.durationMs,
            easing: ROUTE_OVERVIEW_MOTION.easing,
            essential: true,
        };
    };
    // Where the user left a detached map.
    const USER_CAMERA = {
        center: { lng: 139.75, lat: 35.69 },
        zoom: 14.5,
        bearing: 30,
        pitch: 40,
        padding: { top: 20, bottom: 0, left: 0, right: 365 },
    };
    const restoreEase: FollowCameraOpts = {
        center: [139.75, 35.69],
        zoom: 14.5,
        bearing: 30,
        pitch: 40,
        padding: { top: 20, bottom: 0, left: 0, right: 365 },
        duration: ROUTE_OVERVIEW_MOTION.durationMs,
        easing: ROUTE_OVERVIEW_MOTION.easing,
        essential: true,
    };

    // A followed page with a fix and a route, then the request.
    function shownFromFollowing() {
        const page = setup();
        page.push(FIX);
        page.engine.setOverviewLines([ROUTE]);
        page.engine.setRouteOverview(...INSETS);
        return page;
    }

    // A page the user detached and left at USER_CAMERA, then the request.
    function shownFromDetached() {
        const page = setup();
        page.push(FIX);
        page.gesture("dragstart");
        page.cameraEvent("dragend");
        page.map.camera = USER_CAMERA;
        page.engine.setOverviewLines([ROUTE]);
        page.engine.setRouteOverview(...INSETS);
        return page;
    }

    it("shows the route and the fix from above when entered from following", () => {
        const page = shownFromFollowing();
        expect(page.map.eases.at(-1)).toEqual(overviewEase([...ROUTE, [FIX.lon, FIX.lat]]));
        // The vehicle as detached: the chevron hidden, the locate button lit.
        expect(page.marker.style.display).toBe("none");
        expect(followReports(page)).toEqual([false]);
    });

    it("shows the routes when entered from detached", () => {
        const page = shownFromDetached();
        expect(page.map.eases.at(-1)).toEqual(overviewEase([...ROUTE, [FIX.lon, FIX.lat]]));
        expect(followReports(page)).toEqual([false]);
    });

    it("moves only the marker on a fix while shown", () => {
        const page = shownFromFollowing();
        const eases = page.map.eases.length;
        vi.advanceTimersByTime(1_000);
        page.push({ lat: FIX.lat + 1e-4, lon: FIX.lon });
        expect([page.map.eases.length, page.map.jumps.length]).toEqual([eases, 1]);
    });

    it("suspends the auto re-follow while shown, and arms it again on a clear from detached", () => {
        // The gesture before the request armed it; the overview's own ease
        // ends with the events a gesture ends with.
        const page = shownFromDetached();
        page.cameraEvent("zoomend");
        page.cameraEvent("pitchend");
        page.gesture("dragstart");
        page.cameraEvent("dragend");
        vi.advanceTimersByTime(AUTO_REFOLLOW_MS * 2);
        expect(followReports(page)).toEqual([false]);
        page.engine.clearRouteOverview();
        vi.advanceTimersByTime(AUTO_REFOLLOW_MS - 1);
        expect(followReports(page)).toEqual([false]);
        vi.advanceTimersByTime(1);
        expect(followReports(page)).toEqual([false, true]);
    });

    it("fits again when the alternatives arrive", () => {
        const page = shownFromFollowing();
        page.engine.setOverviewLines([ROUTE, ALTERNATIVE]);
        expect(page.map.eases.at(-1)).toEqual(
            overviewEase([...ROUTE, ...ALTERNATIVE, [FIX.lon, FIX.lat]]),
        );
    });

    it("fits again when the insets change", () => {
        const page = shownFromFollowing();
        page.engine.setRouteOverview(0, 0, 0.5, 0);
        expect(page.map.eases.at(-1)).toEqual(
            overviewEase([...ROUTE, [FIX.lon, FIX.lat]], {
                top: 0,
                bottom: 0.5 * 512,
                left: 0,
                right: 0,
            }),
        );
    });

    it("leaves the camera where the user moved it", () => {
        const page = shownFromFollowing();
        page.gesture("dragstart");
        const eases = page.map.eases.length;
        page.engine.setOverviewLines([ROUTE, ALTERNATIVE]);
        page.engine.setRouteOverview(0, 0, 0.5, 0);
        expect(page.map.eases.length).toBe(eases);
    });

    it("counts the host's zoom step as the user's move", () => {
        const page = shownFromFollowing();
        page.push(FIX, 0.428, 17);
        expect(page.map.eases.at(-1)?.zoom).toBe(17);
        const eases = page.map.eases.length;
        page.engine.setOverviewLines([ROUTE, ALTERNATIVE]);
        expect(page.map.eases.length).toBe(eases);
    });

    it("stays dismissed after locate until a new request", () => {
        const page = shownFromFollowing();
        page.engine.setFollow(true);
        expect(followReports(page)).toEqual([false, true]);
        expect(page.map.eases.at(-1)?.center).toEqual([FIX.lon, FIX.lat]);
        const eases = page.map.eases.length;
        page.engine.setOverviewLines([ROUTE, ALTERNATIVE]);
        page.engine.setRouteOverview(0, 0, 0.5, 0);
        page.engine.clearRouteOverview();
        expect(page.map.eases.length).toBe(eases);
        expect(followReports(page)).toEqual([false, true]);
        // A new choice starts a new overview.
        page.engine.setRouteOverview(...INSETS);
        expect(page.map.eases.at(-1)).toEqual(
            overviewEase([...ROUTE, ...ALTERNATIVE, [FIX.lon, FIX.lat]]),
        );
    });

    it("re-attaches the follow on a clear after following", () => {
        const page = shownFromFollowing();
        page.engine.clearRouteOverview();
        expect(followReports(page)).toEqual([false, true]);
        expect(page.marker.style.display).toBe("block");
        const home = page.map.eases.at(-1);
        expect([home?.center, home?.bearing, home?.pitch, home?.duration]).toEqual([
            [FIX.lon, FIX.lat],
            90,
            55,
            REFOLLOW_MOTION.durationMs,
        ]);
    });

    it("returns to the user's camera on a clear after detached", () => {
        const page = shownFromDetached();
        page.engine.clearRouteOverview();
        expect(page.map.eases.at(-1)).toEqual(restoreEase);
        expect(followReports(page)).toEqual([false]);
        expect(page.marker.style.display).toBe("none");
    });

    it("keeps a request that arrives before the route", () => {
        const page = setup();
        page.push(FIX);
        page.engine.setRouteOverview(...INSETS);
        expect(page.map.eases).toEqual([]);
        expect(followReports(page)).toEqual([]);
        page.engine.setOverviewLines([ROUTE]);
        expect(page.map.eases.at(-1)).toEqual(overviewEase([...ROUTE, [FIX.lon, FIX.lat]]));
    });

    it("does nothing on a clear without a shown overview, once or twice", () => {
        const page = setup();
        page.push(FIX);
        page.engine.clearRouteOverview();
        page.engine.clearRouteOverview();
        // Never shown: the free rectangle is too small.
        page.engine.setOverviewLines([ROUTE]);
        page.engine.setRouteOverview(0.5, 0, 0.5, 0);
        page.engine.clearRouteOverview();
        expect([page.map.eases, followReports(page)]).toEqual([[], []]);
        // The shown overview's second clear finds nothing to undo.
        page.engine.setRouteOverview(...INSETS);
        page.engine.clearRouteOverview();
        const eases = page.map.eases.length;
        page.engine.clearRouteOverview();
        expect(page.map.eases.length).toBe(eases);
        expect(followReports(page)).toEqual([false, true]);
    });

    it("ignores bad insets with a log", () => {
        const page = setup();
        page.push(FIX);
        page.engine.setOverviewLines([ROUTE]);
        page.engine.setRouteOverview(Number.NaN, 0, 0, 0);
        page.engine.setRouteOverview(0, 1.5, 0, 0);
        page.engine.setRouteOverview(0, 0, -0.1, 0);
        expect(page.map.eases).toEqual([]);
        expect(page.reporter.log).toHaveBeenCalledTimes(3);
        // A bad push while shown leaves the overview as it is.
        page.engine.setRouteOverview(...INSETS);
        const eases = page.map.eases.length;
        page.engine.setRouteOverview(0, 0, 0, Number.POSITIVE_INFINITY);
        expect(page.map.eases.length).toBe(eases);
    });
});
