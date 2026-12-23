# Femto Car Launcher

Android home launcher for in-car displays across three device classes — aftermarket CarPlay / Android Auto AI boxes, built-in Android head units, and car-mounted smartphones. MVP targets Android 13 (API 33).

It is a regular Play-Store Android app installed on those devices — **not** an OEM-embedded (Android Automotive) system app, and **not** an Android Auto / CarPlay projection app (the "built-in Android head units" are aftermarket Android units, not the car's factory system). In-car visibility and operability are the design priority, but a **safe default the user can override** (e.g. the UI-scale setting), not a hard mandate — see #automotive-overrides.

<!-- "multi-region distribution" is prose-cited by NominatimApi.kt. -->
The launcher is designed for **multi-region distribution**. No single market is privileged in design, code, or documentation; locale-specific behavior is parameterized, and the strictest applicable rule wins when markets diverge.

> **Rule locations.** AGENTS.md is the tool-agnostic project brief and rule SSOT (single source of truth) for every coding agent (cite rules here as `AGENTS.md#<anchor>`); path-scoped rules live in `.claude/rules/*.md` (cite by file path; rule-file anchors are not addressable from outside). One home per rule; link, never restate. Tool-specific surface (Claude Code agents, skills, memory) lives in `CLAUDE.md`, which imports AGENTS.md.

## Tech stack <a id="tech-stack"></a>

- Kotlin (auto-applied by AGP, the Android Gradle Plugin), Jetpack Compose (via the BOM, Bill of Materials), Material 3; JDK 25 toolchain, Java 11 source/target. Versions: `gradle/libs.versions.toml` + `gradle/wrapper/gradle-wrapper.properties` (the JDK toolchain version itself is pinned in `gradle/gradle-daemon-jvm.properties`).
- `minSdk = 33`, `targetSdk = 36` with `compileSdk { release(37) { minorApiLevel = 1 } }` (compile against API 37.1 as the Compose libraries the BOM resolves require; the supported-device floor stays Android 13 / API 33).
- Web map page (`webmap/`): TypeScript (native TS 7 compiler) + Vite+ (the `vp` CLI: build / test / oxlint / oxfmt) + `maplibre-gl`, managed with pnpm (pinned via `packageManager`). The Vite `build.target` is `chrome101` — the AOSP WebView the initial Android 13 release shipped (later 13 point releases carry 109, and a head unit in the field runs 101); aftermarket AI boxes build on that branch with the AOSP `com.android.webview` package, which the Play Store does not update, so never raise it without revisiting that floor (phone WebViews stay current, but the strictest device class governs). Rules: `.claude/rules/webmap.md`.
- Project website (`docs/`): Astro 7 + MDX, Tailwind CSS v4 + shadcn/ui (Base UI) with two React islands (site header, screenshot catalog), Open Sans self-hosted via the Astro Fonts API; published to GitHub Pages by `.github/workflows/docs.yml`; pnpm-managed like the web map. Rules: `.claude/rules/docs.md`.

## Source layout

```
app/src/
├── main/
│   ├── java/io/github/seijikohara/femto/
│   │   ├── MainActivity.kt           # ComponentActivity, single launcher entry
│   │   ├── data/                     # One sub-package per domain (apps, calendar, clock, common, diagnostics, display, dock, fonts, geocoding, location, map, music, places, routing, system, update, video, voice, weather); a domain may nest a self-contained part (map/offline, the offline map: tile converter and saved regions); data/ never imports ui/
│   │   └── ui/
│   │       ├── <area>/               # One area per top-level surface
│   │       │   ├── <Area>Route.kt    # VM-binding entry point (when stateful)
│   │       │   ├── <Area>Screen.kt   # Pure UI; takes UiState + onAction
│   │       │   ├── <Area>UiState.kt  # data class + Action sealed (when stateful)
│   │       │   ├── <Area>ViewModel.kt# StateFlow<UiState>; handles Action
│   │       │   └── components/       # Area-private widgets
│   │       ├── common/               # Widgets more than one area uses (sheet rows, dialogs, glass chrome, panel buttons)
│   │       └── theme/                # FemtoTheme + tokens + PreviewLightDark
│   └── res/                          # themes (values{,-night}/), strings (values/ in English plus one values-<language>/ per translation; rule in .claude/rules/design-system.md), icon drawables, xml/
├── nightly/...                       # nightly-channel overrides: app_name string + badged ic_launcher_foreground; sample tiles (assets/offline-bench/) for the nightly tile conversion benchmark; the resource boolean `offline_regions_enabled` (`res/values/bools.xml`), which shows the Saved map regions row in the nightly build only
├── test/...                          # JVM unit tests (runTest + TestDispatcher)
└── androidTest/...                   # Checks that need a device; Compose UI tests run under Robolectric in test/
```

`webmap/` (top level) is the TypeScript source of the live map WebView page; Gradle builds it into `assets/web/` via the node-gradle plugin (`node {}` in `app/build.gradle.kts` is the wiring SSOT; nothing under `src/main/assets/web/` is committed). `gradle/libs.versions.toml` is the dependency catalog SSOT (webmap npm deps: `webmap/package.json` + lockfile).

`docs/` (top level) is the Astro source of the project website (feature guide, install guide, legal pages rendered from the root `PRIVACY.md` / `TERMS.md`, and the dashboard screenshot catalog viewer (`docs/src/catalog/`, fed by `generateCatalog` through `pnpm run import-catalog`)). Its build output is never committed.

`scripts/` (top level) holds maintainer scripts that regenerate committed data; each says in its header what it writes. `update-shortbread-regions.mjs` refreshes `app/src/main/assets/map/offline/shortbread-regions.json`, the list of regions the app offers for saving. `build-standard-map-styles.mjs` regenerates the Standard map scheme's `app/src/main/assets/map/standard-*.json` from the bundled bases and the palettes in `standard-map-styles.mjs`; CI fails when the committed styles differ from a fresh run.

`brouter/` (top level) is the `:brouter` Gradle module: the BRouter routing engine, vendored unmodified; `brouter/README.md` names the upstream tag and how to update it.

Trivial stateless screens need only `<Area>Screen.kt` — see `.claude/rules/compose.md`.

## Rules

### Automotive overrides <a id="automotive-overrides"></a>

| Concern | M3 default | Femto rule | Symbol |
| --- | --- | --- | --- |
| Tap target | 48 dp | **≥ 64 dp** | `FemtoDimens.MinTouchTarget` |
| Body text on the head-unit dashboard | flexible | **≥ 16 sp** — the body floor sits on the rem-style type scale rooted at `FemtoDimens.BaseTextSize` (16 sp), from which every size derives; never `bodySmall` / `labelSmall`. Cards may deliberately relax this for glance metadata, metrics, progress captions, and dense reference text (e.g. license/log listings) — never as a literal in component code: the size lives in `FemtoDimens.GlanceTextSize` (12 sp) or inside a named `Type.kt` extension (e.g. `cardMeta`, `monoReference`). `ui/home/components/`, `ui/licenses/`, and `ui/diagnostics/` are the reference for where the relaxation applies (inherited from the retired dashboard-v2 mockup, whose KDoc notes mark each spot) | `FemtoDimens.MinBodyTextSize` / `FemtoDimens.GlanceTextSize` |

When the value lives in code, the symbol on the right is the SSOT — not a magic number in another file.

These floors are the **safe default** (the `MEDIUM` UI scale), not a hard ceiling on user choice. The user-selectable Display-size setting (`UiScale`, `FemtoTheme(uiScale = ...)`) scales the whole UI through the density; its `SMALL` option deliberately crosses below the floors as an explicit opt-in — sanctioned because this ships as a general Play-Store app, mirroring Android's own font-size / display-size controls. Author components to the floors at `MEDIUM`; the scale applies on top.

### Launcher behavior <a id="launcher-behavior"></a>

- `MainActivity`: categories `HOME` + `DEFAULT` + `LAUNCHER`, `launchMode="singleTask"`, `stateNotNeeded="true"`.
- Orientation is **not** locked — landscape head units, portrait phone mounts, and everything between must all work.
- On a smartphone the launcher also runs as a regular app via `LAUNCHER`; default HOME is optional there — a phone is a shared, daily-use device, never assume the app owns it.
- Aftermarket AI boxes lock the default-launcher slot; the app launches via a host "boot-up app" hook (~30 s, outside the app's control). Cold start in-process is a key product metric — keep `MainActivity#onCreate` lean.

### Motion-state policy <a id="driving-lockout"></a>

The launcher renders the same dashboard tree regardless of vehicle motion — there is **no project-wide driving-lockout gate** (rationale persisted in memory). A feature with a clear, specific distraction profile gates itself locally on motion or behind a passenger toggle; there is no global gate to inherit. The automotive floors above apply regardless of motion.

### Permissions

Every `<uses-permission>` follows the procedure in `.claude/rules/permissions.md`, which is also the audit-log SSOT — read the rule before touching `AndroidManifest.xml`.

### Code style <a id="code-style"></a>

- Write source code, comments, docstrings, Markdown, commit messages, and PR text in **English**.
- Comments explain **why** when the why is non-obvious; never restate what the code already shows.
- Markdown prose is not hard-wrapped: a paragraph or list item is one line, and a line break appears only where Markdown needs one (headings, list items, table rows, code blocks, block HTML/JSX, front matter). The same applies to issue, pull request, and review-comment bodies. Commit messages are not Markdown and keep git's conventional wrapping.
- Text in the maintainer's voice — issue and pull request comments, pull request bodies, release text, README and the docs site — uses the first person singular ("I", "my"), never "we" or "our": the project has one maintainer. `CODE_OF_CONDUCT.md` keeps the Contributor Covenant's community "we".
- No AI-attribution trailers or footers in commits, PRs, or issues (`Co-Authored-By: Claude`, "Generated with Claude Code", or any agent's equivalent).
- Public-facing content (README, the docs site, release text) stays brand-neutral: no competitor or vendor product names. Platform standards (CarPlay, Android Auto) and the technical stack (MapLibre, OpenStreetMap, OpenFreeMap, MET Norway, Google Maps) may be named.
- New screens use `@PreviewLightDark` for both light and dark modes.

### Suppression policy <a id="no-suppress"></a>

Fix warnings, deprecations, and lint findings at the source (migrate the API, fix the code). Kotlin compiler warnings fail the build in every `:app` compilation, test sources included (`allWarningsAsErrors` in `app/build.gradle.kts`). Never `@Suppress` to silence them, never baseline entries, never Spotless `suppressLintsFor`. Lint warnings fail `lint` and `lintNightlyRelease` (`warningsAsErrors`), except `OldTargetApi`, `AndroidGradlePluginVersion`, `GradleDependency` and `NewerVersionAvailable`, which `app/build.gradle.kts` reports as informational: `targetSdk` stays 36 by decision, and the three version notices return with every upstream release and are cleared by the dependency updates. The two `@SuppressLint("SetJavaScriptEnabled")` annotations, on the map `WebView` and on the debug MapLibre activity, are sanctioned because the map page needs JavaScript and no fix at the source exists.

### SSOT / DRY <a id="ssot-dry"></a>

This rule — SSOT and DRY (don't repeat yourself) — applies to **all** generated artifacts: production code, test code, docs, comments, scripts, fixtures, CI configuration. Each fact lives in one place; other places cite the SSOT — they do not restate it.

- **Project rules**: this file plus `.claude/rules/*.md`.
- **Code values**: the symbol (`FemtoDimens.X`, `MaterialTheme.colorScheme.X`) — never duplicate the literal.
- **Code shape** (screen / ViewModel scaffolds): `.claude/rules/compose.md` plus the living screens under `ui/` — model new code on an existing neighbor, never a canned template.
- **Procedures**: the procedure docs under `.claude/skills/` — cite them, never inline their steps.
- **Decision history**: the project memory (Claude Code-managed — see the Memory note in `CLAUDE.md`).
- **Test fixtures and helpers**: `.claude/rules/testing.md`.
- New fact or rule: find its existing home before creating one.

### Co-changes <a id="co-change"></a>

Some edits are complete only together with an edit elsewhere, such as a declared permission and its audit-log entry, or a user-visible change and the docs that describe it. `.github/co-change-rules.json` is the SSOT for which files must change together and why. `scripts/check-co-changes.mjs` enforces those rules on every pull request (the `co-changes` job behind `Validate`) and before one (the [`verify-android-build`](.claude/skills/verify-android-build/SKILL.md) skill). When a rule fires and the companion file truly needs no edit, add the commit trailer the script prints, with the real reason; a trailer without a reason does not count, and a rule without a waiver key cannot be waived.

## Path-scoped rules index

Every agent must read the matching rule file **before** editing files in its scope. Claude Code auto-loads the rule when a touched file matches the rule's `paths:` frontmatter (the glob SSOT; the scope column abbreviates it); agents without that mechanism read the rule file manually. When in doubt, read them all.

| Rule file | Scope | Topic |
| --- | --- | --- |
| `.claude/rules/design-system.md` | `ui/**/*.kt`, `res/**` | FemtoTheme, Material You color, shapes, elevation, typography, previews, translations |
| `.claude/rules/fonts.md` | `data/fonts/**`, `ui/fontpicker/**`, `ui/theme/**`, `MainActivity.kt` | Google Fonts slots, `FontRepository` SSOT, cache eviction, theme wiring |
| `.claude/rules/permissions.md` | `AndroidManifest.xml` | Permission procedure + the audit-log table |
| `.claude/rules/dependencies.md` | Gradle catalog + wrapper, `**/build.gradle.kts`, `settings.gradle.kts`, `webmap/package.json` + lockfile + workspace catalog | Version-catalog discipline, Compose BOM, lock-step rule, build-time endpoints |
| `.claude/rules/kotlin-style.md` | `app/src/**/*.kt` | Expression chains, naming, sanctioned language features, ktlint / Spotless wiring |
| `.claude/rules/compose.md` | `app/src/main/java/io/github/seijikohara/femto/**/*.kt` | UDF (unidirectional data flow) architecture, layering, `WhileUiSubscribed`, Compose performance |
| `.claude/rules/testing.md` | `app/src/test/**`, `app/src/androidTest/**` | JUnit 4 + `runTest`, Compose UI tests, `testfixtures/` |
| `.claude/rules/webmap.md` | `webmap/**` | Vite+ toolchain split, `build.target` floor, TS 7 constraints, pnpm pin |
| `.claude/rules/docs.md` | `docs/**` | Astro site: content SSOT, base-aware links, pnpm / oxlint / oxfmt toolchain, catalog import contract |

## Build & verify

| Command | Purpose |
| --- | --- |
| `./gradlew assembleStableDebug` | Debug APK at `app/build/outputs/apk/stable/debug/app-stable-debug.apk` |
| `./gradlew lint` | Android Lint (default variant, `stableDebug`, only) |
| `./gradlew lintNightlyRelease` | Android Lint for the `app/src/nightly/res/` overrides; the only task that compiles them |
| `./gradlew test` | JVM unit tests |
| `./gradlew connectedStableDebugAndroidTest` | Instrumented tests on device/emulator |
| `./gradlew spotlessCheck` | Format / lint check (Kotlin via ktlint, Gradle DSL, Markdown EOL) |
| `./gradlew spotlessApply` | Auto-fix format violations in place |
| `./gradlew versionCatalogUpdate` | Update `gradle/libs.versions.toml` to the latest stable versions (`nl.littlerobots.version-catalog-update`) |
| `./gradlew :app:generateCatalog [-Pfemto.catalog.filter=<regex>]` | Render the dashboard screenshot catalog (the full matrix `CatalogMatrix.kt` defines, plus `manifest.json`) into `app/build/outputs/catalog/` for the docs site; excluded from `test` |
| `pnpm --dir docs run check` | Docs site: `astro check`, `tsc`, oxfmt, oxlint, Vitest |
| `pnpm --dir docs run build` | Docs site: static build + dist link check (`docs/dist/`) |

Verify before claiming success: run the pipeline in [`.claude/skills/verify-android-build/SKILL.md`](.claude/skills/verify-android-build/SKILL.md) (spotlessCheck → assembleStableDebug → lint → test — the canonical verification procedure) for non-trivial changes. For UI changes, follow it with [`.claude/skills/verify-on-emulator/SKILL.md`](.claude/skills/verify-on-emulator/SKILL.md) to check the result on the TBox-Mock-Play AVD (definition committed in the skill directory; `create-avd.sh` recreates it).

## Git conventions

- Conventional Commits for commit messages and PR titles (the PR title becomes the squash subject).
- A PR that resolves a user-filed issue posts a closing comment on that issue: one or two sentences of cause, and the first nightly that carries the fix. The rolling nightly reaches a reporter before the next stable release does, so the issue thread is where they learn their fix shipped; a wordless keyword-close tells them nothing.
- Merges are rebase + squash; `main` only ever receives a squash merge from `develop`, so its history stays linear and a push to it cuts a stable release when its APK changed (as `.github/RELEASING.md` defines it; when two merges land back to back, the newer one is released and the older run stands down). The one exception to rebase + squash is the sync pull request that records `main`'s latest promotion in `develop` before each promotion: it merges with a merge commit, never a squash or rebase (see `.github/RELEASING.md`). Force-push is denied; update a stale branch via the GitHub update-branch API (`gh pr update-branch`).
- The `Validate` status check gates every merge.
- Branches: feature work targets `develop` (squash merge) and publishes the rolling nightly when its APK changed; `develop` merges into `main` when the owner judges the build ready.
- Versions belong to CI, never to a commit: the date scheme is `YYYY.MM.DD-N` (tag `vYYYY.MM.DD-N`, `versionCode` `YYMMDDNN`), computed per channel by `.github/actions/app-version`, so a later build always outranks an earlier build of the *same* channel on a device. The two channels' counters run independently (stable counts the day's cut tags, nightly counts the day's commits) and can diverge in either direction without consequence: the two application ids keep Android from ever comparing versionCode across channels.
- The two channels are the `stable` and `nightly` product flavors; the nightly APK installs alongside the stable one as `io.github.seijikohara.femto.nightly`.
