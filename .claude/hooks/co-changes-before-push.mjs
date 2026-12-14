// Claude Code PreToolUse hook (Bash): run scripts/check-co-changes.mjs before a `git push` or a
// `gh pr create` leaves this machine, and block the command while a rule is unmet.
//
// CI runs the same check on every pull request (AGENTS.md#co-change); this hook moves the failure
// from a CI round trip to the moment the agent tries to publish the branch. It fails open: when
// the target is not a checkout of this repository, the checkout predates the script, or the
// script itself errors, the command goes ahead and CI stays the gate.
//
// Exit codes follow the hook contract: 0 lets the command run, 2 blocks it and hands stderr back
// to the agent.

import { spawnSync } from "node:child_process";
import { existsSync, readFileSync, realpathSync } from "node:fs";
import { homedir } from "node:os";
import path from "node:path";

const PUBLISHING = /\b(?:git(?:\s+-C\s+(?:"[^"]+"|'[^']+'|\S+))?\s+push|gh\s+pr\s+create)\b/;
// The release branches of .github/RELEASING.md: their pull requests carry changes already
// checked on their own pull requests, and CI skips them for the same reason.
const RELEASE_BRANCHES = new Set(["develop", "main", "sync/main-into-develop"]);

const input = JSON.parse(readFileSync(0, "utf8"));
const command = input.tool_input?.command ?? "";
if (!PUBLISHING.test(command)) process.exit(0);

const unquote = (word) => word.replace(/^(["'])(.*)\1$/, "$2");
const expandHome = (dir) => dir.replace(/^~(?=\/|$)/, homedir()).replace(/^\$HOME(?=\/|$)/, homedir());

// The agent publishes from a worktree with `cd <dir> && …` or `git -C <dir> …`; the hook's own
// working directory is the session's, so read the target from the command first.
const targetDirectory = () => {
    const cd = command.match(/^\s*cd\s+("[^"]+"|'[^']+'|[^\s;&|]+)\s*(?:&&|;)/);
    if (cd) return path.resolve(input.cwd ?? ".", expandHome(unquote(cd[1])));
    const gitC = command.match(/\bgit\s+-C\s+("[^"]+"|'[^']+'|[^\s;&|]+)\s+push\b/);
    if (gitC) return path.resolve(input.cwd ?? ".", expandHome(unquote(gitC[1])));
    return input.cwd ?? process.cwd();
};

const git = (cwd, ...args) => {
    const result = spawnSync("git", ["-C", cwd, ...args], { encoding: "utf8" });
    return result.status === 0 ? result.stdout.trim() : null;
};

const top = git(targetDirectory(), "rev-parse", "--show-toplevel");
if (!top) process.exit(0);
// Run the script only from a worktree the project repository itself registers: a push from any
// other checkout, such as a cloned fork or a directory whose .git file points into this
// repository, must not execute that checkout's code. Each worktree runs its own copy because the
// branch under test may change the rules or the script.
const projectDirectory = process.env.CLAUDE_PROJECT_DIR ?? input.cwd ?? process.cwd();
const canonical = (dir) => {
    try {
        return realpathSync(dir);
    } catch {
        return null;
    }
};
const registered = (git(projectDirectory, "worktree", "list", "--porcelain") ?? "")
    .split("\n")
    .filter((line) => line.startsWith("worktree "))
    .map((line) => canonical(line.slice("worktree ".length)));
if (!registered.includes(canonical(top))) process.exit(0);
const script = path.join(top, "scripts", "check-co-changes.mjs");
if (!existsSync(script)) process.exit(0);

const branch = git(top, "branch", "--show-current");
if (!branch || RELEASE_BRANCHES.has(branch)) process.exit(0);

// A pull request may target another base than develop; follow `--base` / `-B` when given.
const baseFlag = command.match(/\bgh\s+pr\s+create\b.*?\s(?:--base|-B)[=\s]+("[^"]+"|'[^']+'|[^\s;&|]+)/);
const base = baseFlag ? unquote(baseFlag[1]) : "develop";
if (base === "main") process.exit(0);

const check = spawnSync(process.execPath, [script, "--base", `origin/${base}`], { cwd: top, encoding: "utf8" });
if (check.status === 0) process.exit(0);
if (check.status === 1) {
    process.stderr.write(
        `Co-change check failed for ${branch} (${top}); the command was not run.\n` +
            `${check.stdout}${check.stderr}\n` +
            "Make the companion change, or add the trailer it names with the real reason, then retry.\n",
    );
    process.exit(2);
}
// Usage or git error: report it without blocking, since CI runs the check again.
process.stderr.write(`Co-change check could not run (exit ${check.status}): ${check.stderr || check.error}\n`);
process.exit(1);
