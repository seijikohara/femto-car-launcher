import { describe, expect, it } from "vite-plus/test";
import type { LensCalibration, LensEffect } from "./lens";
import { createLensBlend } from "./lens-blend";

// A chevron 200 px right of the centre line, level with the centre, on a map
// tilted 30° (sin 30° = 1/2). At that spot every lens's ground offset has no
// forward part, so each correction below follows by hand from lens.ts:
// yaw = atan(200 · 1/2 / focal), x = 200 · distance / focal, y = 0.
const OFFSET_X = 200;
const OFFSET_Y = 0;
const TILT = 30;

// atan(100 / 100) = 45°, x = 200 · 300 / 100 = 600.
const LENS_A: LensCalibration = { focalPx: 100, distancePx: 300 };
// atan(100 / (100·√3)) = 30°, x = 200 · 200·√3 / (100·√3) = 400.
const LENS_B: LensCalibration = { focalPx: 100 * Math.sqrt(3), distancePx: 200 * Math.sqrt(3) };

// No lens: no yaw and the flat offset, the chevron's own px offset.
const FLAT: LensEffect = { yawDeg: 0, x: 200, y: 0 };
const EFFECT_A: LensEffect = { yawDeg: 45, x: 600, y: 0 };
const EFFECT_B: LensEffect = { yawDeg: 30, x: 400, y: 0 };

function expectEffect(actual: LensEffect, expected: LensEffect): void {
    expect(actual.yawDeg).toBeCloseTo(expected.yawDeg, 9);
    expect(actual.x).toBeCloseTo(expected.x, 9);
    expect(actual.y).toBeCloseTo(expected.y, 9);
}

function effectAt(blend: ReturnType<typeof createLensBlend>, gen: number): LensEffect {
    return blend.effectAt(gen, OFFSET_X, OFFSET_Y, TILT);
}

describe("createLensBlend", () => {
    it("starts with no lens at generation 0", () => {
        const blend = createLensBlend();
        expect(blend.newest()).toBeNull();
        expect(blend.targetGen()).toBe(0);
        expectEffect(effectAt(blend, 0), FLAT);
    });

    it("blends from the start through the middle to the newest lens", () => {
        const blend = createLensBlend();
        blend.blendTo(LENS_A, false, 0);
        expect(blend.newest()).toBe(LENS_A);
        expect(blend.targetGen()).toBe(1);
        expectEffect(effectAt(blend, 0), FLAT);
        expectEffect(effectAt(blend, 0.5), { yawDeg: 22.5, x: 400, y: 0 });
        expectEffect(effectAt(blend, 1), EFFECT_A);
        // Past the newest generation the newest lens holds.
        expectEffect(effectAt(blend, 1.5), EFFECT_A);
    });

    it("blends a target that arrives mid-blend from the correction last sent", () => {
        const blend = createLensBlend();
        blend.blendTo(LENS_A, false, 0);
        // The map shows generation 0.5 and was last sent this correction.
        blend.recordSent({ yawDeg: 20, x: 300, y: 10 });
        blend.blendTo(LENS_B, false, 0.5);
        // floor(max(0.5, 1)) + 1.
        expect(blend.targetGen()).toBe(2);
        expectEffect(effectAt(blend, 0.5), { yawDeg: 20, x: 300, y: 10 });
        // Half way from 0.5 to 2, never through lens A's 45° and 600 px.
        expectEffect(effectAt(blend, 1.25), { yawDeg: 25, x: 350, y: 5 });
        expectEffect(effectAt(blend, 2), EFFECT_B);
    });

    it("freezes the last of the two sends a move makes", () => {
        const blend = createLensBlend();
        blend.blendTo(LENS_A, false, 0);
        // The move's own send, then the clamp re-centre's.
        blend.recordSent({ yawDeg: 10, x: 250, y: 0 });
        blend.recordSent({ yawDeg: 12, x: 260, y: 4 });
        blend.blendTo(LENS_B, false, 0.5);
        expectEffect(effectAt(blend, 0.5), { yawDeg: 12, x: 260, y: 4 });
    });

    it("keeps the frozen start when a send follows the new target", () => {
        const blend = createLensBlend();
        blend.blendTo(LENS_A, false, 0);
        blend.recordSent({ yawDeg: 20, x: 300, y: 10 });
        blend.blendTo(LENS_B, false, 0.5);
        blend.recordSent({ yawDeg: 99, x: 999, y: 99 });
        expectEffect(effectAt(blend, 0.5), { yawDeg: 20, x: 300, y: 10 });
        expectEffect(effectAt(blend, 1.25), { yawDeg: 25, x: 350, y: 5 });
    });

    it("blends from the newest lens once the map has reached it", () => {
        const blend = createLensBlend();
        blend.blendTo(LENS_A, false, 0);
        // The map has reached lens A, so this send is not the start.
        blend.recordSent({ yawDeg: 0, x: 0, y: 0 });
        blend.blendTo(LENS_B, false, 1);
        expect(blend.targetGen()).toBe(2);
        expectEffect(effectAt(blend, 1), EFFECT_A);
        expectEffect(effectAt(blend, 1.5), { yawDeg: 37.5, x: 500, y: 0 });
        expectEffect(effectAt(blend, 2), EFFECT_B);
    });

    it("keeps the start when the map has not left it", () => {
        const blend = createLensBlend();
        blend.blendTo(LENS_A, false, 0);
        blend.recordSent({ yawDeg: 20, x: 300, y: 10 });
        // A detached map still shows generation 0: the blend runs from the
        // flat start to lens B, skipping lens A.
        blend.blendTo(LENS_B, false, 0);
        expect(blend.targetGen()).toBe(2);
        expectEffect(effectAt(blend, 0), FLAT);
        expectEffect(effectAt(blend, 1), { yawDeg: 15, x: 300, y: 0 });
        expectEffect(effectAt(blend, 2), EFFECT_B);
    });

    it("after a resize blends only the yaw and takes the new offset at once", () => {
        const blend = createLensBlend();
        blend.blendTo(LENS_A, false, 0);
        // Unlike lens A's own correction (45°, 600 px), so the start shows
        // which of the two the blend took.
        blend.recordSent({ yawDeg: 40, x: 550, y: 0 });
        // Reached, yet a resize starts from the correction last sent.
        blend.blendTo(LENS_B, true, 1);
        expectEffect(effectAt(blend, 1), { yawDeg: 40, x: 400, y: 0 });
        // Half way from 40° to 30°; the offset is lens B's at once.
        expectEffect(effectAt(blend, 1.5), { yawDeg: 35, x: 400, y: 0 });
        expectEffect(effectAt(blend, 2), EFFECT_B);
    });

    it("replaces the newest lens in place, keeping its generation", () => {
        const blend = createLensBlend();
        blend.blendTo(LENS_A, false, 0);
        blend.replaceNewest(LENS_B);
        expect(blend.newest()).toBe(LENS_B);
        expect(blend.targetGen()).toBe(1);
        expectEffect(effectAt(blend, 0.5), { yawDeg: 15, x: 300, y: 0 });
        expectEffect(effectAt(blend, 1), EFFECT_B);
    });
});
