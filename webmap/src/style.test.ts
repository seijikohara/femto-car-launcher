import type { LayerSpecification, StyleSpecification } from "maplibre-gl";
import { describe, expect, it } from "vite-plus/test";
import markerAnchorCases from "./marker-anchor-cases.json";
import {
    decodeRoute,
    decodeRouteAlternatives,
    ROUTE_ALTERNATIVES_LAYER_ID,
    ROUTE_ALTERNATIVES_SOURCE_ID,
    ROUTE_CASING_LAYER_ID,
    ROUTE_LINE_LAYER_ID,
    ROUTE_SOURCE_ID,
} from "./route";
import {
    BUILDING_EXTRUSION_OPACITY,
    clampMarkerPos,
    DEFAULT_TERRAIN_TILEJSON_URL,
    injectFeatures,
    MAX_MARKER_DROP,
    MAX_MARKER_RISE,
    markerDrop,
    markerPadLeft,
    markerPadRight,
    markerPadVertical,
    markerSpot,
    markerXFraction,
    rewriteHost,
    roadClassOrNull,
    STYLE_BUILDING_COLOR_KEY,
    UPSTREAM_TILE_HOST,
    vectorSourceId,
} from "./style";

const OFF = {
    buildings: false,
    terrain: false,
    accent: null,
    buildingColor: "",
};

function roadLine(id: string): LayerSpecification {
    return {
        id,
        type: "line",
        source: "openmaptiles",
        "source-layer": "transportation",
    };
}

function baseStyle(): StyleSpecification {
    return {
        version: 8,
        sources: {
            openmaptiles: { type: "vector", url: "https://example.test/tiles.json" },
            rasterdem: { type: "raster-dem", url: "https://example.test/dem.json" },
        },
        layers: [
            { id: "bg", type: "background" },
            {
                id: "water",
                type: "fill",
                source: "openmaptiles",
                "source-layer": "water",
            },
            {
                id: "park",
                type: "fill",
                source: "openmaptiles",
                "source-layer": "park",
            },
            {
                id: "building",
                type: "fill",
                source: "openmaptiles",
                "source-layer": "building",
            },
            roadLine("highway_motorway_casing"),
            roadLine("highway_motorway_inner"),
            roadLine("highway_major_subtle"),
            roadLine("highway_minor"),
            roadLine("highway_path"),
            roadLine("tunnel_motorway_casing"),
            roadLine("railway_minor"),
            roadLine("road_pier"),
            {
                id: "aeroway-runway",
                type: "line",
                source: "openmaptiles",
                "source-layer": "aeroway",
            },
            {
                id: "labels",
                type: "symbol",
                source: "openmaptiles",
                "source-layer": "place",
            },
            {
                id: "labels_haloed",
                type: "symbol",
                source: "openmaptiles",
                "source-layer": "place",
                paint: { "text-halo-width": 1.4 },
            },
        ],
    };
}

// Paint map of one layer by id, read as a plain record (the style spec types
// paint per layer type); module-scoped so it is not re-created per test
// (unicorn/consistent-function-scoping).
function paintOf(style: StyleSpecification, id: string): Record<string, unknown> | undefined {
    const layer = style.layers.find((l) => l.id === id);
    if (layer === undefined) throw new Error(`the style has no layer ${id}`);
    return layer.paint;
}

describe("vectorSourceId", () => {
    it("returns the first vector source id", () => {
        expect(vectorSourceId(baseStyle())).toBe("openmaptiles");
    });

    it("returns undefined when the style has no vector source", () => {
        const style = baseStyle();
        style.sources = { rasterOnly: { type: "raster", tiles: [] } };
        expect(vectorSourceId(style)).toBeUndefined();
    });
});

describe("injectFeatures: 3D buildings", () => {
    const BUILDINGS = { ...OFF, buildings: true, buildingColor: "#404040" };

    it("inserts the extrusion layer beneath the first symbol layer", () => {
        const style = injectFeatures(baseStyle(), BUILDINGS);
        const ids = style.layers.map((l) => l.id);
        expect(ids.indexOf("femto-3d-buildings")).toBe(ids.indexOf("labels") - 1);
    });

    it("appends the extrusion layer when the style has no symbol layer", () => {
        const style = baseStyle();
        style.layers = style.layers.filter((l) => l.type !== "symbol");
        const out = injectFeatures(style, BUILDINGS);
        expect(out.layers.at(-1)?.id).toBe("femto-3d-buildings");
    });

    it("paints the extrusion with the pushed theme colour, semi-transparent", () => {
        const style = injectFeatures(baseStyle(), BUILDINGS);
        const paint = paintOf(style, "femto-3d-buildings");
        expect(paint?.["fill-extrusion-color"]).toBe(BUILDINGS.buildingColor);
        expect(paint?.["fill-extrusion-opacity"]).toBe(BUILDING_EXTRUSION_OPACITY);
    });

    it("does not inject without a vector source", () => {
        const style = baseStyle();
        style.sources = {};
        const out = injectFeatures(style, BUILDINGS);
        expect(out.layers.some((l) => l.id === "femto-3d-buildings")).toBe(false);
    });

    it("does not inject before the theme colour arrives", () => {
        const out = injectFeatures(baseStyle(), {
            ...OFF,
            buildings: true,
            buildingColor: "",
        });
        expect(out.layers.some((l) => l.id === "femto-3d-buildings")).toBe(false);
    });

    it("paints the extrusion with the style's own colour when its metadata names one", () => {
        const style = baseStyle();
        style.metadata = { [STYLE_BUILDING_COLOR_KEY]: "#d9d5cf" };
        const paint = paintOf(injectFeatures(style, BUILDINGS), "femto-3d-buildings");
        expect(paint?.["fill-extrusion-color"]).toBe("#d9d5cf");
    });

    it("is idempotent across re-application", () => {
        const once = injectFeatures(baseStyle(), BUILDINGS);
        const twice = injectFeatures(once, BUILDINGS);
        expect(twice.layers.filter((l) => l.id === "femto-3d-buildings")).toHaveLength(1);
    });

    it("removes a previously injected layer when toggled off", () => {
        const on = injectFeatures(baseStyle(), BUILDINGS);
        const off = injectFeatures(on, OFF);
        expect(off.layers.some((l) => l.id === "femto-3d-buildings")).toBe(false);
    });
});

describe("injectFeatures: terrain", () => {
    it("injects the DEM source and terrain when enabled", () => {
        const style = injectFeatures(baseStyle(), { ...OFF, terrain: true });
        expect(style.sources.terrainSource).toEqual({
            type: "raster-dem",
            url: DEFAULT_TERRAIN_TILEJSON_URL,
        });
        expect(style.terrain).toEqual({
            source: "terrainSource",
            exaggeration: 1.0,
        });
    });

    it("injects the host-supplied DEM endpoint when one is given", () => {
        const style = injectFeatures(baseStyle(), {
            ...OFF,
            terrain: true,
            terrainUrl: "https://dem.example.test/tilejson.json",
        });
        expect(style.sources.terrainSource).toEqual({
            type: "raster-dem",
            url: "https://dem.example.test/tilejson.json",
        });
    });

    it("strips our terrain when toggled off but keeps foreign DEM sources", () => {
        const on = injectFeatures(baseStyle(), { ...OFF, terrain: true });
        const off = injectFeatures(on, OFF);
        expect(off.sources.terrainSource).toBeUndefined();
        expect(off.terrain).toBeUndefined();
        expect(off.sources.rasterdem).toBeDefined();
    });
});

function routeIds(style: StyleSpecification): string[] {
    return style.layers.map((l) => l.id).filter((id) => id.startsWith("femto-route"));
}

describe("injectFeatures: route line", () => {
    const route = decodeRoute([35.68, 139.76, 35.69, 139.69], "#3367D6", "#FFFFFF");
    const ROUTE = { ...OFF, route };

    it("inserts the casing and the line after the last non-symbol layer", () => {
        const ids = injectFeatures(baseStyle(), ROUTE).layers.map((l) => l.id);
        expect(ids.slice(ids.indexOf("aeroway-runway") + 1, ids.indexOf("labels"))).toEqual([
            ROUTE_CASING_LAYER_ID,
            ROUTE_LINE_LAYER_ID,
        ]);
    });

    it("keeps the route above the roads when a label comes early", () => {
        // The Dark Matter base opens with water labels under its roads and
        // buildings; the 3D buildings still go beneath that first label.
        const style = baseStyle();
        style.layers.splice(1, 0, {
            id: "water_name",
            type: "symbol",
            source: "openmaptiles",
            "source-layer": "water_name",
        });
        const ids = injectFeatures(style, {
            ...ROUTE,
            buildings: true,
            buildingColor: "#404040",
        }).layers.map((l) => l.id);
        expect(ids.indexOf("femto-3d-buildings")).toBe(ids.indexOf("water_name") - 1);
        expect(ids.indexOf(ROUTE_CASING_LAYER_ID)).toBe(ids.indexOf("aeroway-runway") + 1);
        expect(ids.indexOf(ROUTE_LINE_LAYER_ID)).toBe(ids.indexOf("labels") - 1);
    });

    it("appends the route when the style has no symbol layer", () => {
        const style = baseStyle();
        style.layers = style.layers.filter((l) => l.type !== "symbol");
        const ids = injectFeatures(style, ROUTE).layers.map((l) => l.id);
        expect(ids.slice(-2)).toEqual([ROUTE_CASING_LAYER_ID, ROUTE_LINE_LAYER_ID]);
    });

    it("keeps the route across a style swap", () => {
        // A swap hands transformStyle a freshly fetched style without the
        // route; the page state puts it back, accent recolour and features
        // included.
        const before = injectFeatures(baseStyle(), ROUTE);
        const swapped = injectFeatures(baseStyle(), {
            ...ROUTE,
            buildings: true,
            buildingColor: "#404040",
            terrain: true,
            accent: {
                background: "#101010",
                water: "#202020",
                land: "#303030",
                roadMajor: "#404040",
                roadMinor: "#505050",
                roadCasing: "#606060",
                building: "#707070",
                label: "#808080",
            },
        });
        expect(routeIds(swapped)).toEqual(routeIds(before));
        expect(swapped.sources[ROUTE_SOURCE_ID]).toEqual(before.sources[ROUTE_SOURCE_ID]);
        // The accent recolour leaves the route's own colours alone.
        expect(paintOf(swapped, ROUTE_LINE_LAYER_ID)?.["line-color"]).toBe("#3367D6");
    });

    it("draws the route above the 3D buildings", () => {
        const ids = injectFeatures(baseStyle(), {
            ...ROUTE,
            buildings: true,
            buildingColor: "#404040",
        }).layers.map((l) => l.id);
        expect(ids.indexOf("femto-3d-buildings")).toBeLessThan(ids.indexOf(ROUTE_CASING_LAYER_ID));
    });

    it("is idempotent across re-application", () => {
        const twice = injectFeatures(injectFeatures(baseStyle(), ROUTE), ROUTE);
        expect(routeIds(twice)).toEqual([ROUTE_CASING_LAYER_ID, ROUTE_LINE_LAYER_ID]);
    });

    it("removes both layers and the source once the route is cleared", () => {
        const cleared = injectFeatures(injectFeatures(baseStyle(), ROUTE), OFF);
        expect(routeIds(cleared)).toEqual([]);
        expect(cleared.sources[ROUTE_SOURCE_ID]).toBeUndefined();
    });
});

describe("injectFeatures: route alternatives", () => {
    const route = decodeRoute([35.68, 139.76, 35.69, 139.69], "#3367D6", "#FFFFFF");
    const routeAlternatives = decodeRouteAlternatives(
        [[35.68, 139.76, 35.7, 139.7, 35.69, 139.69]],
        "#79747E",
    );
    const CHOOSING = { ...OFF, route, routeAlternatives };

    it("puts the alternatives directly under the route's casing", () => {
        expect(routeIds(injectFeatures(baseStyle(), CHOOSING))).toEqual([
            ROUTE_ALTERNATIVES_LAYER_ID,
            ROUTE_CASING_LAYER_ID,
            ROUTE_LINE_LAYER_ID,
        ]);
    });

    it("is idempotent across re-application", () => {
        const twice = injectFeatures(injectFeatures(baseStyle(), CHOOSING), CHOOSING);
        expect(routeIds(twice)).toEqual([
            ROUTE_ALTERNATIVES_LAYER_ID,
            ROUTE_CASING_LAYER_ID,
            ROUTE_LINE_LAYER_ID,
        ]);
    });

    it("removes the alternatives once cleared and keeps the route", () => {
        const cleared = injectFeatures(injectFeatures(baseStyle(), CHOOSING), { ...OFF, route });
        expect(routeIds(cleared)).toEqual([ROUTE_CASING_LAYER_ID, ROUTE_LINE_LAYER_ID]);
        expect(cleared.sources[ROUTE_ALTERNATIVES_SOURCE_ID]).toBeUndefined();
    });
});

describe("rewriteHost", () => {
    it("re-points a URL under the upstream origin at the configured host", () => {
        expect(
            rewriteHost(
                `${UPSTREAM_TILE_HOST}/planet/12/3/4.pbf`,
                UPSTREAM_TILE_HOST,
                "https://tiles.example.test",
            ),
        ).toBe("https://tiles.example.test/planet/12/3/4.pbf");
    });

    it("passes other origins through untouched", () => {
        const appasset = "https://appassets.androidplatform.net/assets/map/light.json";
        expect(rewriteHost(appasset, UPSTREAM_TILE_HOST, "https://tiles.example.test")).toBe(
            appasset,
        );
    });

    it("is the identity when the configured host is the upstream one", () => {
        const url = `${UPSTREAM_TILE_HOST}/styles/positron`;
        expect(rewriteHost(url, UPSTREAM_TILE_HOST, UPSTREAM_TILE_HOST)).toBe(url);
    });

    it("leaves a lookalike origin alone", () => {
        const lookalike = `${UPSTREAM_TILE_HOST}.example.test/planet/12/3/4.pbf`;
        expect(rewriteHost(lookalike, UPSTREAM_TILE_HOST, "https://tiles.example.test")).toBe(
            lookalike,
        );
    });

    it("re-points the bare origin and a query-only URL", () => {
        expect(rewriteHost(UPSTREAM_TILE_HOST, UPSTREAM_TILE_HOST, "https://mirror.test")).toBe(
            "https://mirror.test",
        );
        expect(
            rewriteHost(`${UPSTREAM_TILE_HOST}?v=2`, UPSTREAM_TILE_HOST, "https://mirror.test"),
        ).toBe("https://mirror.test?v=2");
    });
});

describe("injectFeatures: accent recolour", () => {
    const accent = {
        background: "#101010",
        water: "#202020",
        land: "#303030",
        roadMajor: "#404040",
        roadMinor: "#505050",
        roadCasing: "#606060",
        building: "#707070",
        label: "#808080",
    };

    it("recolours background, water, land, and building fills", () => {
        const style = injectFeatures(baseStyle(), { ...OFF, accent });
        expect(paintOf(style, "bg")?.["background-color"]).toBe(accent.background);
        expect(paintOf(style, "water")?.["fill-color"]).toBe(accent.water);
        expect(paintOf(style, "park")?.["fill-color"]).toBe(accent.land);
        expect(paintOf(style, "building")?.["fill-color"]).toBe(accent.building);
    });

    it("recolours roads by class: casing, minor (incl. path/subtle), major", () => {
        const style = injectFeatures(baseStyle(), { ...OFF, accent });
        expect(paintOf(style, "highway_motorway_casing")?.["line-color"]).toBe(accent.roadCasing);
        expect(paintOf(style, "tunnel_motorway_casing")?.["line-color"]).toBe(accent.roadCasing);
        expect(paintOf(style, "highway_minor")?.["line-color"]).toBe(accent.roadMinor);
        expect(paintOf(style, "highway_path")?.["line-color"]).toBe(accent.roadMinor);
        expect(paintOf(style, "highway_major_subtle")?.["line-color"]).toBe(accent.roadMinor);
        expect(paintOf(style, "highway_motorway_inner")?.["line-color"]).toBe(accent.roadMajor);
    });

    it("recolours labels with a background halo, seeding a missing halo width", () => {
        const style = injectFeatures(baseStyle(), { ...OFF, accent });
        const paint = paintOf(style, "labels");
        expect(paint?.["text-color"]).toBe(accent.label);
        expect(paint?.["text-halo-color"]).toBe(accent.background);
        expect(paint?.["text-halo-width"]).toBe(1);
    });

    it("keeps an existing halo width", () => {
        const style = injectFeatures(baseStyle(), { ...OFF, accent });
        expect(paintOf(style, "labels_haloed")?.["text-halo-width"]).toBe(1.4);
    });

    it("leaves railways, piers, and aeroways untouched", () => {
        const style = injectFeatures(baseStyle(), { ...OFF, accent });
        expect(paintOf(style, "railway_minor")?.["line-color"]).toBeUndefined();
        expect(paintOf(style, "road_pier")?.["line-color"]).toBeUndefined();
        expect(paintOf(style, "aeroway-runway")?.["line-color"]).toBeUndefined();
    });

    it("applies no recolour for a plain (non-accent) style", () => {
        const style = injectFeatures(baseStyle(), OFF);
        expect(paintOf(style, "bg")).toBeUndefined();
        expect(paintOf(style, "building")?.["fill-color"]).toBeUndefined();
    });
});

describe("roadClassOrNull", () => {
    it("classifies highway_/tunnel_ transportation lines", () => {
        expect(roadClassOrNull(roadLine("highway_motorway_casing"))).toBe("casing");
        expect(roadClassOrNull(roadLine("highway_minor"))).toBe("minor");
        expect(roadClassOrNull(roadLine("highway_path"))).toBe("minor");
        expect(roadClassOrNull(roadLine("highway_major_subtle"))).toBe("minor");
        expect(roadClassOrNull(roadLine("highway_major_inner"))).toBe("major");
        expect(roadClassOrNull(roadLine("tunnel_motorway_inner"))).toBe("major");
    });

    it("returns null outside the highway_/tunnel_ prefixes", () => {
        expect(roadClassOrNull(roadLine("railway_minor"))).toBeNull();
        expect(roadClassOrNull(roadLine("road_pier"))).toBeNull();
    });

    it("returns null for non-line or non-transportation layers", () => {
        expect(
            roadClassOrNull({
                id: "highway_minor",
                type: "fill",
                source: "openmaptiles",
                "source-layer": "transportation",
            }),
        ).toBeNull();
        expect(
            roadClassOrNull({
                id: "highway_minor",
                type: "line",
                source: "openmaptiles",
                "source-layer": "aeroway",
            }),
        ).toBeNull();
    });
});

describe("markerDrop", () => {
    it("keeps the marker centred at markerPos 0", () => {
        expect(markerDrop(0, 0)).toBe(0);
    });

    it("drops by MAX_MARKER_DROP at markerPos 100 when the overlay leaves room", () => {
        expect(markerDrop(100, 0)).toBeCloseTo(MAX_MARKER_DROP);
    });

    it("clamps the drop so the marker stays above the bottom overlay", () => {
        // bottomSafe 0.4 caps the centre at 0.5 - 0.4 = 0.1, below MAX_MARKER_DROP.
        expect(markerDrop(100, 0.4)).toBeCloseTo(0.1);
        expect(markerDrop(50, 0.4)).toBeCloseTo(0.05);
    });

    it("sits at the middle when the overlays reach exactly to it", () => {
        expect(markerDrop(100, 0.5)).toBe(0);
        expect(markerDrop(0, 0.5)).toBe(0);
    });

    it("rises to the overlays' top edge when they reach past the middle", () => {
        // bottomSafe 0.6 leaves the map's top 40 % uncovered: the marker
        // sits at 0.4 of the height, 0.1 above the middle.
        expect(markerDrop(70, 0.6)).toBeCloseTo(-0.1);
        expect(markerDrop(70, 0.75)).toBeCloseTo(-0.25);
    });

    it("rises whatever markerPos says", () => {
        expect(markerDrop(0, 0.6)).toBe(markerDrop(70, 0.6));
        expect(markerDrop(100, 0.6)).toBe(markerDrop(70, 0.6));
    });

    it("rises no higher than MAX_MARKER_RISE", () => {
        expect(MAX_MARKER_RISE).toBe(0.3);
        expect(markerDrop(70, 0.8)).toBeCloseTo(-MAX_MARKER_RISE);
        expect(markerDrop(70, 0.95)).toBe(-MAX_MARKER_RISE);
    });

    it("moves continuously across the middle", () => {
        expect(Math.abs(markerDrop(70, 0.5 - 1e-9))).toBeLessThan(1e-8);
        expect(Math.abs(markerDrop(70, 0.5 + 1e-9))).toBeLessThan(1e-8);
    });

    it("clamps out-of-range positions", () => {
        expect(markerDrop(250, 0)).toBe(markerDrop(100, 0));
        expect(markerDrop(-5, 0)).toBe(0);
    });
});

describe("markerPadVertical", () => {
    it("keeps the focal point centred at markerPos 0", () => {
        expect(markerPadVertical(0, 0, 480)).toEqual({ top: 0, bottom: 0 });
    });

    it("drops the focal point by 2 * MAX_MARKER_DROP of the height at markerPos 100", () => {
        const padding = markerPadVertical(100, 0, 480);
        expect(padding.top).toBeCloseTo(2 * MAX_MARKER_DROP * 480);
        expect(padding.bottom).toBe(0);
    });

    it("clamps out-of-range positions", () => {
        expect(markerPadVertical(250, 0, 480)).toEqual(markerPadVertical(100, 0, 480));
        expect(markerPadVertical(-5, 0, 480)).toEqual({ top: 0, bottom: 0 });
    });

    it("tracks the overlay-clamped drop", () => {
        expect(markerPadVertical(100, 0.4, 480).top).toBeCloseTo(2 * 0.1 * 480);
    });

    it("pads the bottom instead to raise the focal point above the middle", () => {
        const padding = markerPadVertical(70, 0.6, 480);
        expect(padding.top).toBe(0);
        expect(padding.bottom).toBeCloseTo(2 * 0.1 * 480);
    });

    it("raises the focal point no higher than MAX_MARKER_RISE", () => {
        expect(markerPadVertical(70, 0.95, 480).bottom).toBeCloseTo(2 * MAX_MARKER_RISE * 480);
    });
});

describe("markerXFraction", () => {
    it("keeps the marker centred when no right cards are present", () => {
        expect(markerXFraction(0)).toBe(0);
    });

    it("shifts the marker half the right-safe fraction left of centre", () => {
        expect(markerXFraction(0.4)).toBeCloseTo(0.2);
    });

    it("caps the shift so the marker stays within the left quarter", () => {
        expect(markerXFraction(0.9)).toBeCloseTo(0.35);
    });

    it("clamps a negative right-safe fraction to centre, mirroring the Kotlin coerceIn", () => {
        expect(markerXFraction(-0.2)).toBe(0);
    });
});

describe("markerPadRight", () => {
    it("keeps the focal point centred when no right cards are present", () => {
        expect(markerPadRight(0, 1000)).toBe(0);
    });

    it("pads the right by 2 * the marker shift of the width", () => {
        expect(markerPadRight(0.3, 1000)).toBeCloseTo(2 * 0.15 * 1000);
    });
});

describe("markerPadLeft", () => {
    it("keeps the focal point centred when no left cards are present", () => {
        expect(markerPadLeft(0, 1000)).toBe(0);
    });

    it("pads the left by 2 * the marker shift of the width, mirroring the right", () => {
        expect(markerPadLeft(0.3, 1000)).toBeCloseTo(2 * 0.15 * 1000);
        expect(markerPadLeft(0.3, 1000)).toBe(markerPadRight(0.3, 1000));
    });
});

describe("markerSpot", () => {
    it("shifts the marker to the middle of the strip beside the cards and drops it per markerPos", () => {
        const layout = { markerPos: 70, bottomSafe: 0.1, rightSafe: 0.428, leftSafe: 0 };
        expect(markerSpot(layout)).toEqual({
            x: -markerXFraction(0.428),
            y: markerDrop(70, 0.1),
        });
        expect(markerSpot({ ...layout, rightSafe: 0, leftSafe: 0.428 }).x).toBe(
            markerXFraction(0.428),
        );
    });

    it("raises the marker above the middle when the bottom overlays reach past it", () => {
        const spot = markerSpot({ markerPos: 70, bottomSafe: 0.65, rightSafe: 0, leftSafe: 0 });
        expect(spot.y).toBeCloseTo(-0.15);
        expect(spot.x).toBe(0);
    });

    it("puts the marker midway between a reserve on each side", () => {
        // Cards over the right 40 % and a dock over the left 10 % leave the map
        // from 10 % to 60 % of the width: its middle is 35 %, 15 % left of centre.
        const spot = markerSpot({ markerPos: 70, bottomSafe: 0.1, rightSafe: 0.4, leftSafe: 0.1 });
        expect(spot.x).toBeCloseTo(-0.15);
    });
});

describe("clampMarkerPos", () => {
    it("passes in-range values through", () => {
        expect(clampMarkerPos(0)).toBe(0);
        expect(clampMarkerPos(50)).toBe(50);
        expect(clampMarkerPos(100)).toBe(100);
    });

    it("clamps out-of-range values to 0..100", () => {
        expect(clampMarkerPos(-5)).toBe(0);
        expect(clampMarkerPos(250)).toBe(100);
    });

    it("treats a missing (NaN / falsy) value as 0", () => {
        expect(clampMarkerPos(Number.NaN)).toBe(0);
    });
});

// The golden fixture SelfMarkerAnchor (Kotlin) mirrors markerDrop and
// markerSpot's x and checks itself against the same file, so a formula change
// here has to update the cases, which fails the mirror until it follows.
describe("marker-anchor-cases.json", () => {
    it.each(markerAnchorCases.drop)("$name", ({ markerPos, bottomSafe, drop }) => {
        expect(markerDrop(markerPos, bottomSafe)).toBeCloseTo(drop, 6);
    });

    it.each(markerAnchorCases.xShift)("$name", ({ leftSafe, rightSafe, xShift }) => {
        expect(markerSpot({ markerPos: 0, bottomSafe: 0, leftSafe, rightSafe }).x).toBeCloseTo(
            xShift,
            6,
        );
    });
});
