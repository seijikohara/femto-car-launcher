// Pure camera-follow math, kept free of MapLibre runtime and DOM state so it is
// unit-testable (see camera.test.ts); the backends and follow-camera.ts own the
// page wiring.
import type { MarkerSpot } from "./style";

// How long after the last camera push the position counts as lost (a tunnel):
// the chevron greys out, and the next push snaps the camera instead of easing
// across the gap. The host pushes once per location or camera-config update and
// goes quiet on signal loss, so the page ages the last push rather than waiting
// for a null. Mirrors LOCATION_STALE_THRESHOLD_MS in the Kotlin data layer
// (LocationFreshness.kt).
export const LOCATION_STALE_THRESHOLD_MS = 10_000;

// Bounds for the cadence-matched ease duration. The floor keeps a burst of
// near-simultaneous fixes from degenerating into zero-length jumps; the ceiling
// keeps a slow provider (or a dropped fix) from easing glacially long after the
// vehicle has moved on.
export const MIN_EASE_MS = 100;
export const MAX_EASE_MS = 2_000;

// Ease duration matched to the measured inter-fix interval, so each ease
// finishes right as the next fix lands and the camera never stops between
// fixes. The previous fixed 1000 ms duration fought the fix cadence (250 ms
// default): every fix interrupted the running ease and restarted its
// accelerate-decelerate curve, which read as stop-start jank.
export function easeDurationMs(dtMs: number): number {
    return Math.max(MIN_EASE_MS, Math.min(MAX_EASE_MS, dtMs));
}

// Constant-velocity easing for chained per-fix eases. The default cubic curve
// accelerates and decelerates inside every segment, so a chain of them pulses;
// back-to-back linear segments compose into one continuous glide (the GPS
// speed itself provides the real-world acceleration).
export function linearEase(t: number): number {
    return t;
}

// The easing curve of a CSS cubic-bezier(p1x, p1y, p2x, p2y) timing function:
// progress in, eased progress out. A port of the @mapbox/unitbezier solver
// MapLibre bundles — up to eight Newton steps on x(t), then up to twenty
// bisection steps where Newton stalls on a flat stretch or does not converge
// — to the same 1e-6 tolerance, so a curve evaluated here matches MapLibre's
// own. Importing MapLibre's copy instead would pull maplibre-gl into the
// Google Maps page's bundle.
export function cubicBezier(
    p1x: number,
    p1y: number,
    p2x: number,
    p2y: number,
): (t: number) => number {
    const cx = 3 * p1x;
    const bx = 3 * (p2x - p1x) - cx;
    const ax = 1 - cx - bx;
    const cy = 3 * p1y;
    const by = 3 * (p2y - p1y) - cy;
    const ay = 1 - cy - by;
    const curveX = (s: number): number => ((ax * s + bx) * s + cx) * s;
    const curveY = (s: number): number => ((ay * s + by) * s + cy) * s;
    const slopeX = (s: number): number => (3 * ax * s + 2 * bx) * s + cx;
    const epsilon = 1e-6;
    // The curve parameter s whose x(s) is [x]; recursion stands in for the
    // original loops (let is banned — see the vite.config.ts lint block).
    const newton = (x: number, s: number, step: number): number | null => {
        if (step === 8) return null;
        const dx = curveX(s) - x;
        if (Math.abs(dx) < epsilon) return s;
        const slope = slopeX(s);
        if (Math.abs(slope) < 1e-6) return null;
        return newton(x, s - dx / slope, step + 1);
    };
    const bisect = (x: number, s: number, lo: number, hi: number, step: number): number => {
        if (step === 20) return s;
        const xs = curveX(s);
        if (Math.abs(xs - x) < epsilon) return s;
        return x > xs
            ? bisect(x, (s + hi) / 2, s, hi, step + 1)
            : bisect(x, (lo + s) / 2, lo, s, step + 1);
    };
    return (t: number): number => {
        if (t <= 0) return 0;
        if (t >= 1) return 1;
        return curveY(newton(t, t, 0) ?? bisect(t, t, 0, 1, 0));
    };
}

// The curve of the one-shot camera moves below, which start and end at rest,
// unlike the chained per-fix segments: MapLibre's default easeTo curve (CSS
// `ease`), which starts fast and settles gently. The OSM engine passes it to
// easeTo and the Google Maps page's glide (camera-glide.ts) applies it, so
// both maps take the one curve from here.
export const defaultEase = cubicBezier(0.25, 0.1, 0.25, 1);

// How a camera move plays out: an ease of this length and shape.
export interface CameraMotion {
    durationMs: number;
    easing: (t: number) => number;
}

// The one-shot camera moves, shared by both backends' follow machines so the
// two maps move alike. A re-follow eases the camera home in one continuous
// transition; a north-up flip re-orients while following; a pushed zoom step
// while detached (the host's +/- button) zooms the free camera about the
// chevron's spot — the padded centre on the OSM map, the anchor at the spot
// on the Google map.
export const REFOLLOW_MOTION: CameraMotion = { durationMs: 600, easing: defaultEase };
export const ORIENTATION_FLIP_MOTION: CameraMotion = { durationMs: 400, easing: defaultEase };
export const DETACHED_ZOOM_STEP_MOTION: CameraMotion = { durationMs: 250, easing: defaultEase };

// WGS84 coordinate bounds. A push outside them (or a non-finite one) makes the
// camera target garbage and throws the marker off the viewport until the next
// fix lands. Kotlin filters such fixes before they reach the bridge — see
// isUsableFix in LocationSanity.kt, which is the primary gate; this is defence
// in depth on the one value the page cannot render its way out of.
export const MAX_LATITUDE_DEG = 90;
export const MAX_LONGITUDE_DEG = 180;

export function isRealPosition(lat: number, lon: number): boolean {
    return (
        Number.isFinite(lat) &&
        Number.isFinite(lon) &&
        Math.abs(lat) <= MAX_LATITUDE_DEG &&
        Math.abs(lon) <= MAX_LONGITUDE_DEG
    );
}

// Bearings above this delta track immediately: a genuine turn must not lag
// behind a low-pass filter. Below it, the EMA damps the few-degree GNSS
// azimuth jitter that otherwise wobbles the whole heading-up map.
export const BEARING_SNAP_DELTA_DEG = 45;

// EMA weight for bearing smoothing; higher follows the raw azimuth faster.
const BEARING_SMOOTHING_ALPHA = 0.5;

// The signed shortest rotation from [from] to [to], in [-180, 180).
export function shortestBearingDelta(from: number, to: number): number {
    const raw = (((to - from) % 360) + 540) % 360;
    return raw - 180;
}

// Smooth the raw GNSS bearing against the previously applied one: jitter-scale
// deltas are low-passed, turn-scale deltas pass through, and a null previous
// bearing (first fix, or a fix after a signal gap) adopts the raw value.
export function smoothedBearing(
    previous: number | null,
    next: number,
    alpha: number = BEARING_SMOOTHING_ALPHA,
): number {
    if (previous === null) return normalizeBearing(next);
    const delta = shortestBearingDelta(previous, next);
    if (Math.abs(delta) > BEARING_SNAP_DELTA_DEG) return normalizeBearing(next);
    return normalizeBearing(previous + alpha * delta);
}

// [bearing] folded into [0, 360).
export function normalizeBearing(bearing: number): number {
    return ((bearing % 360) + 360) % 360;
}

// How long after the user's last gesture the camera re-attaches to the
// location follow on its own. Long enough to read the map after a scroll,
// short enough that a driver who forgets the map is detached gets the
// car-nav-standard automatic recovery.
export const AUTO_REFOLLOW_MS = 15_000;

// The follow camera's orientation for one fix: the bearing the map rotates
// to, and the chevron's turn on screen.
export interface FollowOrientation {
    mapBearing: number;
    chevronTurn: number;
}

// A map that can rotate ([mapRotates]: MapLibre, a Google vector map) turns to
// the smoothed heading of every fix in heading-up, the chevron pointing
// straight up, and pins to north in north-up, the chevron turned to the
// heading. Nothing holds the map back from a small turn: a map left short of
// the heading shows the road and the arrow off vertical by the difference. A
// map that cannot rotate (a Google raster map) stays north-up and the chevron
// always carries the heading. Both backends orient through here, so the maps
// and their chevrons turn alike.
export function followOrientation(
    northUp: boolean,
    heading: number,
    mapRotates: boolean,
): FollowOrientation {
    if (!mapRotates) return { mapBearing: 0, chevronTurn: heading };
    return { mapBearing: northUp ? 0 : heading, chevronTurn: northUp ? heading : 0 };
}

// --- Layout-reflow lockstep --------------------------------------------------
// A dashboard layout change (a dock-position change, a card-visibility
// toggle, or a driver-side flip — see DashboardScaffold.kt) changes which
// overlay reserves screen space, so the host re-derives MapConfig's safe-area
// fractions and re-pushes the SAME GPS fix through updateCamera with only the
// padding changed — a "reflow", as opposed to a genuine fix where the center
// itself moves. The screen-pinned marker is normally repositioned with an
// instant style write while the camera eases toward the new padding over the
// GPS-cadence duration (easeDurationMs); on a reflow that reads as the marker
// snapping ahead of the map sliding underneath it. isPaddingOnlyReflow tells
// the two apart so the caller can glide both together instead.

// Tolerance for "same center", in degrees. Far tighter than any real
// fix-to-fix GPS movement (even a parked vehicle's noise floor is orders of
// magnitude above this) but loose enough to absorb the Kotlin-double ->
// JS-string -> JS-double round-trip through evaluateJavascript.
const REFLOW_CENTER_EPSILON_DEG = 1e-7;

// The camera-relevant fields of one host push. lon/lat name the coordinate
// pair generically; both pages keep their fixes in this shape (FollowFix).
export interface ReflowFix {
    lon: number;
    lat: number;
    markerPos: number;
    bottomSafe: number;
    rightSafe: number;
    leftSafe: number;
}

// The zoom a push without a finite zoom follows at. Mirrors DEFAULT_MAP_ZOOM
// in DisplaySettings.kt; the host always sends a whole zoom, so this only
// stands in for a broken one.
export const DEFAULT_FOLLOW_ZOOM = 16;

// One host push as both follow machines keep it (fix-intake.ts): the
// position, the smoothed heading, and the camera and layout values with a
// missing one at its default.
export interface FollowFix extends ReflowFix {
    heading: number;
    zoom: number;
    tilt: number;
}

// True when [next] holds the same center as [previous] but a different
// safe-area padding (a layout reflow, not a new fix). A null
// [previous] (no push yet) or a moved center (a genuine fix, coincidentally
// alongside a padding change) both return false — see the call sites, which
// additionally gate this on "not the first camera push" and "not a signal
// gap" (those already force the existing snap path regardless).
export function isPaddingOnlyReflow(previous: ReflowFix | null, next: ReflowFix): boolean {
    if (!previous) return false;
    const sameCenter =
        Math.abs(previous.lon - next.lon) < REFLOW_CENTER_EPSILON_DEG &&
        Math.abs(previous.lat - next.lat) < REFLOW_CENTER_EPSILON_DEG;
    if (!sameCenter) return false;
    return (
        previous.markerPos !== next.markerPos ||
        previous.bottomSafe !== next.bottomSafe ||
        previous.rightSafe !== next.rightSafe ||
        previous.leftSafe !== next.leftSafe
    );
}

// A parked vehicle still gets fixes (one per request interval, more from a
// fast receiver), with a position that wanders by GNSS noise. Moving the
// camera to each one keeps the map rendering continuously (every move lasts
// until the next fix), which on a slow head unit (a pitched 3D map) costs more
// than a full big core in the launcher plus the WebView GPU thread. A fix whose
// camera would move by less than this many screen pixels from the camera the
// follow last aimed at, with the same zoom, tilt, padding and (within
// FOLLOW_STILL_BEARING_DEG) heading, starts no move (isStillFollowFix). 1.5 px
// (about 1.2 m at zoom 16 in mid latitudes) sits above a 10 Hz receiver's
// fix-to-fix jitter; the skipped fix is not aimed at, so slow drift still adds
// up to a move. This complements followPushMoves, which only keeps a move in
// flight: once a move has landed, a push of the same camera would start
// another. The host holds the last moving bearing near standstill
// (carriedBearing in MapPanel.kt), so a parked car's heading noise does not
// defeat the gate.
export const FOLLOW_STILL_PX = 1.5;
export const FOLLOW_STILL_BEARING_DEG = 0.5;

// Web Mercator ground resolution of 512-px tiles at zoom 0, metres per pixel
// at the equator (MapLibre's tile size; Google's 256-px world at zoom z equals
// this at z - 1, so the gate is stricter there, never looser).
const EARTH_CIRCUMFERENCE_M = 40_075_016.686;
const TILE_SIZE_PX = 512;

// True when [next] would leave the follow camera visually where [aimed] put
// it: see FOLLOW_STILL_PX. Any other change (zoom, tilt, padding, a real turn)
// returns false so the push moves the camera as before; so does a null
// [aimed] (nothing aimed at yet, or after a snap or a detach).
export function isStillFollowFix(aimed: FollowFix | null, next: FollowFix): boolean {
    if (!aimed) return false;
    if (
        aimed.zoom !== next.zoom ||
        aimed.tilt !== next.tilt ||
        aimed.markerPos !== next.markerPos ||
        aimed.bottomSafe !== next.bottomSafe ||
        aimed.rightSafe !== next.rightSafe ||
        aimed.leftSafe !== next.leftSafe
    ) {
        return false;
    }
    const turn = Math.abs(((((next.heading - aimed.heading) % 360) + 540) % 360) - 180);
    if (turn >= FOLLOW_STILL_BEARING_DEG) return false;
    const latRad = (next.lat * Math.PI) / 180;
    const metresPerPx =
        (EARTH_CIRCUMFERENCE_M * Math.cos(latRad)) / (TILE_SIZE_PX * 2 ** next.zoom);
    const metresPerDeg = EARTH_CIRCUMFERENCE_M / 360;
    const dx = (next.lon - aimed.lon) * metresPerDeg * Math.cos(latRad);
    const dy = (next.lat - aimed.lat) * metresPerDeg;
    return Math.hypot(dx, dy) / metresPerPx < FOLLOW_STILL_PX;
}

// Fixed lockstep duration for a padding-only reflow, used by both backends'
// follow machines: the marker's CSS transition and the camera ease both run
// this long, so they land together. A reflow is driven by a dashboard layout
// transition, not a new GPS fix, so it uses a fixed duration matched to the
// app-side layout-transition pace (Motion.kt's STANDARD tween is 220 ms, plus
// margin) rather than easeDurationMs's cadence-matched (and much wider, up to
// MAX_EASE_MS) range. Linear, like the marker's transition, so the two stay
// aligned throughout rather than only at the ends.
export const LAYOUT_REFLOW_MS = 260;
export const REFLOW_MOTION: CameraMotion = { durationMs: LAYOUT_REFLOW_MS, easing: linearEase };

// The one push of a follow camera: what the machines measure about it.
export interface FollowPush {
    // No camera placed yet: the first fix snaps rather than flying in from
    // the map's construction centre.
    firstCamera: boolean;
    // The fix arrived past LOCATION_STALE_THRESHOLD_MS after the previous
    // one; easing across a tunnel would glide through geometry, so snap.
    signalGap: boolean;
    // A padding-only reflow (isPaddingOnlyReflow) rather than a moved centre.
    reflow: boolean;
    // The measured interval since the previous push.
    sinceLastFixMs: number;
    // How long the chevron's glide to a new spot (a reflow, or a Google
    // spotMotion move) has left, from its CSS transition
    // (MarkerTransition.remainingMs); 0 when none is in flight.
    reflowRemainingMs: number;
}

// How the camera moves for one follow push, or null to snap — the one
// decision both backends' follow machines make. A snap wins over a reflow: a
// signal gap can arrive with a padding change and must still snap. A reflow
// takes the marker-lockstep motion (the caller arms the marker's transition
// on exactly that identity). A fix that arrives while the chevron still
// glides to a new spot moves the camera over the time that glide has left,
// with its linear curve: the camera's chevron offset then finishes in step
// with the chevron's transition, which stays armed (markerTransitionStep),
// instead of the chevron jumping ahead of a camera that catches up over the
// fix's segment. Everything else is a cadence-matched linear segment:
// back-to-back segments compose into one continuous glide instead of
// fixed-duration cubic eases that restart (accelerate-decelerate) on every
// fix.
export function followMotion(push: FollowPush): CameraMotion | null {
    if (push.firstCamera || push.signalGap) return null;
    if (push.reflow) return REFLOW_MOTION;
    if (push.reflowRemainingMs > 0) return reflowMotionWithin(push.reflowRemainingMs);
    return { durationMs: easeDurationMs(push.sinceLastFixMs), easing: linearEase };
}

// Whether a follow push for the camera [target] starts a move, the one rule
// both backends' follow machines keep a move in flight by. Not while a follow
// move toward that very camera is in flight ([aimed], [inFlight]): the host
// pushes every fix, a vehicle at rest on a route included, and a new move
// would re-aim the one in flight from wherever it got to, on the push's own
// duration and curve. A push that changes any value of the camera, however
// little, is a real move and always starts one.
export function followPushMoves<T extends object>(
    aimed: T | null,
    inFlight: boolean,
    target: T,
): boolean {
    return !inFlight || aimed === null || !sameCameraValues(aimed, target);
}

// Two cameras value for value: numbers by ===, arrays and objects key by key.
function sameCameraValues(a: unknown, b: unknown): boolean {
    if (a === b) return true;
    if (typeof a !== "object" || typeof b !== "object" || a === null || b === null) return false;
    const keys = Object.keys(a);
    return (
        keys.length === Object.keys(b).length &&
        keys.every((key) => sameCameraValues(Reflect.get(a, key), Reflect.get(b, key)))
    );
}

// The reflow motion for a camera move that must land with a chevron glide
// still in flight: the time that glide has left ([reflowRemainingMs], from
// MarkerTransition.remainingMs) on the reflow's own linear curve, or the
// whole REFLOW_MOTION when none is in flight. That last is the
// REFLOW_MOTION object itself, the identity markerTransitionStep arms the
// chevron's transition on: a move that does not move the chevron (the
// Google lens glide) must never hand this motion to markerTransitionStep.
export function reflowMotionWithin(reflowRemainingMs: number): CameraMotion {
    return reflowRemainingMs > 0
        ? { durationMs: reflowRemainingMs, easing: REFLOW_MOTION.easing }
        : REFLOW_MOTION;
}

// What a camera move does to the chevron's CSS transition (marker-motion.ts),
// given how long a chevron glide in flight has left: "arm" it for a new
// glide (REFLOW_MOTION); "keep" it for a move that lands no later than the
// glide does, so the chevron finishes its move while the camera finishes
// its own; "clear" it otherwise — a snap, a plain fix, or a move that
// outlasts the glide — so the chevron jumps to its spot at once.
export type MarkerTransitionStep = "arm" | "keep" | "clear";

export function markerTransitionStep(
    motion: CameraMotion | null,
    reflowRemainingMs: number,
): MarkerTransitionStep {
    if (motion === REFLOW_MOTION) return "arm";
    if (motion !== null && reflowRemainingMs > 0 && motion.durationMs <= reflowRemainingMs) {
        return "keep";
    }
    return "clear";
}

// How one placement of the Google Maps page's chevron moves the camera.
export interface SpotPlan {
    // Where to snap the camera first, with the fix under the chevron at this
    // spot, before the move below; null for none.
    snapAt: MarkerSpot | null;
    // Then move the camera, the chevron at its new spot, like this; null
    // snaps.
    motion: CameraMotion | null;
}

// The Google Maps page's refinement of followMotion for the chevron's spot
// (markerSpot in style.ts), which can also move with a push that is not a
// pure reflow — a layout change that lands with a moved fix. [shown] is where
// the chevron is on screen now, null while it is hidden or not yet placed: it
// then appears at [next] with no glide of its own. A chevron that moves
// glides with REFLOW_MOTION, the marker's CSS transition and the camera in
// lockstep; a push that would snap first lands the camera with the fix under
// the chevron where it still is, since a snap cannot carry the chevron with
// it. As after any layout reflow, a fix that arrives during the glide keeps
// the chevron gliding and moves the camera over the time the glide has left
// (followMotion), so the two still land together.
export function spotMotion(
    shown: MarkerSpot | null,
    next: MarkerSpot,
    push: CameraMotion | null,
): SpotPlan {
    const moved = shown !== null && (shown.x !== next.x || shown.y !== next.y);
    if (!moved) return { snapAt: null, motion: push };
    return { snapAt: push === null ? shown : null, motion: REFLOW_MOTION };
}

// --- Route overview ----------------------------------------------------------
// While the host offers a choice of routes, the OSM page shows them from above
// (setRouteOverview; the mode lives in follow-camera.ts): a north-up, flat
// camera fitted into the part of the map no overlay covers.

// What the overlays cover on each side of the map: fractions of its height
// (top, bottom) or width (left, right) as setRouteOverview sends them, or CSS
// px once multiplied out.
export interface OverviewInsets {
    top: number;
    right: number;
    bottom: number;
    left: number;
}

// One setRouteOverview call: the insets as fractions, and the host's
// zoom-button offset for the overview (0 at the start of a choice, +1 / −1
// per press).
export interface OverviewRequest {
    insets: OverviewInsets;
    zoomSteps: number;
}

// The largest zoom-button offset setRouteOverview accepts either way. Far
// past the zoom range's 19 levels, so a host that keeps counting presses
// beyond the limit is still answered (each press moves the camera by its
// difference, clamped); an offset beyond it is a broken payload.
export const MAX_OVERVIEW_ZOOM_STEPS = 100;

function isInsetFraction(value: unknown): value is number {
    return typeof value === "number" && Number.isFinite(value) && value >= 0 && value <= 1;
}

function isZoomSteps(value: unknown): value is number {
    return (
        typeof value === "number" &&
        Number.isInteger(value) &&
        Math.abs(value) <= MAX_OVERVIEW_ZOOM_STEPS
    );
}

// setRouteOverview's arguments, or null when an inset is not a finite number
// in [0, 1] or the zoom steps are not an integer within
// MAX_OVERVIEW_ZOOM_STEPS.
export function decodeOverviewRequest(
    top: unknown,
    right: unknown,
    bottom: unknown,
    left: unknown,
    zoomSteps: unknown,
): OverviewRequest | null {
    if (
        !isInsetFraction(top) ||
        !isInsetFraction(right) ||
        !isInsetFraction(bottom) ||
        !isInsetFraction(left) ||
        !isZoomSteps(zoomSteps)
    ) {
        return null;
    }
    return { insets: { top, right, bottom, left }, zoomSteps };
}

// MapLibre's world is this wide, in CSS px, at zoom 0: its 512 px tile.
const WORLD_SIZE_PX = 512;

// Web Mercator's latitude limit, where y would run off to infinity; MapLibre
// clamps a centre there too.
const MAX_MERCATOR_LATITUDE_DEG = 85.051129;

// The smallest free rectangle, after the margin, worth fitting the routes
// into, on either axis. Below it the routes would shrink to a few widths of
// their own casing (15 px at z17), too small to compare one with another, so
// the camera stays as it is rather than showing a stamp-sized map.
export const OVERVIEW_MIN_FREE_PX = 96;

// Clearance kept between the routes and the free rectangle's edges, on every
// side: room for the line's round caps (half the 15 px casing) and the edge
// shadow of the glass overlays, so neither end of a route touches an overlay.
export const OVERVIEW_MARGIN_PX = 32;

// The overview's zoom limits. The floor is MapLibre's own minimum; the
// ceiling is the top stop of the route line's width ramp (route.ts), so a
// short route or a single point is not shown closer than the line is drawn
// for.
export const OVERVIEW_MIN_ZOOM = 0;
export const OVERVIEW_MAX_ZOOM = 17;

// The deepest zoom the follow camera shows: mirrors MAX_MAP_ZOOM in
// DisplaySettings.kt, the bound of the host's zoom setting and buttons. The
// overview's zoom steps may take it past OVERVIEW_MAX_ZOOM up to here.
export const FOLLOW_MAX_ZOOM = 19;

// The overview's zoom moved [steps] levels from [base] (a fit's zoom, or
// the camera's), within the zoom the follow camera allows.
export function overviewStepZoom(base: number, steps: number): number {
    return Math.max(OVERVIEW_MIN_ZOOM, Math.min(FOLLOW_MAX_ZOOM, base + steps));
}

// Entering and leaving the overview, and refitting it. As long as the
// re-follow that ends an overview entered from following, so going in and
// coming out take the same time.
export const ROUTE_OVERVIEW_MOTION: CameraMotion = { durationMs: 600, easing: defaultEase };

export interface OverviewFitInput {
    // The map's size in CSS px.
    widthPx: number;
    heightPx: number;
    // What the overlays cover, in CSS px.
    insetsPx: OverviewInsets;
    marginPx: number;
    minZoom: number;
    maxZoom: number;
    // GeoJSON [lon, lat] points.
    points: readonly (readonly [number, number])[];
}

// The camera that shows the points at bearing 0 and pitch 0. The centre is
// the middle of their box; the caller eases there with the insets as the
// camera padding, which lands that centre in the middle of the free
// rectangle.
export interface OverviewFit {
    center: [number, number];
    zoom: number;
}

// Web Mercator, as fractions of the world: x from the antimeridian eastward,
// y from the north edge southward.
function mercatorX(lon: number): number {
    return (lon + 180) / 360;
}

function mercatorY(lat: number): number {
    const clamped = Math.max(-MAX_MERCATOR_LATITUDE_DEG, Math.min(MAX_MERCATOR_LATITUDE_DEG, lat));
    const phi = (clamped * Math.PI) / 180;
    return (1 - Math.log(Math.tan(Math.PI / 4 + phi / 2)) / Math.PI) / 2;
}

function latitudeOf(mercatorYValue: number): number {
    return (Math.atan(Math.sinh(Math.PI * (1 - 2 * mercatorYValue))) * 180) / Math.PI;
}

// The zoom at which a span of [span] world fractions fills [freePx]; a
// zero span (a single point, or points on one meridian or parallel) fits at
// any zoom.
function zoomToFill(freePx: number, span: number): number {
    return span > 0 ? Math.log2(freePx / (WORLD_SIZE_PX * span)) : Infinity;
}

// Fit [input.points]' bounding box into the rectangle the insets and the
// margin leave, or null when that rectangle is narrower or shorter than
// OVERVIEW_MIN_FREE_PX, or there is no point. Not MapLibre's fitBounds /
// cameraForBounds: their result depends on the padding the map already has
// and on its pitch, both of which the overview replaces. A box crossing the
// antimeridian is fitted the long way round; no route the host plans does.
export function overviewFit(input: OverviewFitInput): OverviewFit | null {
    const { insetsPx, marginPx } = input;
    const freeWidth = input.widthPx - insetsPx.left - insetsPx.right - 2 * marginPx;
    const freeHeight = input.heightPx - insetsPx.top - insetsPx.bottom - 2 * marginPx;
    if (!(freeWidth >= OVERVIEW_MIN_FREE_PX) || !(freeHeight >= OVERVIEW_MIN_FREE_PX)) return null;
    if (input.points.length === 0) return null;
    // A reduce, not Math.min(...xs): a long route has more vertices than a
    // call may take arguments.
    const box = input.points.reduce(
        (acc, [lon, lat]) => {
            const x = mercatorX(lon);
            const y = mercatorY(lat);
            return {
                minX: Math.min(acc.minX, x),
                maxX: Math.max(acc.maxX, x),
                minY: Math.min(acc.minY, y),
                maxY: Math.max(acc.maxY, y),
            };
        },
        { minX: Infinity, maxX: -Infinity, minY: Infinity, maxY: -Infinity },
    );
    const zoom = Math.min(
        zoomToFill(freeWidth, box.maxX - box.minX),
        zoomToFill(freeHeight, box.maxY - box.minY),
    );
    return {
        center: [((box.minX + box.maxX) / 2) * 360 - 180, latitudeOf((box.minY + box.maxY) / 2)],
        zoom: Math.max(input.minZoom, Math.min(input.maxZoom, zoom)),
    };
}
