import { afterEach, describe, expect, it, vi } from "vitest";
import {
    needsInitialCleanup,
    probe,
    resolveInitialChannel,
    withChannelParam,
    type Channel,
} from "./channels";

const channel = (id: string): Channel => ({
    id,
    label: id,
    manifestUrl: `/b/catalog/${id}/manifest.json`,
    assetBase: `/b/catalog/${id}/`,
});

const channels = [channel("stable"), channel("nightly")];

afterEach(() => {
    vi.unstubAllGlobals();
});

describe("probe", () => {
    it("sends a HEAD request and reports a 2xx response as reachable", async () => {
        const fetchMock = vi.fn(async () => ({ ok: true }));
        vi.stubGlobal("fetch", fetchMock);
        await expect(probe("/b/catalog/nightly/manifest.json")).resolves.toBe(
            true,
        );
        expect(fetchMock).toHaveBeenCalledWith(
            "/b/catalog/nightly/manifest.json",
            { method: "HEAD" },
        );
    });

    it("reports a non-2xx response as unreachable", async () => {
        vi.stubGlobal(
            "fetch",
            vi.fn(async () => ({ ok: false })),
        );
        await expect(probe("/b/catalog/nightly/manifest.json")).resolves.toBe(
            false,
        );
    });

    it("reports a rejected fetch as unreachable instead of throwing", async () => {
        vi.stubGlobal(
            "fetch",
            vi.fn(async () => {
                throw new TypeError("network down");
            }),
        );
        await expect(probe("/b/catalog/nightly/manifest.json")).resolves.toBe(
            false,
        );
    });
});

describe("resolveInitialChannel", () => {
    it("resolves to the default channel when the URL names none", () => {
        expect(resolveInitialChannel(channels, "?rows=scale")).toEqual({
            kind: "resolved",
            id: "stable",
        });
    });

    it("resolves a redundant ?channel=<default> to the default", () => {
        expect(resolveInitialChannel(channels, "?channel=stable")).toEqual({
            kind: "resolved",
            id: "stable",
        });
    });

    it("leaves a configured non-default channel pending its probe", () => {
        expect(resolveInitialChannel(channels, "?channel=nightly")).toEqual({
            kind: "pending",
            requestedId: "nightly",
        });
    });

    it("resolves an id that names no configured channel to the default", () => {
        expect(resolveInitialChannel(channels, "?channel=beta")).toEqual({
            kind: "resolved",
            id: "stable",
        });
    });
});

describe("needsInitialCleanup", () => {
    it("keeps a URL that names no channel", () => {
        expect(needsInitialCleanup(channels, "?rows=scale")).toBe(false);
    });

    it("keeps a configured non-default channel for its probe to decide", () => {
        expect(needsInitialCleanup(channels, "?channel=nightly")).toBe(false);
    });

    it("drops a redundant ?channel=<default>", () => {
        expect(needsInitialCleanup(channels, "?channel=stable")).toBe(true);
    });

    it("drops an id that names no configured channel", () => {
        expect(needsInitialCleanup(channels, "?channel=beta")).toBe(true);
    });
});

describe("withChannelParam", () => {
    it("sets a non-default channel and keeps the other params in order", () => {
        expect(
            withChannelParam("?rows=scale&open=a__b", "nightly", "stable"),
        ).toBe("?rows=scale&open=a__b&channel=nightly");
    });

    it("replaces an existing channel in place", () => {
        expect(
            withChannelParam("?channel=stable&rows=scale", "nightly", "stable"),
        ).toBe("?channel=nightly&rows=scale");
    });

    it("removes the channel for the default and keeps the other params", () => {
        expect(
            withChannelParam("?rows=scale&channel=nightly", "stable", "stable"),
        ).toBe("?rows=scale");
    });

    it("returns an empty string when no param is left", () => {
        expect(withChannelParam("?channel=nightly", "stable", "stable")).toBe(
            "",
        );
    });
});
