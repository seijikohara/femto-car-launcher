// The Google page's lens correction between exactly two endpoints: the pure
// state and arithmetic of the blend that glides a new measurement of the
// tilted vector map's perspective (lens.ts) in (backends/googlemaps.ts owns
// the measuring, the generation the map shows, and the camera moves).
import { type LensCalibration, type LensEffect, lensEffect, mixLensEffect } from "./lens";

export interface LensBlend {
    // The correction at lens generation [gen] for a chevron at screen offset
    // ([offsetX], [offsetY]) px at [tilt].
    effectAt: (gen: number, offsetX: number, offsetY: number, tilt: number) => LensEffect;
    // The newest lens: null while none exists or the last one was
    // implausible.
    newest: () => LensCalibration | null;
    // The newest lens's generation, which every placement glides to.
    targetGen: () => number;
    // Replace the newest lens in place, keeping its generation: a
    // re-measurement that changes nothing visible (lensMoved).
    replaceNewest: (next: LensCalibration | null) => void;
    // Make [next] the newest lens at a new generation, with the blend
    // starting from what the map shows at generation [shownGen].
    blendTo: (next: LensCalibration | null, resized: boolean, shownGen: number) => void;
    // Record the lens correction the page last sent to the map.
    recordSent: (effect: LensEffect) => void;
}

export function createLensBlend(): LensBlend {
    // Mutable blend state in one const holder (let/var are banned — see the
    // lint block in vite.config.ts and no-let.js).
    const state = {
        // The lens correction, between exactly two endpoints (see
        // effectAt). [lensTo] is the newest measurement of the tilted
        // vector map's perspective (lens.ts) — null while none exists or the
        // last one was implausible: no yaw and the flat offset — at
        // generation [lensTo.gen], which every placement glides to.
        // [lensFrom] is the correction the map showed when that measurement
        // arrived, at generation [lensFrom.gen]: the previous measurement's
        // lens when the map had reached it, else the correction moveCam last
        // sent, frozen. A pose's lensGen between the two blends them
        // (camera-glide.ts), so a new measurement glides in instead of
        // turning the map in one frame, and straight from what the map
        // shows: never through an older measurement in between. A
        // generation is a counter, not a lens: a re-measurement that changes
        // nothing visible replaces lensTo's lens in place, so even
        // generation 0 can hold a measured lens.
        // [lensTo.resized]: measured at another viewport size than the
        // correction the blend starts from (see effectAt).
        lensTo: { gen: 0, lens: null as LensCalibration | null, resized: false },
        lensFrom: {
            gen: 0,
            lens: null as LensCalibration | null,
            frozen: null as LensEffect | null,
        },
        // The lens correction moveCam last sent: what lensFrom freezes when a
        // measurement arrives in the middle of a blend.
        lensSent: { yawDeg: 0, x: 0, y: 0 },
    };

    return {
        // The correction at lens generation [gen] (see state.lensTo): the newest
        // lens's at or above lensTo.gen, lensFrom's at or below lensFrom.gen,
        // and an even blend of the two in between.
        effectAt(gen, offsetX, offsetY, tilt) {
            const { lensFrom: from, lensTo: to } = state;
            const target = lensEffect(to.lens, offsetX, offsetY, tilt);
            if (gen >= to.gen) return target;
            const start = from.frozen ?? lensEffect(from.lens, offsetX, offsetY, tilt);
            const mixed = mixLensEffect(start, target, (gen - from.gen) / (to.gen - from.gen));
            // After a resize the old correction describes a camera the map no
            // longer has: the anchor offset takes the new lens at once, so the
            // fix stays under the chevron, and only the yaw (the road's lean)
            // blends.
            return to.resized ? { ...mixed, x: target.x, y: target.y } : mixed;
        },
        newest: () => state.lensTo.lens,
        targetGen: () => state.lensTo.gen,
        replaceNewest(next) {
            state.lensTo.lens = next;
        },
        blendTo(next, resized, shown) {
            // What the map shows becomes the blend's start: the correction last
            // sent, frozen, after a resize (the old lens would give another yaw
            // at the chevron's new px spot) or mid-blend; else the newest lens
            // when the map has reached it, or the start itself when the map has
            // not left it (a detached map is not re-placed).
            if (resized || (shown < state.lensTo.gen && shown > state.lensFrom.gen)) {
                state.lensFrom = { gen: shown, lens: null, frozen: state.lensSent };
            } else if (shown >= state.lensTo.gen) {
                state.lensFrom = { gen: shown, lens: state.lensTo.lens, frozen: null };
            }
            state.lensTo = {
                gen: Math.floor(Math.max(shown, state.lensTo.gen)) + 1,
                lens: next,
                resized,
            };
        },
        recordSent(effect) {
            state.lensSent = effect;
        },
    };
}
