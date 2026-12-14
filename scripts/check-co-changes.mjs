// Check that files which must change together did change together on a branch.
//
// The rules live in one data file, .github/co-change-rules.json; this script is their only
// enforcer, run by CI on every pull request and by the agent before it opens one. It reads the
// branch's changed files (`git diff --name-only base...head`), their added and removed lines, and
// the commit messages in `base..head`, then prints every rule that fired without its companion
// change and exits 1.
//
// Rule format (each entry of "rules"):
//   id       unique name, printed on failure.
//   reason   why the files belong together, printed on failure.
//   when     list of triggers; the rule fires when any one matches. A trigger has
//              paths     globs a changed file must match ("*" stays within a path segment, "**"
//                        spans segments);
//              exclude   optional globs that take a file back out;
//              lines     optional { pattern, side }: the file must also have a changed line
//                        matching the regular expression, on the "added" side or on "both";
//              newHosts  optional true: the file must also have an added line, outside a
//                        comment, naming an https:// host that no file under the same paths named
//                        at the merge base. Reserved example hosts (RFC 2606) never count.
//   require  globs; the rule is met when any changed file matches one of them.
//   waiver   optional trailer key. A commit message line "<key>: none (<reason>)" with a
//            non-empty reason waives the rule. A rule without a waiver cannot be waived.
//
// Usage: node scripts/check-co-changes.mjs [--base <ref>] [--head <ref>]
//        (defaults: --base origin/develop --head HEAD; exit 0 met, 1 unmet, 2 usage or git error)

import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { fileURLToPath, pathToFileURL } from "node:url";

const RULES_FILE = fileURLToPath(new URL("../.github/co-change-rules.json", import.meta.url));
const REPO_ROOT = fileURLToPath(new URL("..", import.meta.url));

// Hosts RFC 2606 reserves for examples and tests: a hint text or a fixture, never a destination.
const RESERVED_HOST = /(^|\.)(example\.(com|net|org)|example|test|invalid|localhost)$/;
const HTTPS_HOST = /https:\/\/([a-z0-9-]+(?:\.[a-z0-9-]+)+)/gi;
// A line that opens with a comment marker in Kotlin, TypeScript or XML: a link there is a
// reference for the reader, not a request the app makes.
const COMMENT_LINE = /^\s*(\/\/|\/\*|\*|<!--)/;

// Escape every regular-expression metacharacter, so a literal can sit inside a pattern.
const escapeRegExp = (literal) => literal.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");

// Translate a glob into an anchored regular expression over a repository-relative path.
export const globToRegExp = (glob) => {
    let source = "";
    for (let i = 0; i < glob.length; i++) {
        const char = glob[i];
        if (char === "*" && glob[i + 1] === "*") {
            const slash = glob[i + 2] === "/";
            source += slash ? "(?:.*/)?" : ".*";
            i += slash ? 2 : 1;
        } else if (char === "*") {
            source += "[^/]*";
        } else if (char === "?") {
            source += "[^/]";
        } else {
            source += char.replace(/[.+^${}()|[\]\\]/g, "\\$&");
        }
    }
    return new RegExp(`^${source}$`);
};

export const matchesAny = (path, globs = []) => globs.some((glob) => globToRegExp(glob).test(path));

const inTrigger = (path, trigger) => matchesAny(path, trigger.paths) && !matchesAny(path, trigger.exclude);

// Split `git diff --unified=0` output into the added and removed lines of each file. The
// "---" / "+++" file headers come before a file's first hunk; inside a hunk, a removed line
// whose text starts with "--" also starts with "---", so only the position tells them apart.
export const parseDiff = (text) => {
    const files = new Map();
    let current = null;
    let inHunk = false;
    for (const line of text.split("\n")) {
        const header = /^diff --git a\/(.+) b\/(.+)$/.exec(line);
        if (header) {
            current = { added: [], removed: [] };
            files.set(header[2], current);
            inHunk = false;
        } else if (line.startsWith("@@")) {
            inHunk = current !== null;
        } else if (inHunk && line.startsWith("+")) {
            current.added.push(line.slice(1));
        } else if (inHunk && line.startsWith("-")) {
            current.removed.push(line.slice(1));
        }
    }
    return files;
};

// Return the https:// hosts a line names outside a comment, lower-cased and without reserved ones.
export const hostsIn = (line) =>
    COMMENT_LINE.test(line)
        ? []
        : [...line.matchAll(HTTPS_HOST)]
              .map((match) => match[1].toLowerCase())
              .filter((host) => !RESERVED_HOST.test(host));

// Return the waiver reasons the messages carry for a trailer key, and how many carried it empty.
export const findWaivers = (messages, key) => {
    const all = new RegExp(`^\\s*${key}:\\s*none\\s*(?:\\((.*)\\))?\\s*$`, "gim");
    const reasons = [];
    let empty = 0;
    for (const message of messages) {
        for (const match of message.matchAll(all)) {
            const reason = (match[1] ?? "").trim();
            if (reason) reasons.push(reason);
            else empty++;
        }
    }
    return { reasons, empty };
};

export const trailerFor = (key) => `${key}: none (<why no companion change is needed>)`;

// Check the rules file's shape, so a typo fails loudly instead of disabling a rule.
export const validateRules = (rules) => {
    const errors = [];
    const ids = new Set();
    for (const [index, rule] of rules.entries()) {
        const name = rule?.id ?? `#${index}`;
        if (typeof rule?.id !== "string" || !rule.id) errors.push(`${name}: id must be a non-empty string`);
        else if (ids.has(rule.id)) errors.push(`${name}: duplicate id`);
        ids.add(rule?.id);
        if (typeof rule?.reason !== "string" || !rule.reason) errors.push(`${name}: reason must be a non-empty string`);
        if (!Array.isArray(rule?.require) || rule.require.length === 0) errors.push(`${name}: require needs a glob`);
        if (rule?.waiver !== undefined && !/^[A-Za-z][A-Za-z-]*$/.test(rule.waiver))
            errors.push(`${name}: waiver must be a trailer key such as "Docs-Impact"`);
        if (!Array.isArray(rule?.when) || rule.when.length === 0) errors.push(`${name}: when needs a trigger`);
        for (const trigger of rule?.when ?? []) {
            if (!Array.isArray(trigger.paths) || trigger.paths.length === 0)
                errors.push(`${name}: every trigger needs paths`);
            if (trigger.lines && !["added", "both"].includes(trigger.lines.side))
                errors.push(`${name}: lines.side must be "added" or "both"`);
            if (trigger.lines) {
                try {
                    new RegExp(trigger.lines.pattern);
                } catch (error) {
                    errors.push(`${name}: lines.pattern is not a regular expression (${error.message})`);
                }
            }
        }
    }
    return errors;
};

// Return what fired a trigger: the matching files, each with the hosts that made it count.
const triggerHits = (trigger, change) =>
    change.files
        .filter((path) => inTrigger(path, trigger))
        .map((path) => {
            const diff = change.lines.get(path) ?? { added: [], removed: [] };
            if (trigger.lines) {
                const pattern = new RegExp(trigger.lines.pattern);
                const lines = trigger.lines.side === "both" ? [...diff.added, ...diff.removed] : diff.added;
                if (!lines.some((line) => pattern.test(line))) return null;
            }
            if (trigger.newHosts) {
                const hosts = [...new Set(diff.added.flatMap(hostsIn))].filter(
                    (host) => !change.hostKnown(host, trigger),
                );
                return hosts.length > 0 ? { path, hosts } : null;
            }
            return { path };
        })
        .filter(Boolean);

/**
 * Evaluate every rule against one change: { files, lines, messages, hostKnown(host, trigger) }.
 * Return one result per rule: { rule, hits, met, waivedBy, emptyWaivers }.
 */
export const evaluate = (rules, change) =>
    rules.map((rule) => {
        const hits = rule.when.flatMap((trigger) => triggerHits(trigger, change));
        const companion = change.files.some((path) => matchesAny(path, rule.require));
        const waivers = rule.waiver ? findWaivers(change.messages, rule.waiver) : { reasons: [], empty: 0 };
        return {
            rule,
            hits,
            met: hits.length === 0 || companion || waivers.reasons.length > 0,
            waivedBy: hits.length > 0 && !companion ? (waivers.reasons[0] ?? null) : null,
            emptyWaivers: waivers.empty,
        };
    });

// Render the results for a terminal and a CI log; return the text and whether every rule was met.
export const report = (results) => {
    const out = [];
    for (const { rule, hits, met, waivedBy, emptyWaivers } of results) {
        if (hits.length === 0) continue;
        if (met && waivedBy) {
            out.push(`waived  ${rule.id}: ${rule.waiver}: none (${waivedBy})`);
            continue;
        }
        if (met) {
            out.push(`ok      ${rule.id}`);
            continue;
        }
        out.push(`FAILED  ${rule.id}`);
        out.push(`  Why: ${rule.reason}`);
        out.push("  Changed:");
        for (const hit of hits.slice(0, 10)) {
            out.push(`    ${hit.path}${hit.hosts ? ` (new host: ${hit.hosts.join(", ")})` : ""}`);
        }
        if (hits.length > 10) out.push(`    … and ${hits.length - 10} more`);
        out.push(`  Change one of: ${rule.require.join(", ")}`);
        if (rule.waiver) {
            out.push("  Or, when no change is needed there, add this trailer to a commit message on the branch:");
            out.push(`    ${trailerFor(rule.waiver)}`);
            if (emptyWaivers > 0) out.push(`  A "${rule.waiver}: none" trailer was found without a reason; it does not count.`);
        } else {
            out.push("  This rule cannot be waived.");
        }
    }
    const failed = results.filter((result) => !result.met).length;
    const fired = results.filter((result) => result.hits.length > 0).length;
    out.push(`co-change: ${results.length} rules, ${fired} fired, ${failed} unmet.`);
    return { text: out.join("\n"), ok: failed === 0 };
};

const git = (args) =>
    execFileSync("git", args, { cwd: REPO_ROOT, encoding: "utf8", maxBuffer: 256 * 1024 * 1024 });

const parseArgs = (argv) => {
    const options = { base: "origin/develop", head: "HEAD" };
    for (let i = 0; i < argv.length; i++) {
        const flag = argv[i];
        if ((flag === "--base" || flag === "--head") && argv[i + 1]) options[flag.slice(2)] = argv[++i];
        else throw new Error(`unknown argument "${flag}"; usage: check-co-changes.mjs [--base <ref>] [--head <ref>]`);
    }
    return options;
};

// Read one change from git: the three-dot diff from the merge base and the two-dot log.
const readChange = ({ base, head }) => {
    const mergeBase = git(["merge-base", base, head]).trim();
    const files = git(["diff", "--name-only", "--no-renames", `${mergeBase}...${head}`]).split("\n").filter(Boolean);
    const lines = parseDiff(git(["diff", "--no-renames", "--no-color", "--unified=0", `${mergeBase}...${head}`]));
    const messages = git(["log", "--format=%B%x00", `${base}..${head}`]).split("\0");
    const known = new Map();
    const hostKnown = (host, trigger) => {
        const key = `${host}\n${JSON.stringify(trigger)}`;
        if (!known.has(key)) {
            const pattern = `https://${escapeRegExp(host)}([^a-zA-Z0-9.-]|$)`;
            const pathspecs = [
                ...trigger.paths.map((glob) => `:(glob)${glob}`),
                ...(trigger.exclude ?? []).map((glob) => `:(glob,exclude)${glob}`),
            ];
            let found;
            try {
                git(["grep", "-q", "-i", "-E", "-e", pattern, mergeBase, "--", ...pathspecs]);
                found = true;
            } catch (error) {
                // git grep exits 1 for "no match"; anything else is a real failure.
                if (error.status !== 1) throw error;
                found = false;
            }
            known.set(key, found);
        }
        return known.get(key);
    };
    return { files, lines, messages, hostKnown };
};

const main = () => {
    try {
        const options = parseArgs(process.argv.slice(2));
        const { rules } = JSON.parse(readFileSync(RULES_FILE, "utf8"));
        const errors = validateRules(rules);
        if (errors.length > 0) {
            console.error(`co-change: ${RULES_FILE} is malformed:\n  ${errors.join("\n  ")}`);
            return 2;
        }
        console.log(`co-change: checking ${options.base}...${options.head} against .github/co-change-rules.json`);
        const { text, ok } = report(evaluate(rules, readChange(options)));
        console.log(text);
        return ok ? 0 : 1;
    } catch (error) {
        console.error(`co-change: ${error.message}`);
        // execFileSync errors carry the git exit status; a missing merge base is the usual one.
        if (error.status !== undefined) {
            console.error("A shallow clone cannot find the merge base; fetch the base branch with full history.");
        }
        return 2;
    }
};

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
    process.exitCode = main();
}
