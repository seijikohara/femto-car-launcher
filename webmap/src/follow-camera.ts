// The camera-follow state machine of the MapLibre (OSM) backend: the whole
// follow/detach/refollow machine, the route overview the host requests while
// it offers a choice of routes, the smooth per-fix camera easing, and the
// screen-pinned chevron choreography, parameterised over a minimal structural
// map interface rather than the maplibre-gl types directly. The Google Maps
// backend keeps its own machine (its camera-change events carry no
// user-vs-programmatic flag and it has no mapId-free geo marker — see
// backends/googlemaps.ts) but moves the camera by the same rules: the
// motion policy (followMotion and the one-shot motions, curves included) and
// the orientation rule (followOrientation) live in camera.ts. The one-shot
// moves pass their curve to easeTo explicitly: it is MapLibre's own default,
// so the OSM map moves as it always has, and both backends read the curve
// from the one symbol.
import {
    type CameraMotion,
    decodeOverviewRequest,
    DETACHED_ZOOM_STEP_MOTION,
    type FollowFix,
    type FollowOrientation,
    followMotion,
    followOrientation,
    LAYOUT_REFLOW_MS,
    markerTransitionStep,
    ORIENTATION_FLIP_MOTION,
    OVERVIEW_MARGIN_PX,
    OVERVIEW_MAX_ZOOM,
    OVERVIEW_MIN_ZOOM,
    type OverviewRequest,
    overviewFit,
    overviewStepZoom,
    REFOLLOW_MOTION,
    ROUTE_OVERVIEW_MOTION,
} from "./camera";
import { createBearingReporter, type PageReporter } from "./bridge";
import {
    type ChevronHandles,
    geoMarkerElement,
    setChevronSpot,
    setChevronStyle,
    setChevronTransform,
    startStaleTicker,
} from "./chevron";
import { createFixIntake, createRefollowTimer, followPushOf } from "./fix-intake";
import { createMarkerTransition } from "./marker-motion";
import {
    type MarkerLayout,
    markerPadLeft,
    markerPadRight,
    markerPadVertical,
    markerSpot,
} from "./style";

// The camera-option shape this engine passes to easeTo/jumpTo — a structural
// subset of maplibre-gl's camera options.
export interface FollowCameraOpts {
    center?: [number, number];
    bearing?: number;
    zoom?: number;
    pitch?: number;
    padding?: { top: number; bottom: number; left: number; right: number };
    duration?: number;
    easing?: (t: number) => number;
    essential?: boolean;
}

// The map surface the engine drives; maplibregl.Map satisfies it structurally.
export interface GlFollowMap {
    easeTo(opts: FollowCameraOpts): unknown;
    jumpTo(opts: FollowCameraOpts): unknown;
    on(type: string, listener: (ev: { originalEvent?: unknown }) => void): unknown;
    getBearing(): number;
    // The rest of the camera, read only to remember a detached camera the
    // route overview will return to.
    getCenter(): { lng: number; lat: number };
    getZoom(): number;
    getPitch(): number;
    // maplibre-gl types each side optional, though it returns all four.
    getPadding(): { top?: number; bottom?: number; left?: number; right?: number };
    // Only the container's size is read (for the camera padding).
    getContainer(): Pick<HTMLElement, "clientWidth" | "clientHeight">;
    resize(): unknown;
    triggerRepaint(): unknown;
}

// The geo-anchored marker surface (the detached-mode clone); a maplibre Marker
// satisfies it structurally.
export interface GeoMarkerLike {
    setLngLat(lngLat: [number, number]): unknown;
    setRotation(deg: number): unknown;
    getElement(): HTMLElement;
    remove(): unknown;
}

export interface FollowEngineDeps {
    reporter: PageReporter;
    chevron: ChevronHandles;
    map: GlFollowMap;
    // Construct AND place a geo-anchored marker on the map (rotation aligned
    // to the map plane) — the one line that needs the concrete GL library.
    createGeoMarker(el: HTMLElement, lngLat: [number, number]): GeoMarkerLike;
}

// The bridge functions the engine implements; the backend module installs
// them on window (and replays any pending boot-stub calls).
export interface FollowEngine {
    updateCamera: Window["updateCamera"];
    setFollow: Window["setFollow"];
    setNorthUp: Window["setNorthUp"];
    setRouteOverview: Window["setRouteOverview"];
    clearRouteOverview: Window["clearRouteOverview"];
    // The lines the route overview fits, as GeoJSON [lon, lat] vertices: the
    // followed route and every alternative the map draws. The backend hands
    // them over whenever they change, whether an overview is requested or not.
    setOverviewLines: (lines: readonly (readonly [number, number])[][]) => void;
    // Host lifecycle resume: re-measure and repaint so the map recovers after
    // a pause/resume cycle (guards a stale GL surface on Android). A
    // function-typed property like the bridge functions above: the backend
    // installs it on window unbound, so it must not read `this`.
    onHostResume: () => void;
}

// A whole camera: where the follow takes the map, or a detached map as it is
// remembered and restored.
type CameraView = Required<
    Pick<FollowCameraOpts, "center" | "zoom" | "bearing" | "pitch" | "padding">
>;

// Whether two follow cameras are the same, value for value: a push that
// changes any of them, however little, is a real move and eases as before.
function sameCameraView(a: CameraView, b: CameraView): boolean {
    return (
        a.center[0] === b.center[0] &&
        a.center[1] === b.center[1] &&
        a.bearing === b.bearing &&
        a.zoom === b.zoom &&
        a.pitch === b.pitch &&
        a.padding.top === b.padding.top &&
        a.padding.bottom === b.padding.bottom &&
        a.padding.left === b.padding.left &&
        a.padding.right === b.padding.right
    );
}

// The camera a shown overview returns to on its clear: the follow, or the
// detached camera as the overview found it.
type OverviewOrigin = { kind: "following" } | { kind: "detached"; camera: CameraView };

// The route overview's life, each phase with the data it uses: "idle"
// without a request; "requested" until a fit first succeeds; "shown" while
// the camera shows the routes; "dismissed" once the user re-attached the
// follow during it, until the clear. [request] is the latest
// setRouteOverview: its insets, and the zoom-button offset every fit adds.
type OverviewState =
    | { phase: "idle" }
    | { phase: "requested"; request: OverviewRequest }
    | {
          phase: "shown";
          request: OverviewRequest;
          // Set when the overview is first shown.
          origin: OverviewOrigin;
          // The user moved the camera while the overview was shown: a
          // gesture, or the overview's zoom buttons. A refit would then
          // take the map out of the user's hands.
          userMoved: boolean;
      }
    | { phase: "dismissed" };

export function createFollowEngine(deps: FollowEngineDeps): FollowEngine {
    const { reporter, chevron, map } = deps;
    const markerEl = chevron.el;
    // Lockstep control for a layout reflow — see isPaddingOnlyReflow
    // and marker-motion.ts.
    const markerTransition = createMarkerTransition(markerEl, LAYOUT_REFLOW_MS);
    // The pushes' intake: the latest fix, its clock and the bearing
    // smoothing.
    const fixIntake = createFixIntake(chevron);
    const refollow = createRefollowTimer(() => setFollowing(true));

    // Mutable engine state in one const holder (let/var are banned — see
    // the lint block in vite.config.ts and no-let.js). Camera pushes and
    // follow flips all read and write through here.
    const state = {
        firstCamera: true,
        // Camera-follow state: true (default) keeps the camera glued to the
        // fixes; a user gesture detaches it (free pan), and AUTO_REFOLLOW_MS
        // after the last gesture — or an explicit host setFollow(true) —
        // re-attaches.
        following: true,
        // North-up pins the map to north and rotates the chevron to the
        // heading instead of rotating the map; pushed by the host from the
        // persisted setting.
        northUp: false,
        // While detached the screen-fixed chevron is wrong (it points at
        // arbitrary map), so a geo-anchored clone tracks the real GPS
        // position instead.
        geoMarker: null as GeoMarkerLike | null,
        // The lines a route overview fits (setOverviewLines).
        overviewLines: [] as readonly (readonly [number, number])[][],
        // The route overview (setRouteOverview). While shown, the engine is
        // detached (following is false) with the auto re-follow suspended.
        overview: { phase: "idle" } as OverviewState,
        // The detached camera a clear is easing back to, until that ease
        // ends: an overview requested meanwhile remembers this, not the
        // camera halfway home. Dropped when the user moves the map, which
        // ends the ease where the user leaves it.
        overviewReturning: null as { camera: CameraView; untilMs: number } | null,
        // The follow ease in flight, and when it lands: a push for the same
        // camera leaves it running (sameCameraView). The host pushes every
        // fix, a vehicle at rest on a route included, and a restart would
        // re-aim the ease from wherever it is, on a new duration and curve.
        followEase: null as { target: CameraView; untilMs: number } | null,
    };

    // Grey the chevron (and the detached-mode clone) when fixes stop arriving.
    startStaleTicker(chevron, fixIntake.lastFixMs, () => state.geoMarker?.getElement() ?? null);

    function syncGeoMarker(): void {
        const fix = fixIntake.lastFix();
        if (!fix) return;
        if (!state.geoMarker) {
            state.geoMarker = deps.createGeoMarker(geoMarkerElement(chevron), [fix.lon, fix.lat]);
        } else {
            state.geoMarker.setLngLat([fix.lon, fix.lat]);
        }
        state.geoMarker.setRotation(fix.heading);
        // Mirror the DOM chevron (the single source for marker colour and
        // staleness) so an accent change or a signal loss while detached
        // reaches the clone too.
        const el = state.geoMarker.getElement();
        const fill = chevron.path?.getAttribute("fill");
        const clonePath = el.querySelector("path");
        if (fill && clonePath) clonePath.setAttribute("fill", fill);
        el.style.setProperty("--marker-color", markerEl.style.getPropertyValue("--marker-color"));
        el.classList.toggle("stale", markerEl.classList.contains("stale"));
    }

    // The map's bearing and the chevron's turn for a fix, from the one rule
    // both backends orient by (followOrientation; MapLibre always rotates):
    // north-up keeps the map pinned to north and rotates the chevron to the
    // heading instead; heading-up rotates the map and the chevron points up.
    function orientationFor(heading: number): FollowOrientation {
        return followOrientation(state.northUp, heading, true);
    }

    // Turn the chevron by [turn]; the perspective transform lays it onto the
    // tilted ground plane.
    function syncChevron(tilt: number, turn: number): void {
        setChevronTransform(markerEl, tilt, turn, true);
    }

    // The camera padding that lands the fix under the chevron at its spot
    // (markerSpot), for the map's current size: the per-fix push and the
    // re-follow must agree on it.
    function followPadding(layout: MarkerLayout): NonNullable<FollowCameraOpts["padding"]> {
        return {
            ...markerPadVertical(
                layout.markerPos,
                layout.bottomSafe,
                map.getContainer().clientHeight || 0,
            ),
            left: markerPadLeft(layout.leftSafe, map.getContainer().clientWidth || 0),
            right: markerPadRight(layout.rightSafe, map.getContainer().clientWidth || 0),
        };
    }

    // The follow camera for [fix]: where the per-fix push and the re-follow
    // both take the map.
    function followTarget(fix: FollowFix): CameraView {
        return {
            center: [fix.lon, fix.lat],
            bearing: orientationFor(fix.heading).mapBearing,
            zoom: fix.zoom,
            pitch: fix.tilt,
            padding: followPadding(fix),
        };
    }

    // Ease to the follow camera [target], remembered as the follow ease in
    // flight until it lands.
    function easeFollow(target: CameraView, motion: CameraMotion): void {
        state.followEase = { target, untilMs: Date.now() + motion.durationMs };
        map.easeTo({
            ...target,
            duration: motion.durationMs,
            easing: motion.easing,
            essential: true,
        });
    }

    function easeHome(motion: CameraMotion): void {
        const fix = fixIntake.lastFix();
        if (!fix) return;
        easeFollow(followTarget(fix), motion);
    }

    // Every phase change goes through here, so the host hears exactly once
    // each time the overview starts or stops being shown, whatever ends it:
    // the host's zoom buttons step the overview only while it is shown.
    function setOverview(next: OverviewState): void {
        const wasShown = state.overview.phase === "shown";
        state.overview = next;
        if (wasShown !== (next.phase === "shown")) {
            reporter.report("overview", next.phase === "shown");
        }
    }

    function setFollowing(follow: boolean): void {
        if (state.following === follow) return;
        state.following = follow;
        reporter.report("follow", follow);
        if (follow) {
            // The user pressed locate during the overview (the auto re-follow
            // is suspended while it is shown): later route or inset pushes
            // must not pull the camera back.
            if (state.overview.phase === "shown") setOverview({ phase: "dismissed" });
            // The ease home replaces any return ease in flight.
            state.overviewReturning = null;
            refollow.cancel();
            state.geoMarker?.remove();
            state.geoMarker = null;
            setChevronStyle(markerEl, "display", "block");
            // Ease home in one continuous transition; the per-fix cadence
            // easing resumes from the next push.
            easeHome(REFOLLOW_MOTION);
        } else {
            // The map is the user's: no follow ease is left to keep.
            state.followEase = null;
            // The screen-fixed chevron points at arbitrary map while
            // detached; the geo-anchored clone tracks the real position
            // instead.
            setChevronStyle(markerEl, "display", "none");
            syncGeoMarker();
        }
    }

    function armRefollow(): void {
        // Suspended while the overview is shown: a re-follow would end it
        // while the user compares the routes. The end events of every camera
        // move land here, the overview's own eases included.
        if (state.overview.phase === "shown") return;
        refollow.arm();
    }

    // The user moved the map: a shown overview stays where the user puts it,
    // and a return ease ends where the user stops it.
    function noteUserMove(): void {
        if (state.overview.phase === "shown") state.overview.userMoved = true;
        state.overviewReturning = null;
    }

    // dragstart fires only for user drags; zoom/rotate/pitch start also fire
    // for camera API moves, so those gate on originalEvent (user input only).
    map.on("dragstart", () => {
        setFollowing(false);
        refollow.cancel();
        noteUserMove();
    });
    for (const ev of ["zoomstart", "rotatestart", "pitchstart"] as const) {
        map.on(ev, (e) => {
            if (e.originalEvent) {
                setFollowing(false);
                refollow.cancel();
                noteUserMove();
            }
        });
    }
    for (const ev of ["dragend", "zoomend", "rotateend", "pitchend"] as const) {
        map.on(ev, () => {
            if (!state.following) armRefollow();
        });
    }

    // Report the camera bearing so the host's compass overlay can track the
    // map orientation in either mode (throttled — see createBearingReporter).
    const reportBearing = createBearingReporter(reporter.report);
    map.on("move", () => reportBearing(map.getBearing()));

    // The camera the map shows now.
    function shownCamera(): CameraView {
        const center = map.getCenter();
        const padding = map.getPadding();
        return {
            center: [center.lng, center.lat],
            zoom: map.getZoom(),
            bearing: map.getBearing(),
            pitch: map.getPitch(),
            padding: {
                top: padding.top ?? 0,
                bottom: padding.bottom ?? 0,
                left: padding.left ?? 0,
                right: padding.right ?? 0,
            },
        };
    }

    // Show the overview, or fit it again to new routes or insets: the first
    // fit that succeeds after the request enters the mode, and a shown
    // overview refits until the user moves the map. There is nothing to fit
    // without a line, whatever the fix; the request then waits for one.
    function syncOverview(): void {
        const overview = state.overview;
        const refit = overview.phase === "shown" && !overview.userMoved;
        if (overview.phase !== "requested" && !refit) return;
        if (state.overviewLines.length === 0) return;
        const { insets } = overview.request;
        const container = map.getContainer();
        const width = container.clientWidth || 0;
        const height = container.clientHeight || 0;
        const padding = {
            top: insets.top * height,
            bottom: insets.bottom * height,
            left: insets.left * width,
            right: insets.right * width,
        };
        const fix = fixIntake.lastFix();
        const points = state.overviewLines.flat();
        const fit = overviewFit({
            widthPx: width,
            heightPx: height,
            insetsPx: padding,
            marginPx: OVERVIEW_MARGIN_PX,
            minZoom: OVERVIEW_MIN_ZOOM,
            maxZoom: OVERVIEW_MAX_ZOOM,
            points: fix ? [...points, [fix.lon, fix.lat]] : points,
        });
        if (!fit) return;
        if (overview.phase === "requested") {
            const returning = state.overviewReturning;
            state.overviewReturning = null;
            const origin: OverviewOrigin = state.following
                ? { kind: "following" }
                : {
                      kind: "detached",
                      camera:
                          returning && Date.now() < returning.untilMs
                              ? returning.camera
                              : shownCamera(),
                  };
            // Shown before anything moves: the ease below interrupts any
            // camera move in flight, whose end events arrive inside the
            // easeTo call and must find the auto re-follow suspended.
            setOverview({ phase: "shown", request: overview.request, origin, userMoved: false });
            refollow.cancel();
            // The vehicle as the detached mode shows it: the geo marker, the
            // chevron hidden, and a follow event that lights the host's
            // locate button.
            setFollowing(false);
        }
        map.easeTo({
            center: fit.center,
            zoom: overviewStepZoom(fit.zoom, overview.request.zoomSteps),
            bearing: 0,
            pitch: 0,
            padding,
            duration: ROUTE_OVERVIEW_MOTION.durationMs,
            easing: ROUTE_OVERVIEW_MOTION.easing,
            essential: true,
        });
    }

    return {
        // Android -> JS: smooth heading-up camera follow (easeTo interpolates
        // between sparse GPS fixes). The first fix jumps (no fly-in from
        // [0,0]); the rest ease. The chevron is pinned on screen (not
        // geo-anchored), so only the camera moves and the chevron stays put
        // while the map slides + rotates beneath it. The chevron's screen
        // position tracks markerPos and the safe-area fractions, matching the
        // camera padding so the location renders right under it.
        // [markerColor] (Material primary) self-heals if the first push raced
        // page load.
        updateCamera(
            lat,
            lon,
            bearing,
            zoom,
            tilt,
            markerPos,
            bottomSafe,
            rightSafe,
            leftSafe,
            markerColor,
        ): void {
            const intake = fixIntake.accept(
                lat,
                lon,
                bearing,
                zoom,
                tilt,
                markerPos,
                bottomSafe,
                rightSafe,
                leftSafe,
                markerColor,
            );
            if (!intake) return;
            const { fix } = intake;
            if (!state.following) {
                // Detached (free pan): the camera stays the user's, the
                // geo-anchored marker tracks the fixes — except a pushed ZOOM
                // change is the user's +/- button, applied to the free camera
                // about its padded centre: easeTo keeps the padding the follow
                // eases set, so the zoom pivots where the chevron was.
                syncGeoMarker();
                // Not in a shown overview: the pushed zoom belongs to the
                // follow view and takes effect on its return, while the
                // overview's own buttons arrive as setRouteOverview's steps.
                if (state.overview.phase === "shown") return;
                if (intake.zoomStepped) {
                    noteUserMove();
                    map.easeTo({
                        zoom: fix.zoom,
                        duration: DETACHED_ZOOM_STEP_MOTION.durationMs,
                        easing: DETACHED_ZOOM_STEP_MOTION.easing,
                        essential: true,
                    });
                }
                return;
            }
            const reflowRemainingMs = markerTransition.remainingMs();
            const motion = followMotion(followPushOf(intake, state.firstCamera, reflowRemainingMs));
            state.firstCamera = false;
            // Lockstep: arm the marker's CSS transition on a reflow so its
            // left/top write below glides instead of jumping; keep it while
            // a reflow is still in flight, the camera finishing over the
            // time it has left; clear it otherwise so a real fix keeps
            // snapping the screen-pinned marker while the camera eases the
            // ground underneath it.
            markerTransition.apply(markerTransitionStep(motion, reflowRemainingMs));
            const spot = markerSpot(fix);
            setChevronSpot(markerEl, spot);
            const orientation = orientationFor(fix.heading);
            syncChevron(fix.tilt, orientation.chevronTurn);
            setChevronStyle(markerEl, "display", "block");
            const target = followTarget(fix);
            const running = state.followEase;
            if (motion === null) {
                state.followEase = null;
                map.jumpTo(target);
            } else if (
                running === null ||
                Date.now() >= running.untilMs ||
                !sameCameraView(running.target, target)
            ) {
                easeFollow(target, motion);
            }
        },
        setFollow(follow): void {
            setFollowing(follow);
        },
        setNorthUp(enabled): void {
            state.northUp = enabled;
            // The flip's ease below cuts short any follow ease.
            state.followEase = null;
            // Re-orient immediately while following; a detached camera keeps
            // the user's rotation until re-attach. The chevron flips with the
            // camera — waiting for the next fix would leave it pointing wrong
            // for up to one GPS interval.
            const fix = fixIntake.lastFix();
            if (state.following && fix) {
                const orientation = orientationFor(fix.heading);
                map.easeTo({
                    bearing: orientation.mapBearing,
                    duration: ORIENTATION_FLIP_MOTION.durationMs,
                    easing: ORIENTATION_FLIP_MOTION.easing,
                    essential: true,
                });
                syncChevron(fix.tilt, orientation.chevronTurn);
            }
        },
        setRouteOverview(top, right, bottom, left, zoomSteps): void {
            const request = decodeOverviewRequest(top, right, bottom, left, zoomSteps);
            if (!request) {
                reporter.log(
                    `route overview request rejected: ${top},${right},${bottom},${left},${zoomSteps}`,
                );
                return;
            }
            const current = state.overview;
            // A dismissed overview keeps no request: whatever arrives, it
            // stays dismissed until the clear, and fits nothing.
            const previous =
                current.phase === "requested" || current.phase === "shown" ? current.request : null;
            const insetsChanged =
                previous === null ||
                previous.insets.top !== request.insets.top ||
                previous.insets.right !== request.insets.right ||
                previous.insets.bottom !== request.insets.bottom ||
                previous.insets.left !== request.insets.left;
            const stepDelta = request.zoomSteps - (previous?.zoomSteps ?? 0);
            if (current.phase === "idle") {
                setOverview({ phase: "requested", request });
            } else if (current.phase !== "dismissed") {
                current.request = request;
            }
            const overview = state.overview;
            // Entering, or a refit to new insets the user has left alone:
            // the fit carries the steps.
            if (overview.phase !== "shown" || (insetsChanged && !overview.userMoved)) {
                syncOverview();
                return;
            }
            if (stepDelta === 0) return;
            // The overview's zoom buttons: an explicit zoom whatever the user
            // did before, about the padded centre (easeTo keeps the insets'
            // padding) and without recentring, as the detached zoom step.
            // The map is the user's from here: no refit pulls it back.
            overview.userMoved = true;
            map.easeTo({
                zoom: overviewStepZoom(map.getZoom(), stepDelta),
                duration: DETACHED_ZOOM_STEP_MOTION.durationMs,
                easing: DETACHED_ZOOM_STEP_MOTION.easing,
                essential: true,
            });
        },
        clearRouteOverview(): void {
            const overview = state.overview;
            const origin = overview.phase === "shown" ? overview.origin : null;
            // Forgotten first: the moves below must find the auto re-follow
            // no longer suspended.
            setOverview({ phase: "idle" });
            if (!origin) return;
            if (origin.kind === "following") {
                // The follow view derives from the host's settings and the
                // latest fix, so re-attaching is the view the overview found.
                setFollowing(true);
                return;
            }
            state.overviewReturning = {
                camera: origin.camera,
                untilMs: Date.now() + ROUTE_OVERVIEW_MOTION.durationMs,
            };
            map.easeTo({
                ...origin.camera,
                duration: ROUTE_OVERVIEW_MOTION.durationMs,
                easing: ROUTE_OVERVIEW_MOTION.easing,
                essential: true,
            });
            // Still detached: the auto re-follow counts from here, as after
            // a gesture.
            armRefollow();
        },
        setOverviewLines(lines): void {
            state.overviewLines = lines;
            syncOverview();
        },
        onHostResume(): void {
            map.resize();
            map.triggerRepaint();
        },
    };
}
