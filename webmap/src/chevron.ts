// Self-location chevron helpers shared by every backend module. The chevron
// is a fixed-on-screen DOM overlay (#self-marker in index.html): the camera
// brings the location to the chevron's spot, so the chevron stays put and the
// map slides / rotates beneath it (car-nav style) instead of a geo-anchored
// marker sliding to catch the eased camera. While the camera is detached
// (free pan) the OSM backend swaps to a geo-anchored clone built from
// the same element, so colour, ripple, and stale-greying stay identical.
import { LOCATION_STALE_THRESHOLD_MS } from "./camera";
import type { MarkerSpot } from "./style";

export interface ChevronHandles {
    el: HTMLElement;
    path: SVGPathElement | null;
}

export function chevronHandles(): ChevronHandles {
    // #self-marker is committed in index.html; a missing node is a build
    // error, not a runtime state.
    const el = document.getElementById("self-marker");
    if (el === null) throw new Error("#self-marker is missing from index.html");
    return { el, path: el.querySelector("path") };
}

// The colour last written to each chevron (see setChevronColor).
const writtenChevronColors = new WeakMap<HTMLElement, string>();

// A fresh fix re-colours the chevron (Material primary from the host) and
// feeds the ripple the same colour via the CSS variable. The host sends the
// colour with every fix, and it rarely changes, so the arrow's fill and the
// variable are written only when it does — compared against the colour last
// written here, as setChevronStyle does; so every write of the chevron's
// fill and --marker-color goes through here.
export function setChevronColor(chevron: ChevronHandles, color: string): void {
    if (!color || writtenChevronColors.get(chevron.el) === color) return;
    writtenChevronColors.set(chevron.el, color);
    chevron.path?.setAttribute("fill", color);
    chevron.el.style.setProperty("--marker-color", color);
}

// The chevron's inline style properties the follow machines write.
export type ChevronStyleProperty = "left" | "top" | "transform" | "display" | "transition";

// What the style writers below need of an element: those inline style
// properties and nothing else, so the reflow-transition tests can drive them
// with a plain object.
export interface ChevronStyleTarget {
    style: Pick<CSSStyleDeclaration, ChevronStyleProperty>;
}

// The value last written to each of them, per element.
const writtenChevronStyles = new WeakMap<
    ChevronStyleTarget,
    Partial<Record<ChevronStyleProperty, string>>
>();

// Write one of the chevron's inline style properties, only when it changes:
// both follow machines re-place, re-orient and re-show the chevron on every
// fix, and a fix that leaves it where it is must not dirty its style each
// time. Compared against the value last written here rather than read back,
// since the browser may serialise a written value differently; so every
// write of these properties on the chevron goes through here.
export function setChevronStyle(
    el: ChevronStyleTarget,
    property: ChevronStyleProperty,
    value: string,
): void {
    const written = writtenChevronStyles.get(el) ?? {};
    if (written[property] === value) return;
    written[property] = value;
    writtenChevronStyles.set(el, written);
    el.style[property] = value;
}

// Place the chevron at [spot] (markerSpot: fractions of the map from its
// centre) as its left/top percentages: the one conversion both backends'
// cameras rely on to land the fix under the chevron.
export function setChevronSpot(el: ChevronStyleTarget, spot: MarkerSpot): void {
    setChevronStyle(el, "left", `${(0.5 + spot.x) * 100}%`);
    setChevronStyle(el, "top", `${(0.5 + spot.y) * 100}%`);
}

// Orient the chevron. turnDeg rotates it to the travel bearing (north-up
// mode, and always on a Google raster map); perspective lays it onto the
// tilted ground plane (the GL backends and the Google vector map — a raster
// map has no tilt plane).
export function setChevronTransform(
    el: ChevronStyleTarget,
    tiltDeg: number,
    turnDeg: number,
    perspective: boolean,
): void {
    setChevronStyle(
        el,
        "transform",
        perspective
            ? `translate(-50%, -50%) perspective(600px) rotateX(${tiltDeg}deg) rotateZ(${turnDeg}deg)`
            : `translate(-50%, -50%) rotateZ(${turnDeg}deg)`,
    );
}

// Build the geo-anchored clone element from the live chevron node, so the
// copy has identical structure (ripple span + SVG) without parsing HTML
// strings. The screen-pinning rules live on the #self-marker id; the clone
// keeps only the shared .self-marker class (placement is the map library's).
export function geoMarkerElement(chevron: ChevronHandles): HTMLElement {
    const el = chevron.el.cloneNode(true);
    // cloneNode is declared to return a Node; a deep clone of an HTMLElement
    // always is one, and the check lets the compiler see that.
    if (!(el instanceof HTMLElement)) throw new Error("the chevron clone is not an HTMLElement");
    // Strip the id: only one #self-marker may exist in the document.
    el.removeAttribute("id");
    el.style.width = "36px";
    el.style.height = "36px";
    el.style.position = "";
    el.style.left = "";
    el.style.top = "";
    el.style.display = "";
    return el;
}

// Grey the chevron and stop its ripple once fixes stop arriving (signal lost
// in a tunnel): the host pushes a fix per update and goes quiet on loss, so
// the page itself ages the last push. The .stale CSS class greyscales the
// chevron and hides the ripple; the next fix clears it. [lastFixMs] reads the
// backend's fix clock; [staleAlso] lets the OSM backend mirror the
// state onto the geo-anchored clone shown while detached.
export function startStaleTicker(
    chevron: ChevronHandles,
    lastFixMs: () => number,
    staleAlso?: () => HTMLElement | null,
): void {
    setInterval(() => {
        const stale = lastFixMs() > 0 && Date.now() - lastFixMs() > LOCATION_STALE_THRESHOLD_MS;
        chevron.el.classList.toggle("stale", stale);
        staleAlso?.()?.classList.toggle("stale", stale);
    }, 1_000);
}
