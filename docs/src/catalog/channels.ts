// The catalog viewer's build channels: which one a URL selects, whether a
// channel's manifest is reachable, and the `channel` query parameter. Pure
// apart from probe()'s fetch. The mount effect and the fetch effect named in
// the comments below are CatalogViewer.tsx's.

export interface Channel {
    /** Stable identifier; also the `?channel=` URL value for a non-default channel. */
    id: string;
    /** Toggle-item label, e.g. "Stable" / "Nightly". */
    label: string;
    /** Base-prefixed URL of that channel's manifest.json. */
    manifestUrl: string;
    /** Base-prefixed URL prefix the manifest's `full`/`thumb` paths hang off. */
    assetBase: string;
}

// Which channel is showing: "pending" while a `?channel=` deep link to a
// non-default channel waits on that channel's own probe (see the mount
// effect) to know whether to honour it or fall back to the default. The
// default channel is never "pending" — it needs no probe.
export type Resolution =
    | { kind: "resolved"; id: string }
    | { kind: "pending"; requestedId: string };

export const probe = async (manifestUrl: string): Promise<boolean> => {
    try {
        const response = await fetch(manifestUrl, { method: "HEAD" });
        return response.ok;
    } catch {
        return false;
    }
};

export const resolveInitialChannel = (
    channels: readonly Channel[],
    search: string,
): Resolution => {
    const defaultId = channels[0].id;
    const requestedId = new URLSearchParams(search).get("channel");
    if (requestedId === null || requestedId === defaultId)
        return { kind: "resolved", id: defaultId };
    // An id that names no configured channel is never a valid deep link
    // (nothing to probe), so it resolves to the default immediately instead
    // of waiting on the mount effect.
    return channels.some((channel) => channel.id === requestedId)
        ? { kind: "pending", requestedId }
        : { kind: "resolved", id: defaultId };
};

// Whether the initial `?channel=` param (if any) should be dropped from the
// URL: true for a redundant `?channel=<default>` or an id naming no
// configured channel — resolveInitialChannel above resolves both of those to
// the default synchronously, so only the address bar is left stale. A valid
// non-default id is left alone here; if its probe later fails, the mount
// effect below cleans that one up itself, through the same withChannelParam.
export const needsInitialCleanup = (
    channels: readonly Channel[],
    search: string,
): boolean => {
    const requestedId = new URLSearchParams(search).get("channel");
    if (requestedId === null) return false;
    return (
        requestedId === channels[0].id ||
        !channels.some((channel) => channel.id === requestedId)
    );
};

// Sets or clears only the `channel` key of a query string, leaving the
// matrix params (rows/cols/axis values/open) exactly as they are — the fetch
// effect re-derives those against whichever manifest ends up loaded via
// parseState, so this never needs the manifest itself.
export const withChannelParam = (
    search: string,
    channelId: string,
    defaultId: string,
): string => {
    const params = new URLSearchParams(search);
    if (channelId === defaultId) params.delete("channel");
    else params.set("channel", channelId);
    const query = params.toString();
    return query ? `?${query}` : "";
};
