// Site identity and navigation. The canonical origin, base path and repository
// URL live in ../site.base.json (astro.config reads them too).
import dashboardLight from "../../app/src/test/screenshots/dashboard-head-unit-853x512.png";
import siteBase from "../site.base.json";

export interface SiteConfig {
    name: string;
    title: string;
    description: string;
    /** Default social-card image (an astro:assets URL or a public/ path). */
    ogImage: string;
    /** BCP47 language tag for <html lang>. */
    lang: string;
    /** og:locale value (language_REGION, e.g. en_US). */
    ogLocale: string;
    theme: {
        defaultColorMode: "light" | "dark" | "system";
        showThemeToggle: boolean;
    };
    nav: {
        main: Array<{
            name: string;
            href: string;
            /** Path prefix under which this item counts as current, when wider than its own href (see lib/nav.ts#isNavItemActive). */
            section?: string;
        }>;
    };
    footer: { links: Array<{ name: string; href: string }> };
    repository: string;
    /** Dated stable release: the primary, install-this download. */
    stableRelease: string;
    /** Rolling nightly prerelease: the secondary, changes-often build. */
    nightlyRelease: string;
}

const { repository } = siteBase;
const nightlyRelease = `${repository}/releases/tag/nightly`;

const siteConfig: SiteConfig = {
    name: "Femto Car Launcher",
    title: "Femto Car Launcher — a glanceable Android home launcher for in-car displays",
    description:
        "A glanceable Android home launcher for in-car displays: live map, driving data, weather, calendar and media on one screen, built for aftermarket AI boxes, Android head units and car-mounted phones.",
    // The committed screenshot-test golden is the canonical dashboard look, so
    // it doubles as the social card; CI verifies the PNG against the code on
    // every pull request.
    ogImage: dashboardLight.src,
    lang: "en",
    ogLocale: "en_US",
    theme: {
        defaultColorMode: "system",
        showThemeToggle: true,
    },
    nav: {
        main: [
            { name: "Home", href: "/" },
            {
                name: "Features",
                href: "/features/live-map/",
                section: "/features/",
            },
            { name: "Catalog", href: "/catalog/" },
            { name: "Settings", href: "/settings/" },
            { name: "Install", href: "/install/" },
        ],
    },
    footer: {
        links: [
            { name: "Source on GitHub", href: repository },
            { name: "Nightly build", href: nightlyRelease },
            { name: "Privacy Policy", href: "/privacy/" },
            { name: "Terms of Service", href: "/terms/" },
        ],
    },
    repository,
    stableRelease: `${repository}/releases/latest`,
    nightlyRelease,
};

export default siteConfig;
