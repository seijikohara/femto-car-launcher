import { describe, expect, it } from "vitest";
import { classifyHref, withBaseOf, type HrefKind } from "./url";

// What the browser's URL parser does with each string is the contract:
// `classifyHref` must never call a value "relative" or "absolute" when the
// browser would read it as a scheme or another origin.
const classifications: readonly (readonly [string, HrefKind])[] = [
    // another origin
    ["https://example.com/x", "external"],
    ["http://example.com", "external"],
    ["HTTPS://example.com", "external"],
    ["//example.com/x", "external"],
    ["\\\\example.com", "external"],
    ["/\\example.com", "external"],
    ["\\/example.com", "external"],
    // an http(s) scheme split by a character the URL parser drops
    ["ht\ttps://example.com", "external"],
    // mail and phone
    ["mailto:someone@example.com", "contact"],
    ["MAILTO:someone@example.com", "contact"],
    ["tel:+15555550100", "contact"],
    // the current document
    ["#top", "anchor"],
    ["#", "anchor"],
    // root-relative; the colon sits after a slash, so it is not a scheme
    ["/", "absolute"],
    ["/features/", "absolute"],
    ["/a:b", "absolute"],
    ["/features/?tab=a:b#c:d", "absolute"],
    // resolved against the current page
    ["", "relative"],
    ["page.html", "relative"],
    ["./page.html", "relative"],
    ["../page.html", "relative"],
    ["?q=1", "relative"],
    ["dir/a:b", "relative"],
    ["page.html?next=a:b", "relative"],
    // not a scheme: empty, starts with a digit, or holds a space
    [":foo", "relative"],
    ["1abc:foo", "relative"],
    ["Notes 2024: draft.html", "relative"],
    // any other scheme
    ["javascript:alert(1)", "unsafe"],
    ["JavaScript:alert(1)", "unsafe"],
    ["data:text/html,<p>x</p>", "unsafe"],
    ["vbscript:msgbox(1)", "unsafe"],
    ["ftp://example.com/file", "unsafe"],
    ["blob:https://example.com/id", "unsafe"],
    // tab, CR and LF inside the scheme are dropped by the URL parser
    ["java\tscript:alert(1)", "unsafe"],
    ["java\nscript:alert(1)", "unsafe"],
    ["java\rscript:alert(1)", "unsafe"],
    // leading and trailing C0 controls and spaces are dropped as well
    ["  javascript:alert(1)", "unsafe"],
    ["\u0001javascript:alert(1)", "unsafe"],
    ["javascript:alert(1)  ", "unsafe"],
    [" /features/ ", "absolute"],
    ["\u0000/features/", "absolute"],
    [" https://example.com ", "external"],
    ["\t//example.com", "external"],
    [" #top ", "anchor"],
    [" page.html ", "relative"],
    // a no-break space is not C0, so it stays and the value is a relative path
    ["\xa0javascript:alert(1)", "relative"],
    // a NUL inside the scheme is not dropped either
    ["java\u0000script:alert(1)", "relative"],
];

describe("classifyHref", () => {
    it.each(classifications)("classifies %j as %s", (href, kind) => {
        expect(classifyHref(href)).toBe(kind);
    });

    // KNOWN GAP, pinned as today's behaviour rather than fixed here: the URL
    // parser also drops a tab, CR or LF between the two slashes, so a browser
    // reads `/<TAB>/example.com` as `//example.com`, another origin. The
    // classifier only looks for the two slashes side by side and answers
    // "absolute". `withBaseOf` still prefixes it (the result stays on the
    // site), but `Button.astro` would not flag the link as external.
    it("does not see a protocol-relative URL whose slashes are split by a tab", () => {
        expect(classifyHref("/\t/example.com")).toBe("absolute");
        expect(classifyHref("/\n/example.com")).toBe("absolute");
    });
});

describe("withBaseOf", () => {
    const base = "/femto-car-launcher/";
    const bareBase = "/femto-car-launcher";

    it("prefixes a root-relative path, whether the base ends in a slash or not", () => {
        expect(withBaseOf(base, "/features/")).toBe(
            "/femto-car-launcher/features/",
        );
        expect(withBaseOf(bareBase, "/features/")).toBe(
            "/femto-car-launcher/features/",
        );
        expect(withBaseOf(base, "/")).toBe("/femto-car-launcher/");
        expect(withBaseOf(bareBase, "/")).toBe("/femto-car-launcher/");
    });

    it("keeps the query and the fragment of a prefixed path", () => {
        expect(withBaseOf(base, "/catalog/?rows=scale#top")).toBe(
            "/femto-car-launcher/catalog/?rows=scale#top",
        );
    });

    it("returns a path unchanged when the base is the site root", () => {
        expect(withBaseOf("/", "/features/")).toBe("/features/");
        expect(withBaseOf("", "/features/")).toBe("/features/");
    });

    it("leaves an already prefixed path alone, with or without a trailing slash", () => {
        expect(withBaseOf(base, "/femto-car-launcher/features/")).toBe(
            "/femto-car-launcher/features/",
        );
        expect(withBaseOf(bareBase, "/femto-car-launcher/features/")).toBe(
            "/femto-car-launcher/features/",
        );
        expect(withBaseOf(base, "/femto-car-launcher/")).toBe(
            "/femto-car-launcher/",
        );
        expect(withBaseOf(base, "/femto-car-launcher")).toBe(
            "/femto-car-launcher",
        );
    });

    it("prefixes a path that only starts with the same characters as the base", () => {
        expect(withBaseOf(base, "/femto-car-launcher-extra/x")).toBe(
            "/femto-car-launcher/femto-car-launcher-extra/x",
        );
    });

    it("is idempotent", () => {
        for (const path of ["/", "/features/", "/a/b?c=d#e", " /features/ "]) {
            const once = withBaseOf(base, path);
            expect(withBaseOf(base, once)).toBe(once);
        }
    });

    it("trims the whitespace around a root-relative path before prefixing", () => {
        expect(withBaseOf(base, " /features/ ")).toBe(
            "/femto-car-launcher/features/",
        );
        expect(withBaseOf(base, "\t/features/\n")).toBe(
            "/femto-car-launcher/features/",
        );
        expect(withBaseOf(base, " /femto-car-launcher/features/ ")).toBe(
            "/femto-car-launcher/features/",
        );
    });

    it("returns every other kind of value exactly as given, whitespace included", () => {
        for (const path of [
            "",
            "https://example.com/x",
            "//example.com/x",
            "\\\\example.com",
            "#top",
            "mailto:someone@example.com",
            "tel:+15555550100",
            "page.html",
            "../page.html",
            "?q=1",
            // `withBaseOf` prefixes; it does not sanitize an unsafe scheme.
            "javascript:alert(1)",
            " https://example.com ",
            " page.html ",
        ]) {
            expect(withBaseOf(base, path)).toBe(path);
        }
    });
});
