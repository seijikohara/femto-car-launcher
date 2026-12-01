// The cross-fade of an OSM style swap, created by osm.ts's init: the capture
// of the outgoing style's last frame, the deferred setStyle (through the
// applyStyle it is handed) and the fade on the swapped-in style's first
// loaded render.
import type { MapLibreMap } from "maplibre-gl";
import type { PageReporter } from "../bridge";
import { errorMessage } from "../bridge";

// Cross-fade timing for a style swap — see applyStyleWithFade.
const STYLE_FADE_MS = 500;
const STYLE_FADE_MAX_WAIT_MS = 4000;

// The part of the MapLibre map the cross-fade drives.
export type StyleFadeMap = Pick<
    MapLibreMap,
    "isStyleLoaded" | "once" | "on" | "off" | "getCanvas" | "triggerRepaint"
>;

// Returns applyStyleWithFade, which applies a style through applyStyle; the
// swap generation lives here, so only the swaps share it.
export function createStyleFade(
    liveMap: StyleFadeMap,
    log: PageReporter["log"],
    applyStyle: () => void,
): () => void {
    // The swap generation in a const holder (let/var are banned — see the
    // lint block in vite.config.ts and no-let.js).
    const state = { styleFadeGen: 0 };

    // Cross-fade a style swap: capture the outgoing style's last frame
    // from the GL canvas, pin it over the map, apply the new style, then
    // fade the capture out once the new style has loaded and presented a
    // frame. A timeout guard fades anyway so a style that never loads
    // (offline) cannot pin the stale capture; the generation counter lets
    // a rapid second swap cancel the first swap's pending callbacks.
    function applyStyleWithFade(): void {
        // Nothing rendered yet (initial load): swap without a fade.
        if (!liveMap.isStyleLoaded()) {
            applyStyle();
            return;
        }
        state.styleFadeGen += 1;
        const gen = state.styleFadeGen;
        const el = document.getElementById("style-fade");
        const img = el?.querySelector("img");
        if (!el || !(img instanceof HTMLImageElement)) {
            // #style-fade and its <img> are committed in index.html; a
            // missing node is a build error, not a runtime state. This
            // function has no surrounding try, so skip the cross-fade
            // (apply directly) rather than throw.
            log("style-fade nodes missing; applying style without fade");
            applyStyle();
            return;
        }
        // The GL buffer is only valid synchronously inside a render
        // event, so the capture happens there (no preserveDrawingBuffer
        // cost) — but the style swap itself is deferred OUT of the render
        // loop: a setStyle issued mid-render leaves the presented frame
        // stale on a static camera, so the new scheme only appeared as
        // the camera moved.
        liveMap.once("render", () => {
            if (gen !== state.styleFadeGen) return;
            try {
                img.src = liveMap.getCanvas().toDataURL("image/jpeg", 0.85);
                el.style.transition = "none";
                el.style.opacity = "1";
                el.style.display = "block";
            } catch (e) {
                log(`style-fade capture failed: ${errorMessage(e)}`);
            }
            setTimeout(() => {
                if (gen !== state.styleFadeGen) return;
                applyStyle();
                const fade = { done: false };
                const fadeOut = (): void => {
                    if (fade.done || gen !== state.styleFadeGen) return;
                    fade.done = true;
                    // Detach here too: the MAX_WAIT timeout path reaches
                    // fadeOut without going through `check`, so the
                    // render listener would otherwise leak for the page
                    // lifetime when a style never loads (offline).
                    liveMap.off("render", check);
                    el.style.transition = `opacity ${STYLE_FADE_MS}ms ease`;
                    el.style.opacity = "0";
                    setTimeout(() => {
                        if (gen === state.styleFadeGen) el.style.display = "none";
                    }, STYLE_FADE_MS + 100);
                };
                // Fade once the swapped-in style has loaded and a frame
                // with it has been rendered (the same readiness signal the
                // host uses); "idle" would be nicer but never fires while
                // the GPS camera keeps easing.
                const check = (): void => {
                    // Superseded swap, or the new style has presented a
                    // frame: fadeOut() runs the off("render", check)
                    // teardown in both cases.
                    if (gen !== state.styleFadeGen || liveMap.isStyleLoaded()) fadeOut();
                };
                liveMap.on("render", check);
                setTimeout(fadeOut, STYLE_FADE_MAX_WAIT_MS);
                liveMap.triggerRepaint();
            }, 0);
        });
        liveMap.triggerRepaint();
    }

    return applyStyleWithFade;
}
