// OSM / MapLibre backend module, dynamically imported by main.ts when the
// host loads index.html?backend=osm. Owns the MapLibre instance and the
// OSM-only style bridge (setStyleUrl / setFeatures with the ACCENT recolour
// palette and the 3D-buildings / terrain injection, setRoute / clearRoute for
// the route line) and the long press that picks a destination; the follow
// camera and chevron come from the shared follow-camera engine.
// MapLibre 6 is ESM-only and publishes no default export, so the classes come in
// by name. `MapLibreMap` is the library's own alias for its `Map` export, which
// would otherwise shadow the global `Map`.
import { AttributionControl, MapLibreMap, Marker, setWorkerUrl } from "maplibre-gl";
import "maplibre-gl/dist/maplibre-gl.css";
// MapLibre 6 resolves its worker through `import.meta.url`, which a bundler
// cannot honour, so every bundled consumer must hand it the URL. `?worker&url`
// (not a plain `?url`) is required: the published worker imports a sibling
// chunk, and only the worker transform bundles that sibling in. Without this
// call the build still succeeds and the page still loads — but the worker URL
// points at a file Vite never emits, so no tile is ever parsed and the map
// stays blank. Neither tsc nor the lint/test pass can catch it.
import maplibreWorkerUrl from "maplibre-gl/dist/maplibre-gl-worker.mjs?worker&url";
import type { PageReporter, PendingBridgeCalls } from "../bridge";
import { webglRenderer, webglSupport } from "../bridge";
import { chevronHandles } from "../chevron";
import { createFollowEngine } from "../follow-camera";
import { createNoTileWatchdog, createStyleLoadWatchdog } from "../load-outcome";
import { createLongPressRecognizer, longPressDetail, touchPoints } from "../long-press";
import { requestStatusOf } from "../request-status";
import {
    decodeRoute,
    decodeRouteAlternatives,
    type RouteAlternatives,
    type RouteLine,
    showRoute,
    showRouteAlternatives,
} from "../route";
import {
    type AccentColors,
    injectFeatures,
    NON_TILE_HOST_SOURCE_IDS,
    rewriteHost,
    UPSTREAM_TILE_HOST,
} from "../style";

setWorkerUrl(maplibreWorkerUrl);

// The OSM getters on the femtoBridge (see bridge.ts): the host-supplied
// endpoints, read synchronously before the map is constructed (the same shape
// as the Google backend's key getters). The bridge is absent outside the
// launcher (`vp dev`), where the upstream defaults apply.
declare global {
    interface FemtoBridge {
        // The origin that serves tiles, styles, sprites and glyphs in the upstream
        // layout; every request under UPSTREAM_TILE_HOST is re-pointed at it.
        tileHost(): string;
        // The raster-DEM TileJSON injected while terrain is on.
        terrainTileJsonUrl(): string;
        // The style to construct the map with — the bundled base for the scheme
        // the host will push, so a cold start fetches no hosted style it is
        // about to replace.
        initialStyleUrl(): string;
    }
}

const DEFAULT_STYLE_URL = `${UPSTREAM_TILE_HOST}/styles/positron`;

// Cross-fade timing for a style swap — see applyStyleWithFade.
const STYLE_FADE_MS = 500;
const STYLE_FADE_MAX_WAIT_MS = 4000;

// Grace period for both outcome-gated fatals (the style-load and no-tile
// watchdogs in load-outcome.ts): long enough that a slow-but-healthy first
// load with an early flaky-tile error still beats the timer, short enough
// that a dead style or missing map data surfaces as a notice instead of an
// indefinite blank page.
const LOAD_FATAL_GRACE_MS = 10_000;

export function init(reporter: PageReporter, pending: PendingBridgeCalls): void {
    const { log, report, reportErrorThrottled } = reporter;

    // MapLibre 6 dropped the WebGL 1 fallback and only ever acquires a webgl2
    // context, so a missing one is a definitive never-going-to-render fact —
    // report it and stop. Constructing the
    // map anyway would only throw a second, noisier fatal (a
    // GPUInitializationError) from a page the host is about to tear down.
    if (!webglSupport().webgl2) {
        log("no-webgl-context");
        report("fatal", "no-webgl-context");
        return;
    }

    // Host-supplied endpoints, read once: they are fixed for the page's life
    // (a change on the Kotlin side rebuilds the WebView).
    const bridge = window.femtoBridge;
    const tileHost = bridge?.tileHost() || UPSTREAM_TILE_HOST;
    const terrainUrl = bridge?.terrainTileJsonUrl() || "";
    const initialStyleUrl = bridge?.initialStyleUrl() || DEFAULT_STYLE_URL;
    if (tileHost !== UPSTREAM_TILE_HOST) log(`tile host: ${tileHost}`);

    // Mutable style state in one const holder (let/var are banned — see the
    // lint block in vite.config.ts and no-let.js). The follow camera's state
    // lives inside the shared engine.
    const state = {
        currentStyleUrl: initialStyleUrl,
        // Set by setStyleUrl for the ACCENT scheme, or null for a plain style.
        accentColors: null as AccentColors | null,
        buildings: false,
        terrain: false,
        // Theme-tracked 3D extrusion colour, set by setFeatures alongside the
        // toggle.
        buildingColor: "",
        // The host's route line (setRoute), or none.
        route: null as RouteLine | null,
        // The other routes on the host's choice card (setRouteAlternatives), or none.
        routeAlternatives: null as RouteAlternatives | null,
        styleFadeGen: 0,
    };

    try {
        // The page's two outcome-gated fatals (load-outcome.ts): a style that
        // never loads, and a loaded style whose data never arrives.
        const styleWatchdog = createStyleLoadWatchdog({ graceMs: LOAD_FATAL_GRACE_MS, reporter });
        const liveMap = new MapLibreMap({
            container: "map",
            style: initialStyleUrl,
            center: [0, 0],
            zoom: 1,
            attributionControl: false,
            // Every request the upstream origin would receive — tiles, sprites,
            // glyphs, hosted styles, the bundled styles' sources — goes to the
            // configured host instead, so a mirror needs no style rewriting.
            transformRequest: (url) => ({ url: rewriteHost(url, UPSTREAM_TILE_HOST, tileHost) }),
        });
        // Log the first rendered frame once, then detach: "render" fires on
        // every painted frame, so a persistent listener spews ~60 lines/sec
        // into logcat (and the in-app diagnostics tail) during the GPS camera
        // ease. The host learns the page loaded from onPageFinished, but only
        // this first painted frame proves the map actually renders, so it also
        // reports `ready` for the MAP diagnostics section.
        const onFirstRender = (): void => {
            if (!liveMap.isStyleLoaded()) return;
            styleWatchdog.onStyleLoaded();
            log("rendered");
            report("ready", webglRenderer());
            liveMap.off("render", onFirstRender);
        };
        liveMap.on("render", onFirstRender);
        liveMap.on("load", () => {
            styleWatchdog.onStyleLoaded();
            log("load");
        });
        // `load` fires once per map; every later style swap reports through
        // `style.load`. Tracking both keeps the style watchdog honest across
        // swaps, so a swap to a style that never arrives (a mistyped custom
        // URL) is judged the way a cold start is — see setStyleUrl.
        liveMap.on("style.load", () => styleWatchdog.onStyleLoaded());

        // WebGL context loss is usually TRANSIENT on mobile / WebView GPUs,
        // and MapLibre auto-recovers: it preventDefault()s the loss, saves
        // the style, and on webglcontextrestored rebuilds the painter and
        // re-renders. We rely on that built-in restore and do not fall back
        // to another backend.
        liveMap.on("webglcontextlost", () => log("webglcontextlost (awaiting MapLibre restore)"));
        liveMap.on("webglcontextrestored", () => log("webglcontextrestored"));

        const noTileWatchdog = createNoTileWatchdog({
            tileHost,
            ignoredSourceIds: NON_TILE_HOST_SOURCE_IDS,
            graceMs: LOAD_FATAL_GRACE_MS,
            styleLoaded: styleWatchdog.styleLoaded,
            reporter,
        });

        // The one positive signal that the tile host is answering, and so the
        // one the watchdog reports to the host as the page's success. NOT
        // `isSourceLoaded`: a raster source declared with an inline tiles array
        // (the bundled light style's relief layer) reports itself loaded the
        // moment it is added, without a single request leaving the device.
        liveMap.on("sourcedata", (e) => {
            if (e.tile) noTileWatchdog.onTile(e.sourceId);
        });

        // Tile / style / DEM fetch failures surface here; the host only logs
        // them (transient by definition — never UI, never a backend switch)
        // unless one of the two outcome-gated fatals above concludes otherwise.
        liveMap.on("error", (e) => {
            const detail = e?.error?.message || "unknown map error";
            const status = requestStatusOf(e?.error);
            log(`error: ${detail}`);
            reportErrorThrottled(detail);
            styleWatchdog.onError(detail, status);
            noTileWatchdog.onError(detail, status);
        });

        function applyStyle(): void {
            if (state.currentStyleUrl) {
                liveMap.setStyle(state.currentStyleUrl, {
                    transformStyle: (_previous, next) =>
                        injectFeatures(next, {
                            buildings: state.buildings,
                            terrain: state.terrain,
                            accent: state.accentColors,
                            buildingColor: state.buildingColor,
                            terrainUrl: terrainUrl,
                            route: state.route,
                            routeAlternatives: state.routeAlternatives,
                        }),
                });
                // Only from here do tiles belong to the swapped-in style.
                noTileWatchdog.onStyleApplied();
            }
        }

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
                    log(`style-fade capture failed: ${e instanceof Error ? e.message : String(e)}`);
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

        const engine = createFollowEngine({
            reporter,
            chevron: chevronHandles(),
            map: liveMap,
            createGeoMarker: (el, lngLat) =>
                new Marker({
                    element: el,
                    rotationAlignment: "map",
                    pitchAlignment: "map",
                })
                    .setLngLat(lngLat)
                    .addTo(liveMap),
        });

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

        window.updateCamera = engine.updateCamera;
        window.setFollow = engine.setFollow;
        window.setNorthUp = engine.setNorthUp;
        window.onHostResume = engine.onHostResume;
        // Android -> JS: switch the base style and (for the ACCENT scheme)
        // its recolour palette; an empty bg means a plain, non-accent style.
        // MapLibre's attribution control, present only while a style whose
        // credits the host cannot know (a user-supplied one) is active. It
        // reads the `attribution` each source declares — the default provider's
        // and the terrain TileJSON both carry one — so it is right for whatever
        // the style draws on. Non-compact: on a car display the credit must be
        // readable, not folded behind an info button. Bottom-left, where the
        // host's own overlay sits for the default styles (rules/webmap.md).
        const attribution = { control: null as AttributionControl | null };
        function setPageAttribution(visible: boolean): void {
            document.body.classList.toggle("page-attribution", visible);
            if (visible && !attribution.control) {
                attribution.control = new AttributionControl({ compact: false });
                liveMap.addControl(attribution.control, "bottom-left");
            } else if (!visible && attribution.control) {
                liveMap.removeControl(attribution.control);
                attribution.control = null;
            }
        }

        window.setStyleUrl = (
            url,
            bg,
            water,
            land,
            roadMajor,
            roadMinor,
            roadCasing,
            building,
            label,
            pageAttribution,
        ) => {
            if (!url) return;
            // A swap to another style is a fresh load for both outcome-gated
            // fatals: MapLibre never retries a style or a TileJSON that failed
            // to fetch, and without this the old style would stay on screen
            // with the failure logged as transient — no notice, nothing
            // pointing at the URL — or the new style's source would sit blank
            // behind the tiles the old style had drawn.
            if (url !== state.currentStyleUrl) {
                styleWatchdog.onStyleSwap();
                noTileWatchdog.onStyleSwap();
            }
            state.currentStyleUrl = url;
            setPageAttribution(pageAttribution);
            state.accentColors = bg
                ? {
                      background: bg,
                      water: water,
                      land: land,
                      roadMajor: roadMajor,
                      roadMinor: roadMinor,
                      roadCasing: roadCasing,
                      building: building,
                      label: label,
                  }
                : null;
            applyStyleWithFade();
        };
        // Android -> JS: flip the LIVE feature toggles (plus the
        // theme-tracked extrusion colour), then re-apply the style so
        // transformStyle injects (or omits) the matching layers/sources.
        window.setFeatures = (buildings, terrain, buildingColor) => {
            state.buildings = buildings;
            state.terrain = terrain;
            state.buildingColor = buildingColor || "";
            applyStyleWithFade();
        };
        // Android -> JS: show or clear the route line. Unlike setFeatures, this
        // edits the loaded style in place rather than re-applying it: a route
        // change must not cross-fade the whole map. The state is what a later
        // style swap re-injects (applyStyle), so the line survives a scheme
        // change, the accent recolour and the feature toggles; a page reload
        // starts without one, and the host sends it again once the page is
        // ready.
        function syncRoute(): void {
            try {
                showRoute(liveMap, state.route);
            } catch (e) {
                // A style still loading refuses new sources. On the first
                // load that is the constructor's style, which has no
                // transformStyle: the route is recovered by the host's
                // page-ready setStyleUrl push, whose transformStyle
                // (applyStyle) reads state.route when its style arrives —
                // as does every later setStyleUrl / setFeatures swap.
                log(
                    `route deferred to the style load: ${e instanceof Error ? e.message : String(e)}`,
                );
            }
        }
        // The lines a route overview fits are the ones the state holds, drawn
        // or still waiting for the style: the camera does not need the style.
        function syncOverviewLines(): void {
            engine.setOverviewLines([
                ...(state.route ? [state.route.coordinates] : []),
                ...(state.routeAlternatives?.lines ?? []),
            ]);
        }
        window.setRoute = (latLons, lineColor, casingColor) => {
            state.route = decodeRoute(latLons, lineColor, casingColor);
            if (!state.route) log("route payload rejected; route cleared");
            syncRoute();
            syncOverviewLines();
        };
        window.clearRoute = () => {
            state.route = null;
            syncRoute();
            syncOverviewLines();
        };
        // Android -> JS: show or clear the other routes on the choice card,
        // edited in place like the route and re-injected on a style swap.
        function syncRouteAlternatives(): void {
            try {
                showRouteAlternatives(liveMap, state.routeAlternatives);
            } catch (e) {
                // As syncRoute: the next style push's transformStyle reads
                // state.routeAlternatives.
                log(
                    `route alternatives deferred to the style load: ${e instanceof Error ? e.message : String(e)}`,
                );
            }
        }
        window.setRouteAlternatives = (latLonsList, color) => {
            state.routeAlternatives = decodeRouteAlternatives(latLonsList, color);
            if (!state.routeAlternatives) log("route alternatives payload rejected; cleared");
            syncRouteAlternatives();
            syncOverviewLines();
        };
        window.clearRouteAlternatives = () => {
            state.routeAlternatives = null;
            syncRouteAlternatives();
            syncOverviewLines();
        };
        window.setRouteOverview = engine.setRouteOverview;
        window.clearRouteOverview = engine.clearRouteOverview;

        // Replay any bridge calls the boot stubs recorded before this module
        // loaded. Order mirrors the host's push sequence.
        if (pending.setStyleUrl) window.setStyleUrl(...pending.setStyleUrl);
        if (pending.setFeatures) window.setFeatures(...pending.setFeatures);
        if (pending.setRoute) window.setRoute(...pending.setRoute);
        if (pending.setRouteAlternatives)
            window.setRouteAlternatives(...pending.setRouteAlternatives);
        if (pending.setNorthUp != null) window.setNorthUp(pending.setNorthUp);
        if (pending.setFollow != null) window.setFollow(pending.setFollow);
        if (pending.updateCamera) window.updateCamera(...pending.updateCamera);
        // After the camera push, so the first fit already counts the fix.
        if (pending.setRouteOverview) window.setRouteOverview(...pending.setRouteOverview);
        if (pending.onHostResume) window.onHostResume();
    } catch (e) {
        log(`exception:${e instanceof Error ? e.message : String(e)}`);
        // The map object never came up; this page will stay blank forever.
        report(
            "fatal",
            `map-init-exception: ${e instanceof Error ? e.message : String(e)}`.slice(0, 200),
        );
    }
}
