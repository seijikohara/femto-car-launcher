// Minimal type stubs for the Google Maps JS API (CDN-loaded at runtime,
// never bundled). These cover only the surface googlemaps.ts exercises — kept
// narrow and local on purpose, decoupled from the full weekly-channel
// @types/google.maps global surface the loader package pulls in; the
// importLibrary call assigns the loader's typing to them, which type-checks
// because the real library satisfies every stub.
export interface GMLatLng {
    lat: number;
    lng: number;
}
// heading/tilt are sent only for a VECTOR map (Cloud Map ID present); a
// RASTER map rejects them (passing either stops moveCamera from positioning).
export interface GMCameraOptions {
    center?: GMLatLng;
    zoom?: number;
    heading?: number;
    tilt?: number;
}
export interface GMMapsEventListener {
    remove(): void;
}
// google.maps.LatLng (method accessors), as returned by Map.getCenter —
// distinct from the GMLatLng literal we pass into moveCamera.
export interface GMLatLngObj {
    lat(): number;
    lng(): number;
}
export interface GMMap {
    moveCamera(opts: GMCameraOptions): void;
    setMapTypeId(id: string): void;
    // The camera the map shows now — where every glide starts from.
    getCenter(): GMLatLngObj | undefined;
    getZoom(): number | undefined;
    getHeading(): number | undefined;
    getTilt(): number | undefined;
    // "VECTOR" | "RASTER" | "UNINITIALIZED". Google may silently downgrade a
    // VECTOR map to RASTER when the device's WebGL cannot host it.
    getRenderingType(): string;
    addListener(event: string, handler: () => void): GMMapsEventListener;
}
export interface GMTrafficLayer {
    setMap(map: GMMap | null): void;
}
// google.maps.MapCanvasProjection, as an OverlayView exposes it from draw()
// on: where a location lands in the map's container, in px. On a tilted
// vector map this is the perspective the map renders with (its visible
// region is a trapezoid there), which is what the lens measures.
export interface GMMapCanvasProjection {
    fromLatLngToContainerPixel(latLng: GMLatLng): { x: number; y: number } | null;
}
// google.maps.OverlayView: subclassed for its draw() hook and projection
// only — the lens probe draws nothing.
export interface GMOverlayView {
    setMap(map: GMMap | null): void;
    getProjection(): GMMapCanvasProjection | null | undefined;
}
// google.maps.WebGLOverlayView's draw options: only the transformer is read.
// fromLatLngAltitude returns the column-major MVP matrix of a frame at the
// point; getCameraParams the camera that matrix was built for.
export interface GMWebGLDrawOptions {
    transformer: {
        fromLatLngAltitude(at: GMLatLng & { altitude: number }): Float64Array;
        getCameraParams(): { center: GMLatLngObj; heading: number; tilt: number; zoom: number };
    };
}
export interface GMWebGLOverlayView {
    setMap(map: GMMap | null): void;
}
export interface GMMapsLibrary {
    Map: new (el: HTMLElement, opts: Record<string, unknown>) => GMMap;
    OverlayView: new () => GMOverlayView;
    WebGLOverlayView: new () => GMWebGLOverlayView;
    TrafficLayer: new () => GMTrafficLayer;
}

// Maps the GoogleMapType enum name strings from the Android bridge to the
// Google Maps JS API map type id strings.
export const MAP_TYPE_IDS: Record<string, string> = {
    ROADMAP: "roadmap",
    SATELLITE: "satellite",
    HYBRID: "hybrid",
    TERRAIN: "terrain",
};
