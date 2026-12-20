import { describe, expect, it } from "vite-plus/test";
import {
    BEARING_SNAP_DELTA_DEG,
    cubicBezier,
    decodeOverviewRequest,
    DETACHED_ZOOM_STEP_MOTION,
    defaultEase,
    easeDurationMs,
    FOLLOW_MAX_ZOOM,
    FOLLOW_STILL_PX,
    type FollowFix,
    followMotion,
    followOrientation,
    followPushMoves,
    isPaddingOnlyReflow,
    isRealPosition,
    isStillFollowFix,
    linearEase,
    markerTransitionStep,
    MAX_EASE_MS,
    MAX_LATITUDE_DEG,
    MAX_LONGITUDE_DEG,
    MAX_OVERVIEW_ZOOM_STEPS,
    MIN_EASE_MS,
    ORIENTATION_FLIP_MOTION,
    OVERVIEW_MAX_ZOOM,
    OVERVIEW_MIN_FREE_PX,
    OVERVIEW_MIN_ZOOM,
    overviewFit,
    overviewStepZoom,
    REFLOW_MOTION,
    REFOLLOW_MOTION,
    type ReflowFix,
    shortestBearingDelta,
    smoothedBearing,
    spotMotion,
} from "./camera";

describe("easeDurationMs", () => {
    it("matches the measured inter-fix interval", () => {
        expect(easeDurationMs(250)).toBe(250);
        expect(easeDurationMs(1000)).toBe(1000);
    });

    it("clamps a burst of near-simultaneous fixes to the floor", () => {
        expect(easeDurationMs(0)).toBe(MIN_EASE_MS);
        expect(easeDurationMs(40)).toBe(MIN_EASE_MS);
    });

    it("clamps a slow provider to the ceiling", () => {
        expect(easeDurationMs(5_000)).toBe(MAX_EASE_MS);
    });
});

describe("cubicBezier", () => {
    it("is the identity for the straight curve, including where the solver bisects", () => {
        // cubic-bezier(0, 0, 1, 1) is flat at both ends in x(t), which sends
        // the solver from Newton's method to its bisection fallback there.
        const straight = cubicBezier(0, 0, 1, 1);
        for (const x of [1e-7, 1e-3, 0.1, 0.5, 0.9, 1 - 1e-3, 1 - 1e-7]) {
            expect(Math.abs(straight(x) - x)).toBeLessThan(1e-5);
        }
    });

    it("holds the endpoints outside [0, 1]", () => {
        const curve = cubicBezier(0.42, 0, 0.58, 1);
        expect(curve(-0.5)).toBe(0);
        expect(curve(0)).toBe(0);
        expect(curve(1)).toBe(1);
        expect(curve(1.5)).toBe(1);
    });
});

describe("defaultEase", () => {
    it("matches MapLibre's default easeTo curve, cubic-bezier(0.25, 0.1, 0.25, 1)", () => {
        // Reference values from maplibre-gl 6.10.0's own bezier(.25, .1, .25, 1),
        // the curve the OSM map's one-shot moves have always taken.
        expect(Math.abs(defaultEase(0.25) - 0.408510593016)).toBeLessThan(1e-6);
        expect(Math.abs(defaultEase(0.5) - 0.802403387695)).toBeLessThan(1e-6);
        expect(Math.abs(defaultEase(0.75) - 0.960459072953)).toBeLessThan(1e-6);
    });

    it("starts fast and settles gently, rising monotonically from 0 to 1", () => {
        const samples = Array.from({ length: 101 }, (_, i) => defaultEase(i / 100));
        expect(samples[0]).toBe(0);
        expect(samples[100]).toBe(1);
        expect(samples.every((v, i) => i === 0 || v >= samples[i - 1])).toBe(true);
        expect(defaultEase(0.25)).toBeGreaterThan(0.25);
    });

    it("is the curve of every one-shot camera move, for both backends", () => {
        for (const motion of [
            REFOLLOW_MOTION,
            ORIENTATION_FLIP_MOTION,
            DETACHED_ZOOM_STEP_MOTION,
        ]) {
            expect(motion.easing).toBe(defaultEase);
        }
    });
});

describe("shortestBearingDelta", () => {
    it("returns the signed shortest rotation", () => {
        expect(shortestBearingDelta(10, 30)).toBe(20);
        expect(shortestBearingDelta(30, 10)).toBe(-20);
    });

    it("crosses the 0/360 seam the short way", () => {
        expect(shortestBearingDelta(350, 10)).toBe(20);
        expect(shortestBearingDelta(10, 350)).toBe(-20);
    });

    it("treats the antipode as -180 (range [-180, 180))", () => {
        expect(shortestBearingDelta(0, 180)).toBe(-180);
    });
});

describe("smoothedBearing", () => {
    it("adopts the raw bearing when there is no previous one", () => {
        expect(smoothedBearing(null, 123)).toBe(123);
    });

    it("low-passes jitter-scale deltas toward the raw bearing", () => {
        // alpha 0.5: halfway between previous and raw.
        expect(smoothedBearing(100, 110, 0.5)).toBe(105);
    });

    it("smooths across the 0/360 seam without spinning the long way", () => {
        expect(smoothedBearing(358, 6, 0.5)).toBe(2);
        expect(smoothedBearing(6, 358, 0.5)).toBe(2);
    });

    it("passes a turn-scale delta straight through", () => {
        expect(smoothedBearing(0, BEARING_SNAP_DELTA_DEG + 10)).toBe(BEARING_SNAP_DELTA_DEG + 10);
    });

    it("normalizes the result into [0, 360)", () => {
        expect(smoothedBearing(null, 370)).toBe(10);
        expect(smoothedBearing(2, 354, 0.5)).toBe(358);
    });
});

describe("followOrientation", () => {
    it("turns a rotating map to every smoothed bearing, however small the change", () => {
        // Bearing jitter on a straight road, every step under the 4° the
        // removed Google dead band held back: the map lands on each smoothed
        // bearing and the chevron points straight up, with no residual.
        const headings = [90, 90.8, 91.3, 90.9].reduce<number[]>(
            (smoothed, raw) => [
                ...smoothed,
                smoothedBearing(smoothed.length > 0 ? smoothed[smoothed.length - 1] : null, raw),
            ],
            [],
        );
        [90, 90.4, 90.85, 90.875].forEach((expected, i) => {
            expect(headings[i]).toBeCloseTo(expected, 9);
        });
        for (const heading of headings) {
            expect(followOrientation(false, heading, true)).toEqual({
                mapBearing: heading,
                chevronTurn: 0,
            });
        }
    });

    it("pins a rotating map to north in north-up and turns the chevron instead", () => {
        expect(followOrientation(true, 137, true)).toEqual({ mapBearing: 0, chevronTurn: 137 });
    });

    it("keeps a map that cannot rotate north-up, the chevron carrying the heading", () => {
        expect(followOrientation(false, 137, false)).toEqual({ mapBearing: 0, chevronTurn: 137 });
        expect(followOrientation(true, 137, false)).toEqual({ mapBearing: 0, chevronTurn: 137 });
    });
});

describe("followMotion", () => {
    const steady = {
        firstCamera: false,
        signalGap: false,
        reflow: false,
        sinceLastFixMs: 1_000,
        reflowRemainingMs: 0,
    };

    it("snaps the first camera placement", () => {
        expect(followMotion({ ...steady, firstCamera: true })).toBeNull();
    });

    it("snaps across a signal gap, even one pushed as a reflow", () => {
        expect(followMotion({ ...steady, signalGap: true, reflow: true })).toBeNull();
    });

    it("glides a layout reflow in lockstep with the marker", () => {
        expect(followMotion({ ...steady, reflow: true })).toBe(REFLOW_MOTION);
    });

    it("glides a fix linearly over the measured inter-fix interval", () => {
        const motion = followMotion({ ...steady, sinceLastFixMs: 250 });
        expect(motion?.durationMs).toBe(easeDurationMs(250));
        expect(motion?.easing).toBe(linearEase);
    });

    it("finishes a chevron glide still in flight together with the camera", () => {
        // A fix 100 ms into a 260 ms reflow: the camera moves to it over the
        // 160 ms the chevron's transition has left, linearly like the
        // transition, so the two land together.
        const motion = followMotion({ ...steady, sinceLastFixMs: 100, reflowRemainingMs: 160 });
        expect(motion?.durationMs).toBe(160);
        expect(motion?.easing).toBe(REFLOW_MOTION.easing);
    });

    it("still snaps across a signal gap and starts a new reflow afresh during a chevron glide", () => {
        expect(followMotion({ ...steady, signalGap: true, reflowRemainingMs: 160 })).toBeNull();
        expect(followMotion({ ...steady, reflow: true, reflowRemainingMs: 160 })).toBe(
            REFLOW_MOTION,
        );
    });
});

describe("followPushMoves", () => {
    const camera = {
        center: [139.767, 35.681],
        bearing: 90,
        zoom: 16,
        pitch: 55,
        padding: { top: 0, bottom: 120, left: 0, right: 365 },
    };
    const same = structuredClone(camera);

    it("keeps a move in flight toward the same camera", () => {
        expect(followPushMoves(camera, true, same)).toBe(false);
    });

    it("moves when any value differs, however little", () => {
        const nudged = { ...same, padding: { ...same.padding, right: 365.0001 } };
        expect(followPushMoves(camera, true, nudged)).toBe(true);
        expect(followPushMoves(camera, true, { ...same, center: [139.767, 35.6810001] })).toBe(
            true,
        );
    });

    it("moves when no follow move is in flight", () => {
        expect(followPushMoves(camera, false, same)).toBe(true);
        expect(followPushMoves(null, true, same)).toBe(true);
    });
});

describe("markerTransitionStep", () => {
    it("arms the chevron's transition for a new chevron glide", () => {
        expect(markerTransitionStep(REFLOW_MOTION, 0)).toBe("arm");
        expect(markerTransitionStep(REFLOW_MOTION, 120)).toBe("arm");
    });

    it("keeps it armed for a camera move that lands with the glide in flight", () => {
        expect(markerTransitionStep({ durationMs: 120, easing: linearEase }, 120)).toBe("keep");
    });

    it("clears it for a snap, a plain fix, and a move that outlasts the glide", () => {
        expect(markerTransitionStep(null, 120)).toBe("clear");
        expect(markerTransitionStep({ durationMs: 250, easing: linearEase }, 0)).toBe("clear");
        expect(markerTransitionStep(ORIENTATION_FLIP_MOTION, 120)).toBe("clear");
    });
});

describe("spotMotion", () => {
    const offset = { x: -0.214, y: 0.224 };
    const centred = { x: 0, y: 0.224 };
    const fix = followMotion({
        firstCamera: false,
        signalGap: false,
        reflow: false,
        sinceLastFixMs: 1_000,
        reflowRemainingMs: 0,
    });

    it("places a chevron that is not on screen yet without a glide of its own", () => {
        expect(spotMotion(null, centred, null)).toEqual({ snapAt: null, motion: null });
        expect(spotMotion(null, centred, REFOLLOW_MOTION)).toEqual({
            snapAt: null,
            motion: REFOLLOW_MOTION,
        });
    });

    it("keeps the push's motion while the chevron stays where it is", () => {
        expect(spotMotion(centred, { ...centred }, fix)).toEqual({ snapAt: null, motion: fix });
        expect(spotMotion(centred, { ...centred }, null)).toEqual({ snapAt: null, motion: null });
    });

    it("glides a chevron that moves with the reflow motion, the camera in lockstep", () => {
        expect(spotMotion(offset, centred, fix)).toEqual({ snapAt: null, motion: REFLOW_MOTION });
        expect(spotMotion(centred, offset, ORIENTATION_FLIP_MOTION)).toEqual({
            snapAt: null,
            motion: REFLOW_MOTION,
        });
    });

    it("lands a snap under the chevron where it is, then glides the chevron to its new spot", () => {
        // A snap (a signal gap, the rendering-mode resolve) cannot carry the
        // chevron: it would jump. The camera snaps with the fix under the
        // chevron's current spot and the two then glide together.
        expect(spotMotion(offset, centred, null)).toEqual({
            snapAt: offset,
            motion: REFLOW_MOTION,
        });
    });
});

describe("isPaddingOnlyReflow", () => {
    const fix: ReflowFix = {
        lon: 139.767,
        lat: 35.681,
        markerPos: 70,
        bottomSafe: 0.1,
        rightSafe: 0.4,
        leftSafe: 0,
    };

    it("is false with no previous push", () => {
        expect(isPaddingOnlyReflow(null, fix)).toBe(false);
    });

    it("is false when neither the center nor the padding changed", () => {
        expect(isPaddingOnlyReflow(fix, { ...fix })).toBe(false);
    });

    it("is true when the center holds but a safe fraction changed (a layout change)", () => {
        expect(isPaddingOnlyReflow(fix, { ...fix, rightSafe: 0, leftSafe: 0 })).toBe(true);
    });

    it("is true when only markerPos changed", () => {
        expect(isPaddingOnlyReflow(fix, { ...fix, markerPos: 40 })).toBe(true);
    });

    it("is false when the center moved (a genuine GPS fix), even alongside a padding change", () => {
        expect(
            isPaddingOnlyReflow(fix, {
                ...fix,
                lon: fix.lon + 0.001,
                rightSafe: 0,
                leftSafe: 0,
            }),
        ).toBe(false);
    });

    it("tolerates float round-trip noise in the center without flagging a fix", () => {
        expect(
            isPaddingOnlyReflow(fix, {
                ...fix,
                lat: fix.lat + 1e-9,
                bottomSafe: 0,
            }),
        ).toBe(true);
    });
});

describe("isRealPosition", () => {
    it("accepts a coordinate on the globe", () => {
        expect(isRealPosition(35.658, 139.7016)).toBe(true);
        expect(isRealPosition(0, 0)).toBe(true);
        expect(isRealPosition(-MAX_LATITUDE_DEG, MAX_LONGITUDE_DEG)).toBe(true);
    });

    it("rejects a non-finite coordinate", () => {
        expect(isRealPosition(Number.NaN, 139.7016)).toBe(false);
        expect(isRealPosition(35.658, Number.POSITIVE_INFINITY)).toBe(false);
    });

    it("rejects a coordinate off the globe", () => {
        expect(isRealPosition(MAX_LATITUDE_DEG + 1, 0)).toBe(false);
        expect(isRealPosition(0, -MAX_LONGITUDE_DEG - 1)).toBe(false);
    });
});

describe("decodeOverviewRequest", () => {
    it("keeps four fractions, the bounds included, and the zoom steps", () => {
        expect(decodeOverviewRequest(0, 0.428, 1, 0.1, -2)).toEqual({
            insets: { top: 0, right: 0.428, bottom: 1, left: 0.1 },
            zoomSteps: -2,
        });
        expect(decodeOverviewRequest(0, 0, 0, 0, MAX_OVERVIEW_ZOOM_STEPS)?.zoomSteps).toBe(
            MAX_OVERVIEW_ZOOM_STEPS,
        );
    });

    it("rejects an inset that is not a finite fraction", () => {
        for (const bad of [Number.NaN, Number.POSITIVE_INFINITY, -0.1, 1.01, "0.2", null]) {
            expect(decodeOverviewRequest(0, 0, 0, bad, 0)).toBeNull();
            expect(decodeOverviewRequest(bad, 0, 0, 0, 0)).toBeNull();
        }
    });

    it("rejects zoom steps that are not a whole number of presses in range", () => {
        for (const bad of [
            Number.NaN,
            0.5,
            MAX_OVERVIEW_ZOOM_STEPS + 1,
            -MAX_OVERVIEW_ZOOM_STEPS - 1,
            "1",
            undefined,
        ]) {
            expect(decodeOverviewRequest(0, 0, 0, 0, bad)).toBeNull();
        }
    });
});

describe("overviewStepZoom", () => {
    it("moves the zoom by the steps, past the overview's maximum up to the follow's", () => {
        expect(overviewStepZoom(11, -1)).toBe(10);
        expect(overviewStepZoom(OVERVIEW_MAX_ZOOM, 1)).toBe(OVERVIEW_MAX_ZOOM + 1);
        expect(overviewStepZoom(OVERVIEW_MAX_ZOOM, 10)).toBe(FOLLOW_MAX_ZOOM);
        expect(overviewStepZoom(1.5, -3)).toBe(OVERVIEW_MIN_ZOOM);
    });
});

describe("overviewFit", () => {
    const NO_INSETS = { top: 0, right: 0, bottom: 0, left: 0 };
    const fit = (
        widthPx: number,
        heightPx: number,
        points: [number, number][],
        insetsPx = NO_INSETS,
        marginPx = 0,
    ) =>
        overviewFit({
            widthPx,
            heightPx,
            insetsPx,
            marginPx,
            minZoom: OVERVIEW_MIN_ZOOM,
            maxZoom: OVERVIEW_MAX_ZOOM,
            points,
        });
    // 45° W to 45° E on the equator spans a quarter of the world's width,
    // which is 512 px at zoom 0: 128 px. 1024 px wide fits it at zoom
    // log2(1024 / 128) = 3, centred on (0, 0).
    const WIDE: [number, number][] = [
        [-45, 0],
        [45, 0],
    ];
    // Mercator y runs 0 (north edge) to 1 (south edge), with
    // lat = atan(sinh(π(1 − 2y))). The equator is y = 0.5; y = 0.25 is
    // atan(sinh(π/2)) ≈ 66.5133° N, so the box spans a quarter of the
    // world's height and its middle, y = 0.375, is atan(sinh(π/4)) ≈ 40.9799° N.
    const NORTH_LAT = (Math.atan(Math.sinh(Math.PI / 2)) * 180) / Math.PI;
    const MIDDLE_LAT = (Math.atan(Math.sinh(Math.PI / 4)) * 180) / Math.PI;
    const TALL: [number, number][] = [
        [0, 0],
        [0, NORTH_LAT],
    ];

    it("fits a wide box to the width", () => {
        const result = fit(1024, 600, WIDE);
        expect(result?.center[0]).toBeCloseTo(0, 9);
        expect(result?.center[1]).toBeCloseTo(0, 9);
        expect(result?.zoom).toBeCloseTo(3, 9);
    });

    it("fits a tall box to the height, centred on its Mercator middle", () => {
        const result = fit(600, 1024, TALL);
        expect(result?.center[0]).toBeCloseTo(0, 9);
        expect(result?.center[1]).toBeCloseTo(MIDDLE_LAT, 9);
        expect(result?.zoom).toBeCloseTo(3, 9);
    });

    it("fits into what the side insets leave, and leaves the centre to the padding", () => {
        // 512 px left on either split: zoom log2(512 / 128) = 2. The centre
        // stays the box's middle: the caller's camera padding lands it in
        // the middle of the free rectangle.
        for (const insets of [
            { ...NO_INSETS, left: 512 },
            { ...NO_INSETS, right: 512 },
            { ...NO_INSETS, left: 256, right: 256 },
        ]) {
            const result = fit(1024, 600, WIDE, insets);
            expect(result?.center[0]).toBeCloseTo(0, 9);
            expect(result?.center[1]).toBeCloseTo(0, 9);
            expect(result?.zoom).toBeCloseTo(2, 9);
        }
    });

    it("fits into what the top and bottom insets leave", () => {
        for (const insets of [
            { ...NO_INSETS, top: 512 },
            { ...NO_INSETS, bottom: 512 },
        ]) {
            const result = fit(600, 1024, TALL, insets);
            expect(result?.center[1]).toBeCloseTo(MIDDLE_LAT, 9);
            expect(result?.zoom).toBeCloseTo(2, 9);
        }
    });

    it("keeps the margin clear on both sides", () => {
        // 1024 − 2 × 128 = 768 px: zoom log2(768 / 128) = log2(6) ≈ 2.585.
        expect(fit(1024, 600, WIDE, NO_INSETS, 128)?.zoom).toBeCloseTo(2.584962500721156, 9);
    });

    it("shows a single point at the maximum zoom", () => {
        expect(fit(853, 512, [[139.767, 35.681]])).toEqual({
            center: [expect.closeTo(139.767, 9), expect.closeTo(35.681, 9)],
            zoom: OVERVIEW_MAX_ZOOM,
        });
    });

    it("clamps a short box to the maximum zoom and the whole world to the minimum", () => {
        const short = fit(853, 512, [
            [139.767, 35.681],
            [139.767001, 35.681],
        ]);
        expect(short?.zoom).toBe(OVERVIEW_MAX_ZOOM);
        // 360° in 400 px would need zoom log2(400 / 512) < 0.
        const world = fit(400, 400, [
            [-180, 0],
            [180, 0],
        ]);
        expect(world?.zoom).toBe(OVERVIEW_MIN_ZOOM);
    });

    it("refuses a free rectangle below the minimum on either axis", () => {
        // One px short of the minimum, then exactly the minimum.
        expect(
            fit(1024, 600, WIDE, { ...NO_INSETS, left: 1024 - (OVERVIEW_MIN_FREE_PX - 1) }),
        ).toBeNull();
        expect(
            fit(1024, 600, WIDE, { ...NO_INSETS, left: 1024 - OVERVIEW_MIN_FREE_PX }),
        ).not.toBeNull();
        // The margin counts against the free size.
        expect(
            fit(1024, 600, WIDE, { ...NO_INSETS, top: 600 - OVERVIEW_MIN_FREE_PX }, 1),
        ).toBeNull();
        // A map not laid out yet has no free rectangle at all.
        expect(fit(0, 0, WIDE)).toBeNull();
    });

    it("has nothing to fit without a point", () => {
        expect(fit(1024, 600, [])).toBeNull();
    });
});

describe("isStillFollowFix", () => {
    const base: FollowFix = {
        lon: 139.767,
        lat: 35.681,
        heading: 0,
        zoom: 16,
        tilt: 55,
        markerPos: 70,
        bottomSafe: 0.1,
        rightSafe: 0.428,
        leftSafe: 0,
    };
    // Metres per screen pixel at the base fix (512-px tiles), and the latitude
    // shift for a distance in metres.
    const metresPerPx =
        (40_075_016.686 * Math.cos((base.lat * Math.PI) / 180)) / (512 * 2 ** base.zoom);
    const degLatPerMetre = 360 / 40_075_016.686;

    it("is false without an aimed fix", () => {
        expect(isStillFollowFix(null, base)).toBe(false);
    });

    it("treats the same fix as still", () => {
        expect(isStillFollowFix(base, { ...base })).toBe(true);
    });

    it("treats GPS noise under the pixel threshold as still", () => {
        const shift = metresPerPx * FOLLOW_STILL_PX * 0.5 * degLatPerMetre;
        expect(isStillFollowFix(base, { ...base, lat: base.lat + shift })).toBe(true);
    });

    it("applies a move past the pixel threshold", () => {
        const shift = metresPerPx * FOLLOW_STILL_PX * 2 * degLatPerMetre;
        expect(isStillFollowFix(base, { ...base, lat: base.lat + shift })).toBe(false);
    });

    it("applies a turn, and measures it across north", () => {
        expect(isStillFollowFix(base, { ...base, heading: 2 })).toBe(false);
        expect(isStillFollowFix({ ...base, heading: 359.9 }, { ...base, heading: 0.1 })).toBe(true);
    });

    it("applies zoom, tilt and padding changes", () => {
        expect(isStillFollowFix(base, { ...base, zoom: 17 })).toBe(false);
        expect(isStillFollowFix(base, { ...base, tilt: 0 })).toBe(false);
        expect(isStillFollowFix(base, { ...base, rightSafe: 0 })).toBe(false);
    });
});
