import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
    needsInitialCleanup,
    probe,
    resolveInitialChannel,
    withChannelParam,
    type Channel,
    type Resolution,
} from "./channels";
import { Controls, SingleToggleGroup } from "./Controls";
import { Lightbox } from "./Lightbox";
import type { SiteManifest } from "./manifest";
import {
    buildMatrix,
    caption,
    parseState,
    serializeState,
    type ViewState,
} from "./matrix";
import { isSiteManifest } from "./schema.ts";

interface Props {
    /** Non-empty; `channels[0]` is the default — selected when the URL names
     * no channel, an unrecognised one, or one whose probe (see the mount
     * effect below) fails. */
    channels: readonly Channel[];
}

type Status =
    | { kind: "loading" }
    | { kind: "missing" }
    | { kind: "error"; message: string }
    // channelId names which channel `manifest` was actually fetched from —
    // not necessarily the current selection. A switch only moves `state`
    // (below) to this shape once its own fetch resolves, so the label and
    // asset paths stay paired with whatever is genuinely on screen instead
    // of flashing the new channel's name over the previous one's data.
    | { kind: "ready"; manifest: SiteManifest; channelId: string };

// The fetch effect's own resolved shape: the "ready" branch carries the
// parsed initial ViewState alongside the manifest, so a shape-invalid
// manifest (parseState/buildMatrix throwing) is caught here and turned into
// an error status — never left as status "ready" with state stuck at null,
// which would render a silently blank island.
type FetchOutcome =
    | { kind: "missing" }
    | { kind: "error"; message: string }
    | {
          kind: "ready";
          manifest: SiteManifest;
          initialState: ViewState;
          channelId: string;
      };

// Every URL write of the viewer goes through here. Astro's ClientRouter keeps
// {index, scrollX, scrollY} in history.state and ignores popstate when that
// state is null, so passing it through (instead of null) keeps the Back
// button working site-wide after any viewer interaction.
const replaceSearch = (query: string): void => {
    window.history.replaceState(
        window.history.state,
        "",
        `${window.location.pathname}${query}`,
    );
};

/** The build-channel switch (Stable/Nightly/…); rendered only when more than
 * one channel actually probed as available (see the mount effect below). */
function BuildSwitch({
    channels,
    value,
    onChange,
}: {
    channels: readonly Channel[];
    value: string;
    onChange: (channelId: string) => void;
}) {
    return (
        <fieldset className="grid gap-1.5">
            <legend className="text-sm font-medium">Build</legend>
            <SingleToggleGroup
                label="Build"
                items={channels}
                value={value}
                onChange={onChange}
            />
        </fieldset>
    );
}

export default function CatalogViewer({ channels }: Props) {
    const defaultChannel = channels[0];
    const [status, setStatus] = useState<Status>({ kind: "loading" });
    const [state, setState] = useState<ViewState | null>(null);
    // Astro server-renders this island's initial HTML (client:load still
    // starts from a server pass) before any client hydrates it, and `status`
    // stays "loading" through that whole pass regardless of `resolution` — so
    // reading the real URL only on the client, once `window` exists, changes
    // nothing about that shared first paint and avoids a ReferenceError
    // server-side (same guard vitest.setup.ts uses for the jsdom/node split).
    const [resolution, setResolution] = useState<Resolution>(() =>
        typeof window === "undefined"
            ? { kind: "resolved", id: defaultChannel.id }
            : resolveInitialChannel(channels, window.location.search),
    );
    // Seeded with just the default: the switch stays hidden (it renders only
    // above one available channel) until the probe below proves a non-default
    // channel is actually reachable in this deploy.
    const [availableIds, setAvailableIds] = useState<ReadonlySet<string>>(
        () => new Set([defaultChannel.id]),
    );
    // The cell button that opened the lightbox: Lightbox's finalFocus
    // returns focus here on close, instead of Base UI's own default (the
    // trigger) — there is no Dialog.Trigger here, the cells open it via
    // plain state, so this ref is what tells Base UI where "back" is.
    const lastCell = useRef<HTMLElement | null>(null);

    const channelId = resolution.kind === "resolved" ? resolution.id : null;
    const loadedChannelId = status.kind === "ready" ? status.channelId : null;

    // Cleans a redundant `?channel=<default>` or an unrecognised `?channel=<id>`
    // off the URL on mount: resolveInitialChannel above already resolves both
    // to the default synchronously (this never changes what renders), so this
    // only keeps the address bar — and anything copied from it — from naming
    // a channel that was never really in play.
    useEffect(() => {
        if (!needsInitialCleanup(channels, window.location.search)) return;
        replaceSearch(
            withChannelParam(
                window.location.search,
                defaultChannel.id,
                defaultChannel.id,
            ),
        );
    }, [channels, defaultChannel.id]);

    // Probes every non-default channel once on mount: a HEAD 200 makes it
    // selectable, anything else (a failed nightly render, or a PR build that
    // imported no catalog at all) hides it. The default channel is never
    // probed — it is always offered, and its own fetch below reports its
    // "missing"/"error" status the normal way. A pending `?channel=` deep
    // link resolves here too: to the requested channel if it probed
    // reachable, else silently back to the default (URL included, so a
    // stale deep link does not keep pointing at content that no longer shows).
    useEffect(() => {
        let cancelled = false;
        // Fire-and-forget: probe() never rejects, and the result is applied
        // only while the effect is still mounted.
        void Promise.all(
            channels
                .slice(1)
                .map(
                    async (channel) =>
                        [channel.id, await probe(channel.manifestUrl)] as const,
                ),
        ).then((results) => {
            if (cancelled) return;
            const available = new Set<string>([defaultChannel.id]);
            for (const [id, ok] of results) if (ok) available.add(id);
            setAvailableIds(available);
            setResolution((previous) => {
                if (previous.kind !== "pending") return previous;
                if (available.has(previous.requestedId))
                    return { kind: "resolved", id: previous.requestedId };
                replaceSearch(
                    withChannelParam(
                        window.location.search,
                        defaultChannel.id,
                        defaultChannel.id,
                    ),
                );
                return { kind: "resolved", id: defaultChannel.id };
            });
        });
        return () => {
            cancelled = true;
        };
    }, [channels, defaultChannel.id]);

    // Fetches the resolved channel's manifest: on first resolution, and again
    // on every explicit switch (channelId changing is what drives a refetch).
    useEffect(() => {
        // Explicit `return undefined` (not a bare `return`): the fetching path
        // returns a cleanup, so every exit states what it returns.
        if (channelId === null) return undefined; // still waiting on the probe above
        const channel = channels.find(
            (candidate) => candidate.id === channelId,
        );
        if (channel === undefined) return undefined; // defensive; channelId always names a real channel
        let cancelled = false;
        // Fire-and-forget: every failure is caught below and reported through
        // `status`, and `cancelled` drops a result that lands after cleanup.
        void fetch(channel.manifestUrl)
            .then(async (response): Promise<FetchOutcome> => {
                if (response.status === 404) return { kind: "missing" };
                if (!response.ok)
                    return {
                        kind: "error",
                        message: `HTTP ${response.status}`,
                    };
                const manifest: unknown = await response.json();
                // Rejects a version mismatch and a malformed body alike.
                if (!isSiteManifest(manifest))
                    return {
                        kind: "error",
                        message:
                            "The catalog manifest has an unsupported format.",
                    };
                const initialState = parseState(
                    window.location.search,
                    manifest,
                );
                // Probes buildMatrix once so a manifest whose axes/entries
                // don't actually line up (e.g. no axes at all) throws HERE,
                // into the catch below, instead of later inside the
                // render-time useMemo with no status left to report it through.
                buildMatrix(manifest, initialState);
                return {
                    kind: "ready",
                    manifest,
                    initialState,
                    channelId: channel.id,
                };
            })
            .catch((error: unknown): FetchOutcome => ({
                kind: "error",
                message: error instanceof Error ? error.message : String(error),
            }))
            .then((outcome) => {
                if (cancelled) return;
                if (outcome.kind === "ready") {
                    setState(outcome.initialState);
                    setStatus({
                        kind: "ready",
                        manifest: outcome.manifest,
                        channelId: outcome.channelId,
                    });
                } else {
                    setStatus(outcome);
                }
            });
        return () => {
            cancelled = true;
        };
    }, [channelId, channels]);

    // The URL is the shareable form of the view: every state change rewrites
    // the query in place (no history entries — the back button leaves the page).
    const update = useCallback(
        (manifest: SiteManifest, next: ViewState) => {
            setState(next);
            // The matrix params are serialised against `manifest` (always
            // status.manifest, the one on screen), but the channel param
            // carries the selection (channelId), not the loaded channel: a
            // control touched after a switch but before its fetch lands
            // would otherwise drop the pending channel from the URL, and the
            // page would then show that channel's content under a URL that
            // names the previous one. When the selected manifest arrives,
            // the fetch effect re-validates these params against it through
            // parseState. channelId is never null here — the matrix only
            // renders once a resolved channel has loaded.
            replaceSearch(
                withChannelParam(
                    serializeState(next, manifest),
                    channelId ?? defaultChannel.id,
                    defaultChannel.id,
                ),
            );
        },
        [channelId, defaultChannel.id],
    );

    // Switches the displayed channel: the URL's non-channel params (rows,
    // cols, axis values, open) are left exactly as they are, so the fetch
    // effect's parseState(window.location.search, newManifest) call — the
    // same one every load already runs — re-validates the visitor's current
    // matrix selection against the new manifest per field, falling back only
    // where it no longer applies. Only offered for a channel already known
    // available (BuildSwitch renders one item per `availableIds`), so this
    // never itself needs to probe.
    const switchChannel = (nextId: string) => {
        if (nextId === channelId) return;
        setResolution({ kind: "resolved", id: nextId });
        replaceSearch(
            withChannelParam(window.location.search, nextId, defaultChannel.id),
        );
    };

    const matrix = useMemo(
        () =>
            status.kind === "ready" && state !== null
                ? buildMatrix(status.manifest, state)
                : null,
        [status, state],
    );

    if (status.kind === "loading")
        return (
            <output className="block text-muted-foreground">
                Loading the catalog…
            </output>
        );
    if (status.kind === "missing")
        return (
            <output className="block text-muted-foreground">
                This build carries no catalog. The published site renders the
                catalog on every push to main.
            </output>
        );
    if (status.kind === "error")
        return (
            <p role="alert">
                The catalog could not be loaded ({status.message}).
            </p>
        );
    if (state === null || matrix === null) return null;

    const { manifest } = status;
    // Tied to loadedChannelId (== status.channelId here — status.kind is
    // "ready"), not the raw `channelId` selection: a switch can be selected
    // before its fetch resolves, and `manifest`/`state` above are still the
    // previous channel's the whole time, so the label and asset paths below
    // must stay paired with the channel that actually produced them, not
    // jump ahead of the data and claim a channel whose content isn't shown
    // yet. loadedChannelId always names one of `channels` by construction,
    // the same way channelId does (see switchChannel below).
    const currentChannel =
        channels.find((channel) => channel.id === loadedChannelId) ??
        defaultChannel;
    const availableChannels = channels.filter((channel) =>
        availableIds.has(channel.id),
    );

    return (
        <div>
            <p className="mb-6 text-muted-foreground">
                {currentChannel.label} build, rendered from commit{" "}
                <code>{manifest.gitSha.slice(0, 7)}</code> on{" "}
                <time dateTime={manifest.generatedAt}>
                    {manifest.generatedAt.slice(0, 10)}
                </time>{" "}
                · {manifest.entries.length} renders
            </p>

            <div className="mb-8 flex flex-wrap items-end gap-6">
                {availableChannels.length > 1 && (
                    <BuildSwitch
                        channels={availableChannels}
                        // The switch itself follows the selection
                        // (channelId), not currentChannel — it presses the
                        // just-clicked item immediately, the same instant the
                        // URL updates, rather than waiting on that channel's
                        // fetch the way the label/images below deliberately do.
                        value={channelId ?? currentChannel.id}
                        onChange={switchChannel}
                    />
                )}
                <Controls manifest={manifest} state={state} update={update} />
            </div>

            <div className="relative overflow-x-auto">
                <table className="border-separate border-spacing-2">
                    <caption className="sr-only">
                        {matrix.rowAxis.label} by {matrix.colAxis.label}
                    </caption>
                    <thead>
                        <tr>
                            {/* The corner cell has no data value; its sr-only text names what the row headers below it mean. */}
                            <td>
                                <span className="sr-only">
                                    {matrix.rowAxis.label}
                                </span>
                            </td>
                            {matrix.colAxis.values.map((value) => (
                                <th
                                    key={value.id}
                                    scope="col"
                                    className="text-left text-sm font-semibold whitespace-nowrap text-muted-foreground"
                                >
                                    {value.label}
                                </th>
                            ))}
                        </tr>
                    </thead>
                    <tbody>
                        {matrix.rows.map((row) => (
                            <tr key={row.rowValue.id}>
                                <th
                                    scope="row"
                                    className="text-left text-sm font-semibold whitespace-nowrap text-muted-foreground"
                                >
                                    {row.rowValue.label}
                                </th>
                                {row.cells.map((cell) => {
                                    // A local binding keeps the null-check visible to the closures below.
                                    const entry = cell.entry;
                                    return (
                                        <td
                                            key={cell.colValue.id}
                                            className="align-top"
                                        >
                                            {entry === null ? (
                                                <span className="grid aspect-[5/3] w-60 max-w-[60vw] place-items-center rounded-md border border-dashed border-border text-muted-foreground">
                                                    {/* aria-label is name-prohibited on a role-less span; an sr-only text node names it instead. */}
                                                    <span aria-hidden="true">
                                                        —
                                                    </span>
                                                    <span className="sr-only">
                                                        not rendered
                                                    </span>
                                                </span>
                                            ) : (
                                                <button
                                                    type="button"
                                                    className="block cursor-zoom-in rounded-md border border-border bg-card focus-visible:outline-2 focus-visible:outline-ring"
                                                    aria-label={`Open ${caption(manifest, entry)}`}
                                                    onClick={(event) => {
                                                        lastCell.current =
                                                            event.currentTarget;
                                                        update(manifest, {
                                                            ...state,
                                                            open: entry.id,
                                                        });
                                                    }}
                                                >
                                                    <img
                                                        src={`${currentChannel.assetBase}${entry.thumb}`}
                                                        alt=""
                                                        width={entry.widthPx}
                                                        height={entry.heightPx}
                                                        loading="lazy"
                                                        decoding="async"
                                                        className="block w-60 max-w-[60vw] rounded-md"
                                                    />
                                                </button>
                                            )}
                                        </td>
                                    );
                                })}
                            </tr>
                        ))}
                    </tbody>
                </table>
            </div>

            <Lightbox
                manifest={manifest}
                state={state}
                update={update}
                assetBase={currentChannel.assetBase}
                returnFocusTo={lastCell}
            />
        </div>
    );
}
