// The long press on the OSM map, installed by osm.ts's init: the touch
// listeners that feed the recognizer (long-press.ts) and the map gestures
// that cancel it.
import type { MapLibreMap } from "maplibre-gl";
import type { PageReporter } from "../bridge";
import { createLongPressRecognizer, longPressDetail, touchPoints } from "../long-press";

// The part of the MapLibre map the long press listens to.
export type LongPressMap = Pick<MapLibreMap, "getCanvasContainer" | "unproject" | "on">;

export function installLongPress(liveMap: LongPressMap, report: PageReporter["report"]): void {
    // A touch held still picks a point as a destination (long-press.ts);
    // the host acts on it only where routing is offered. The listeners are
    // passive and only watch, so MapLibre's own gestures and the follow
    // camera see the touches as before. Only a user's gesture cancels a
    // press: the follow camera's own eases carry no originalEvent.
    const canvasContainer = liveMap.getCanvasContainer();
    const longPress = createLongPressRecognizer((x, y) => {
        const rect = canvasContainer.getBoundingClientRect();
        const point = liveMap.unproject([x - rect.left, y - rect.top]).wrap();
        report("longpress", longPressDetail(point.lat, point.lng));
    });
    const passive = { passive: true };
    canvasContainer.addEventListener(
        "touchstart",
        (e) => longPress.start(touchPoints(e.touches)),
        passive,
    );
    canvasContainer.addEventListener(
        "touchmove",
        (e) => longPress.move(touchPoints(e.touches)),
        passive,
    );
    canvasContainer.addEventListener("touchend", longPress.end, passive);
    canvasContainer.addEventListener("touchcancel", longPress.end, passive);
    const cancelOnGesture = (e: { originalEvent?: unknown }): void => {
        if (e.originalEvent) longPress.cancel();
    };
    liveMap.on("dragstart", cancelOnGesture);
    liveMap.on("zoomstart", cancelOnGesture);
    liveMap.on("rotatestart", cancelOnGesture);
    liveMap.on("pitchstart", cancelOnGesture);
}
