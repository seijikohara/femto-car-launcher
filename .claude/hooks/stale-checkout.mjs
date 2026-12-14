// Claude Code SessionStart hook: warn when the project checkout is not current develop.
//
// A session loads CLAUDE.md, AGENTS.md, .claude/rules/ and these hooks from the checkout it starts
// in, while all work branches from develop. A checkout left on another branch, or behind develop,
// hands the session stale rules without any visible sign. The hook only reports; it never moves
// the checkout, which may hold the user's own work.

import { spawnSync } from "node:child_process";

const directory = process.env.CLAUDE_PROJECT_DIR ?? process.cwd();
const git = (...args) => {
    const result = spawnSync("git", ["-C", directory, ...args], { encoding: "utf8", timeout: 10_000 });
    return result.status === 0 ? result.stdout.trim() : null;
};

// A linked worktree (an agent's or a native `--worktree` session's) sits on its own feature branch
// by design; only the main checkout is expected to track develop.
const gitDir = git("rev-parse", "--absolute-git-dir");
const commonDir = git("rev-parse", "--path-format=absolute", "--git-common-dir");
if (!gitDir || gitDir !== commonDir) process.exit(0);

// Refresh develop so "behind" is measured against the remote, not the last fetch; offline is fine.
git("fetch", "--quiet", "origin", "develop");

const branch = git("branch", "--show-current");
const behind = Number(git("rev-list", "--count", "HEAD..origin/develop") ?? 0);
const problems = [];
if (branch !== "develop") problems.push(`is on ${branch || "a detached HEAD"}, not develop`);
if (behind > 0) problems.push(`is ${behind} commit${behind === 1 ? "" : "s"} behind origin/develop`);
if (problems.length === 0) process.exit(0);

const message =
    `The project checkout ${directory} ${problems.join(", and ")}, so the CLAUDE.md, AGENTS.md, ` +
    ".claude/rules and hooks this session loaded may be stale. Read current rules with " +
    "`git show origin/develop:<path>`; when the checkout is clean and holds no work of the user's, " +
    "bring it to develop (`git switch develop && git merge --ff-only origin/develop`).";
process.stdout.write(
    JSON.stringify({
        systemMessage: message,
        hookSpecificOutput: { hookEventName: "SessionStart", additionalContext: message },
    }),
);
