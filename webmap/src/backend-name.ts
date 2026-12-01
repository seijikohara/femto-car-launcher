// Backend selection for the single map entry page: the host loads
// index.html?backend=<name> (see mapPageUrl in LiveMapWebView.kt — the value set
// is a compatibility contract with the MapBackend enum). Pure and
// DOM-independent so it is unit-testable.
const MAP_BACKENDS = ["osm", "googlemaps"] as const;

export type MapBackendName = (typeof MAP_BACKENDS)[number];

// Resolve the ?backend= query parameter; anything missing or unknown falls
// back to OSM (the keyless default — also what `vp dev` serves with a bare
// URL).
export function resolveBackend(search: string): MapBackendName {
    const raw = new URLSearchParams(search).get("backend") ?? "";
    return isMapBackendName(raw) ? raw : "osm";
}

function isMapBackendName(value: string): value is MapBackendName {
    return MAP_BACKENDS.some((name) => name === value);
}
