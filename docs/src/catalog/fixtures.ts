// Test support for the catalog tests (matrix.test.ts, CatalogViewer.test.tsx
// and scripts/import-catalog.test.ts). The Vitest include does not match this
// file and no site code imports it, so it never reaches the bundle.
//
// The builders hold only what a manifest needs to be well-formed. A test that
// asserts on a value (a git SHA, an entry's size, a channel's asset path)
// passes that value in, so the assertion never rests on a default here.
import { screen, waitFor } from "@testing-library/react";
import type { UserEvent } from "@testing-library/user-event";
import { expect, vi } from "vitest";
import type { Channel } from "./channels";
import type { AxisValue, SiteEntry, SiteManifest } from "./manifest";
import { CATALOG_SCHEMA_VERSION } from "./schema";

export const value = (id: string, label = id): AxisValue => ({ id, label });

// An entry whose id joins its axis values with the generator's `__`, and whose
// images sit at `full/<id>.webp` and `thumb/<id>.webp`, the layout the import
// script writes. `values` keeps its key order, which is the id's part order.
export const entry = (
    values: Record<string, string>,
    overrides: Partial<SiteEntry> = {},
): SiteEntry => {
    const id = Object.values(values).join("__");
    return {
        id,
        widthDp: 800,
        heightDp: 480,
        values,
        full: `full/${id}.webp`,
        thumb: `thumb/${id}.webp`,
        widthPx: 800,
        heightPx: 480,
        ...overrides,
    };
};

// A manifest with no axes and no entries: a test names the axes and entries it
// reads, since those are what its assertions are about.
export const siteManifest = (
    overrides: Partial<SiteManifest> = {},
): SiteManifest => ({
    schemaVersion: CATALOG_SCHEMA_VERSION,
    generatedAt: "2026-09-20T12:00:00Z",
    gitSha: "abc1234",
    axes: [],
    entries: [],
    ...overrides,
});

interface StubResponse {
    ok: boolean;
    status: number;
    body?: unknown;
}

const served = (body: SiteManifest): StubResponse => ({
    ok: true,
    status: 200,
    body,
});

// What the nightly channel's requests get:
//   "missing"    the HEAD probe answers 404, so the channel is hidden
//   "probe-only" the probe answers 200 and no GET for the manifest is expected
//   a manifest   the probe answers 200 and the GET serves it
//   a Promise    the probe answers 200 and the GET stays pending until the
//                test resolves the Promise, to observe the state mid-switch
export type NightlyStub =
    | "missing"
    | "probe-only"
    | SiteManifest
    | Promise<SiteManifest>;

// Stubs `fetch` per method and URL ("<METHOD> <url>"): the stable manifest
// GET, then the nightly probe and GET as `nightly` says. A request nothing
// lists throws, so a test only sees the calls it expects. Leave `stable` out
// for a test that must not fetch the stable manifest at all.
export const stubChannels = (
    channels: { stable: Channel; nightly: Channel },
    stub: { stable?: SiteManifest; nightly: NightlyStub },
) => {
    const responses: Record<string, StubResponse | Promise<StubResponse>> = {};
    if (stub.stable) {
        responses[`GET ${channels.stable.manifestUrl}`] = served(stub.stable);
    }
    const nightlyUrl = channels.nightly.manifestUrl;
    if (stub.nightly === "missing") {
        responses[`HEAD ${nightlyUrl}`] = { ok: false, status: 404 };
    } else {
        responses[`HEAD ${nightlyUrl}`] = { ok: true, status: 200 };
        if (stub.nightly instanceof Promise) {
            responses[`GET ${nightlyUrl}`] = stub.nightly.then(served);
        } else if (stub.nightly !== "probe-only") {
            responses[`GET ${nightlyUrl}`] = served(stub.nightly);
        }
    }
    vi.stubGlobal(
        "fetch",
        vi.fn(async (url: string, init?: RequestInit) => {
            const key = `${init?.method ?? "GET"} ${url}`;
            // `await` on a plain value resolves to it at once, so a Promise
            // response stays pending exactly as long as its test holds it.
            const response = await responses[key];
            if (response === undefined) {
                throw new Error(`stubChannels: unexpected request ${key}`);
            }
            return {
                ok: response.ok,
                status: response.status,
                json: async () => response.body,
            };
        }),
    );
};

// The nightly switch item appears once its HEAD probe settles, a turn after
// the manifest fetch, so the click waits for it.
export const openNightly = async (user: UserEvent) => {
    await waitFor(() =>
        expect(screen.getByRole("button", { name: "Nightly" })).toBeTruthy(),
    );
    await user.click(screen.getByRole("button", { name: "Nightly" }));
};
