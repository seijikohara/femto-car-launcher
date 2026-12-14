@AGENTS.md

`AGENTS.md` is imported above (inlined at launch); see its **Rule locations** note for how it and `.claude/rules/*.md` divide the rule SSOT and how to cite them. The sections below are Claude Code-specific surface only; add nothing here that another agent would need.

## Claude Code surface

| Agent (`.claude/agents/`) | When to use |
| --- | --- |
| `compose-launcher-reviewer` | After touching `ui/theme`, `ui/home`, `MainActivity`, manifest, build files, fonts, or `webmap/`; before opening a PR. Give it a diff, file list, or git scope (ref range / `--staged` / `--working`) — it resolves git scopes itself; an empty scope defaults to `git diff HEAD`, and a dispatch with no scope at all makes it ask. |
| `similar-app-researcher` | Before scoping any feature, to study how comparable car launchers and prior-art projects solve the same problem. |

Skill (`.claude/skills/`) frontmatter descriptions are the per-skill SSOT. The skill surface is deliberately small — four load-bearing procedure SSOTs (`verify-android-build`, `verify-on-emulator`, `update-gradle-dependency`, `update-launcher-icon`); everything else lives in the rules files and the living code (2026-07 consolidation).

The [`update-launcher-icon`](.claude/skills/update-launcher-icon/SKILL.md) skill regenerates the adaptive launcher icon (background / foreground / monochrome) from the root `logo.svg` brand mark; it auto-invokes when either changes.

Hooks (`.claude/settings.json` → `.claude/hooks/`): `co-changes-before-push.mjs` runs before every Bash call and, for a `git push` or `gh pr create`, runs the co-change check (`AGENTS.md#co-change`) in the targeted checkout and blocks the command while a rule is unmet; `stale-checkout.mjs` warns at session start when the main checkout is not on current `develop`, because the session then loaded stale rules. Each hook's header comment is its SSOT.

Settings: `.claude/settings.json` (committed) holds the allow / deny permission lists; `settings.local.json` (gitignored) holds per-machine overrides — machine-local absolute-path allowlist entries belong there, never in the committed file.

## Memory

<!-- Guard: agents resolve the memory location here — keep portable. -->
Persisted decisions live in Claude Code's project memory directory for this repo (`~/.claude/projects/<project-path-hash>/memory/`, derived from the repo's absolute path on each machine). Read it before re-litigating settled choices; update it on durable decisions.
