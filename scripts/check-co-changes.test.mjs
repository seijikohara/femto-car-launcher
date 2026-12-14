// Unit tests for the co-change rule engine and the rules file it reads.
// Run with: node --test scripts/

import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, test } from "node:test";

import {
    evaluate,
    findWaivers,
    globToRegExp,
    hostsIn,
    parseDiff,
    report,
    trailerFor,
    validateRules,
} from "./check-co-changes.mjs";

const { rules } = JSON.parse(readFileSync(new URL("../.github/co-change-rules.json", import.meta.url), "utf8"));

// A change as the engine sees it. `lines` maps a path to its added and removed lines; a file
// listed in `files` without lines changed none that the rules read (a binary, a deletion).
const change = ({ files = [], lines = {}, messages = [], knownHosts = [] } = {}) => ({
    files,
    lines: new Map(Object.entries(lines).map(([path, diff]) => [path, { added: [], removed: [], ...diff }])),
    messages,
    hostKnown: (host) => knownHosts.includes(host),
});

const resultOf = (id, input) => evaluate(rules, change(input)).find((result) => result.rule.id === id);

describe("globToRegExp", () => {
    test("a single star stays within one path segment", () => {
        assert.ok(globToRegExp("webmap/src/*.ts").test("webmap/src/main.ts"));
        assert.ok(!globToRegExp("webmap/src/*.ts").test("webmap/src/backends/osm.ts"));
    });

    test("a double star spans segments, including none", () => {
        const glob = globToRegExp("app/src/main/java/**/ui/settings/**");
        assert.ok(glob.test("app/src/main/java/io/github/seijikohara/femto/ui/settings/SettingsScreen.kt"));
        assert.ok(globToRegExp("**/AndroidManifest.xml").test("AndroidManifest.xml"));
        assert.ok(globToRegExp("**/AndroidManifest.xml").test("app/src/main/AndroidManifest.xml"));
    });

    test("dots and other regex characters match literally", () => {
        assert.ok(globToRegExp("README.md").test("README.md"));
        assert.ok(!globToRegExp("README.md").test("READMExmd"));
    });
});

describe("parseDiff", () => {
    test("collects added and removed lines per file and skips the file headers", () => {
        const diff = [
            "diff --git a/app/src/main/AndroidManifest.xml b/app/src/main/AndroidManifest.xml",
            "index 1111111..2222222 100644",
            "--- a/app/src/main/AndroidManifest.xml",
            "+++ b/app/src/main/AndroidManifest.xml",
            "@@ -3,0 +4 @@",
            '+    <uses-permission android:name="android.permission.CAMERA" />',
            "diff --git a/README.md b/README.md",
            "--- a/README.md",
            "+++ b/README.md",
            "@@ -1 +1 @@",
            "--- a removed Markdown rule",
            "+++ an added line that looks like a header",
        ].join("\n");
        const files = parseDiff(diff);

        assert.deepEqual(files.get("app/src/main/AndroidManifest.xml"), {
            added: ['    <uses-permission android:name="android.permission.CAMERA" />'],
            removed: [],
        });
        assert.deepEqual(files.get("README.md"), {
            added: ["++ an added line that looks like a header"],
            removed: ["-- a removed Markdown rule"],
        });
    });
});

describe("hostsIn", () => {
    test("names the https hosts of a code line, lower-cased", () => {
        assert.deepEqual(hostsIn('const URL = "https://API.Example-Weather.io/v1?x=1";'), ["api.example-weather.io"]);
    });

    test("ignores comment lines, reserved example hosts and placeholders", () => {
        assert.deepEqual(hostsIn("// see https://developer.android.com/guide"), []);
        assert.deepEqual(hostsIn(" * https://kotlinlang.org/docs/"), []);
        assert.deepEqual(hostsIn('hint = "https://tiles.example.com"'), []);
        assert.deepEqual(hostsIn("fetch(`https://${host}/style.json`)"), []);
    });
});

describe("findWaivers", () => {
    test("reads a reason from any line of any message", () => {
        const messages = ["fix: a\n\nBody.\n\nDocs-Impact: none (internal refactor)\n", "chore: b"];
        assert.deepEqual(findWaivers(messages, "Docs-Impact"), { reasons: ["internal refactor"], empty: 0 });
    });

    test("does not count a trailer without a reason", () => {
        const messages = ["fix: a\n\nDocs-Impact: none\n", "fix: b\n\nDocs-Impact: none ( )\n"];
        assert.deepEqual(findWaivers(messages, "Docs-Impact"), { reasons: [], empty: 2 });
    });

    test("ignores another key", () => {
        assert.deepEqual(findWaivers(["Privacy-Impact: none (x)"], "Docs-Impact"), { reasons: [], empty: 0 });
    });
});

describe("validateRules", () => {
    test("accepts the committed rules file", () => {
        assert.deepEqual(validateRules(rules), []);
    });

    test("rejects a rule without require, a duplicate id and a bad side", () => {
        const errors = validateRules([
            { id: "a", reason: "r", when: [{ paths: ["x"] }], require: [] },
            { id: "a", reason: "r", when: [{ paths: ["x"], lines: { pattern: "y", side: "removed" } }], require: ["z"] },
        ]);
        assert.deepEqual(errors, [
            "a: require needs a glob",
            "a: duplicate id",
            'a: lines.side must be "added" or "both"',
        ]);
    });
});

describe("permission-audit-log", () => {
    const manifest = "app/src/main/AndroidManifest.xml";

    test("fires on an added permission without the audit log", () => {
        const result = resultOf("permission-audit-log", {
            files: [manifest],
            lines: { [manifest]: { added: ['<uses-permission android:name="android.permission.CAMERA" />'] } },
        });
        assert.equal(result.met, false);
    });

    test("fires on a removed permission too", () => {
        const result = resultOf("permission-audit-log", {
            files: [manifest],
            lines: { [manifest]: { removed: ['<uses-permission android:name="android.permission.CAMERA" />'] } },
        });
        assert.equal(result.met, false);
    });

    test("is met when the audit log changes", () => {
        const result = resultOf("permission-audit-log", {
            files: [manifest, ".claude/rules/permissions.md"],
            lines: { [manifest]: { added: ['<uses-permission android:name="android.permission.CAMERA" />'] } },
        });
        assert.equal(result.met, true);
    });

    test("cannot be waived", () => {
        const result = resultOf("permission-audit-log", {
            files: [manifest],
            lines: { [manifest]: { added: ["<uses-permission android:name=\"x\" />"] } },
            messages: ["Docs-Impact: none (x)\nPermission-Impact: none (x)"],
        });
        assert.equal(result.met, false);
    });

    test("ignores a manifest change that touches no permission", () => {
        const result = resultOf("permission-audit-log", {
            files: [manifest],
            lines: { [manifest]: { added: ['<activity android:name=".MainActivity" />'] } },
        });
        assert.equal(result.hits.length, 0);
    });
});

describe("settings-reference", () => {
    const section = "app/src/main/java/io/github/seijikohara/femto/ui/settings/components/MapSection.kt";
    const strings = "app/src/main/res/values/strings.xml";

    test("fires on Settings UI code without the settings page", () => {
        assert.equal(resultOf("settings-reference", { files: [section] }).met, false);
    });

    test("fires on a settings string", () => {
        const result = resultOf("settings-reference", {
            files: [strings],
            lines: { [strings]: { added: ['    <string name="settings_map_tilt">Map tilt</string>'] } },
        });
        assert.equal(result.met, false);
    });

    test("ignores a string outside Settings", () => {
        const result = resultOf("settings-reference", {
            files: [strings],
            lines: { [strings]: { added: ['    <string name="music_playing_next">Playing next</string>'] } },
        });
        assert.equal(result.hits.length, 0);
    });

    test("is met by the settings page or a Docs-Impact trailer with a reason", () => {
        assert.equal(
            resultOf("settings-reference", { files: [section, "docs/src/content/pages/settings.mdx"] }).met,
            true,
        );
        const waived = resultOf("settings-reference", {
            files: [section],
            messages: ["refactor: x\n\nDocs-Impact: none (splits a file, no row changes)"],
        });
        assert.equal(waived.met, true);
        assert.equal(waived.waivedBy, "splits a file, no row changes");
    });

    test("is not met by another docs page", () => {
        const result = resultOf("settings-reference", {
            files: [section, "docs/src/content/features/live-map.mdx"],
        });
        assert.equal(result.met, false);
    });
});

describe("feature-docs", () => {
    test("fires on UI code, the manifest and the map page, without docs", () => {
        for (const path of [
            "app/src/main/java/io/github/seijikohara/femto/ui/home/HomeScreen.kt",
            "app/src/main/AndroidManifest.xml",
            "webmap/src/route.ts",
        ]) {
            assert.equal(resultOf("feature-docs", { files: [path] }).met, false, path);
        }
    });

    test("ignores data code, tests and webmap tests", () => {
        for (const path of [
            "app/src/main/java/io/github/seijikohara/femto/data/weather/WeatherRepository.kt",
            "app/src/test/java/io/github/seijikohara/femto/ui/home/HomeScreenTest.kt",
            "webmap/src/route.test.ts",
            "webmap/src/testing/fake-map.ts",
            "app/src/main/res/values-de/strings.xml",
        ]) {
            assert.equal(resultOf("feature-docs", { files: [path] }).hits.length, 0, path);
        }
    });

    test("is met by any docs content or the README", () => {
        const ui = "app/src/main/java/io/github/seijikohara/femto/ui/home/HomeScreen.kt";
        assert.equal(resultOf("feature-docs", { files: [ui, "docs/src/content/features/dock.mdx"] }).met, true);
        assert.equal(resultOf("feature-docs", { files: [ui, "README.md"] }).met, true);
    });
});

describe("privacy-hosts", () => {
    const source = "app/src/main/java/io/github/seijikohara/femto/data/weather/WeatherApi.kt";

    test("fires on a host the main sources did not name", () => {
        const result = resultOf("privacy-hosts", {
            files: [source],
            lines: { [source]: { added: ['private const val BASE = "https://api.new-weather.io/"'] } },
        });
        assert.equal(result.met, false);
        assert.deepEqual(result.hits, [{ path: source, hosts: ["api.new-weather.io"] }]);
    });

    test("ignores a host the main sources already named", () => {
        const result = resultOf("privacy-hosts", {
            files: [source],
            lines: { [source]: { added: ['private const val BASE = "https://api.met.no/"'] } },
            knownHosts: ["api.met.no"],
        });
        assert.equal(result.hits.length, 0);
    });

    test("ignores a removed host and a host in a test file", () => {
        const test = "webmap/src/route.test.ts";
        const result = resultOf("privacy-hosts", {
            files: [source, test],
            lines: {
                [source]: { removed: ['"https://api.gone.io/"'] },
                [test]: { added: ['"https://api.new-weather.io/"'] },
            },
        });
        assert.equal(result.hits.length, 0);
    });

    test("is met by PRIVACY.md or a Privacy-Impact trailer", () => {
        const input = {
            files: [source],
            lines: { [source]: { added: ['"https://api.new-weather.io/"'] } },
        };
        assert.equal(resultOf("privacy-hosts", { ...input, files: [source, "PRIVACY.md"] }).met, true);
        assert.equal(
            resultOf("privacy-hosts", { ...input, messages: ["Privacy-Impact: none (a link the user opens)"] }).met,
            true,
        );
    });
});

describe("report", () => {
    test("prints the reason, the companion files and the exact trailer, and fails", () => {
        const results = evaluate(rules, change({ files: ["webmap/src/route.ts"] }));
        const { text, ok } = report(results);

        assert.equal(ok, false);
        assert.match(text, /FAILED {2}feature-docs/);
        assert.match(text, /Change one of: docs\/src\/content\/\*\*, README\.md/);
        assert.ok(text.includes(trailerFor("Docs-Impact")));
    });

    test("names a trailer that lacks its reason", () => {
        const results = evaluate(rules, change({ files: ["webmap/src/route.ts"], messages: ["Docs-Impact: none"] }));
        assert.match(report(results).text, /without a reason; it does not count/);
    });

    test("passes a change no rule covers", () => {
        assert.equal(report(evaluate(rules, change({ files: [".github/workflows/ci.yml"] }))).ok, true);
    });
});
