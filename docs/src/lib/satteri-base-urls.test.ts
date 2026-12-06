import { markdownToHtml, mdxToJs } from "satteri";
import { describe, expect, it } from "vitest";
import satteriBaseUrls from "./satteri-base-urls";

const base = "/femto-car-launcher/";

// Runs the real satteri pipeline rather than calling `visit` with a fake
// HastVisitorContext, as satteri-repo-links.test.ts does: the plugin is then
// exercised through the same context Astro gives it.
const render = async (markdown: string, pluginBase = base) => {
    const { html } = await markdownToHtml(markdown, {
        hastPlugins: [satteriBaseUrls(pluginBase)],
    });
    return html;
};

describe("satteriBaseUrls", () => {
    it("prefixes the href of a link and the src of an image", async () => {
        const html = await render("[Features](/features/) ![Logo](/logo.svg)");
        expect(html).toContain(
            '<a href="/femto-car-launcher/features/">Features</a>',
        );
        expect(html).toContain(
            '<img src="/femto-car-launcher/logo.svg" alt="Logo">',
        );
    });

    it("keeps the query and the fragment of a prefixed link", async () => {
        const html = await render("[Catalog](/catalog/?rows=scale#top)");
        expect(html).toContain(
            '<a href="/femto-car-launcher/catalog/?rows=scale#top">Catalog</a>',
        );
    });

    it("accepts a base with and without a trailing slash", async () => {
        const withSlash = await render("[a](/features/)", "/b/");
        const withoutSlash = await render("[a](/features/)", "/b");
        expect(withSlash).toContain('<a href="/b/features/">a</a>');
        expect(withoutSlash).toContain('<a href="/b/features/">a</a>');
    });

    it("leaves a link alone when the base is the site root", async () => {
        const html = await render("[a](/features/)", "/");
        expect(html).toContain('<a href="/features/">a</a>');
    });

    it("leaves external, protocol-relative, anchor, contact and relative links exactly as written", async () => {
        const html = await render(
            [
                "[external](https://example.com/x)",
                "[protocol](//example.com/x)",
                "[anchor](#top)",
                "[mail](mailto:someone@example.com)",
                "[phone](tel:+15555550100)",
                "[sibling](page/)",
                "[parent](../page/)",
            ].join(" "),
        );
        for (const href of [
            "https://example.com/x",
            "//example.com/x",
            "#top",
            "mailto:someone@example.com",
            "tel:+15555550100",
            "page/",
            "../page/",
        ]) {
            expect(html).toContain(`<a href="${href}">`);
        }
        expect(html).not.toContain("/femto-car-launcher");
    });

    it("does not prefix an already prefixed link twice", async () => {
        const html = await render(
            "[page](/femto-car-launcher/features/) [home](/femto-car-launcher/) [bare](/femto-car-launcher)",
        );
        expect(html).toContain('<a href="/femto-car-launcher/features/">');
        expect(html).toContain('<a href="/femto-car-launcher/">');
        expect(html).toContain('<a href="/femto-car-launcher">');
        expect(html).not.toContain("/femto-car-launcher/femto-car-launcher");
    });

    it("prefixes a link whose path only starts with the characters of the base", async () => {
        const html = await render("[a](/femto-car-launcher-extra/x/)");
        expect(html).toContain(
            '<a href="/femto-car-launcher/femto-car-launcher-extra/x/">',
        );
    });

    // Documented in the plugin's docstring: Sätteri keeps raw HTML as a raw
    // node, so no attribute inside it is ever visited.
    it("leaves raw HTML in the body alone", async () => {
        const html = await render(
            '<a href="/raw/">raw</a>\n\n<video poster="/poster.png" src="/clip.mp4"></video>',
        );
        expect(html).toContain('<a href="/raw/">raw</a>');
        expect(html).toContain(
            '<video poster="/poster.png" src="/clip.mp4"></video>',
        );
    });

    it("prefixes Markdown links and images in an MDX body", async () => {
        const { code } = await mdxToJs("[a](/features/) ![b](/logo.svg)", {
            hastPlugins: [satteriBaseUrls(base)],
        });
        expect(code).toContain('href: "/femto-car-launcher/features/"');
        expect(code).toContain('src: "/femto-car-launcher/logo.svg"');
    });

    // KNOWN GAP, pinned as today's behaviour rather than fixed here: the
    // `element` visitor never sees a hand-written JSX element in an MDX body
    // (it is an `mdxJsx*` node, not an `element`), so the plugin's
    // URL_ATTRIBUTES entries beyond Markdown's own `a[href]` and `img[src]`
    // (`video[poster]`, `source[src]`, …) have no effect there, and the
    // docstring's "elements an MDX body can render directly" does not hold
    // for the real pipeline.
    it("leaves a hand-written JSX element in an MDX body alone", async () => {
        const { code } = await mdxToJs(
            '<a href="/x/">x</a>\n\n<video poster="/poster.png" src="/clip.mp4"></video>',
            { hastPlugins: [satteriBaseUrls(base)] },
        );
        expect(code).toContain('href: "/x/"');
        expect(code).toContain('poster: "/poster.png"');
        expect(code).toContain('src: "/clip.mp4"');
    });
});
