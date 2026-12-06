---
paths:
  - "app/src/test/**"
  - "app/src/androidTest/**"
  - "app/src/sharedTest/**"
---

# Testing

Testing rules for femto-car-launcher. Authoritative external reference: <https://developer.android.com/training/testing>.

- JVM unit tests in `app/src/test/...`: JUnit 4 today (room to migrate to Kotest later). Async code uses `runTest` from `kotlinx-coroutines-test`; dispatcher control varies by need — an ambient `Dispatchers.Main` set by `@get:Rule val mainRule = MainDispatcherRule(...)` (`testfixtures/MainDispatcherRule.kt`; it defaults to a `StandardTestDispatcher`, and a class that needs eager execution or a shared `runTest(dispatcher)` passes that dispatcher), an injected `TestScope` / `CoroutineScope`, or neither when Turbine and the default `runTest` scheduler already serialize the assertions. HTTP tests address `MockWebServer` through `loopbackUrl` / `loopbackHttpUrl` (`testfixtures/MockWebServerUrls.kt`).
- Compose UI tests live in `app/src/test/...` and run under Robolectric: use the v2 rule, `androidx.compose.ui.test.junit4.v2.createComposeRule()` (or `v2.createAndroidComposeRule()`), never the deprecated v1 rule. Wrap content in `FemtoTheme { ... }` — never an ad-hoc `MaterialTheme`. `app/src/androidTest/...` holds only checks that need a device (today `CardTypeStylesTest`).
- A Robolectric Compose test never ends on a tap, because a frame left pending can break later golden captures in the same JVM: wait for idle after the last action (`performClickAndSettle` in `testfixtures/ComposeMotion.kt`, or `waitForIdle()`). A new test that holds the main clock ends with `endIdle()`, unless an infinite animation (a marquee, an indeterminate indicator) would keep it from ever going idle. A class whose content can still be animating when a test ends (a marquee, an indeterminate indicator, a focused text field's cursor) declares `MainLooperDrainRule` outside its Compose rule (`testfixtures/MainLooperDrainRule.kt` says why), and a class whose tests open a dialog, popup or text-field window declares `RequestedWindowSizeRule` there too (`testfixtures/RequestedWindowSizeRule.kt` says why).
- The SSOT for test fixtures and helpers is a single `testfixtures/` package per source set (`app/src/test/.../testfixtures/`, `app/src/androidTest/.../testfixtures/`, and `app/src/sharedTest/.../testfixtures/` for builders both source sets consume). Builders / factories are the SSOT for test data; the `data class FakeFoo(...)` literal in a single test file is a finding the second time it appears. Repeat-yourself in test setup is the same kind of debt as in production.
- One assertion focus per test; descriptive names (`returns_x_when_y`).
- Parameterized tests for repeated cases.
- ViewModels expose `StateFlow`; tests drive an action then either collect with `viewModel.uiState.test { ... }` (Turbine) or call `advanceUntilIdle()` and assert directly on the resulting state — pick whichever reads more clearly for the assertion at hand.
- Screenshot goldens live in `*ScreenshotTest` classes with `testfixtures/ScreenshotOptions.kt`; the dashboard's geometries and render inputs are `testfixtures/DashboardGeometries.kt` / `DashboardFixtures.kt`, shared with the screenshot-catalog generator under `catalog/`. That generator carries `@Category(CatalogGeneration::class)`: the unit-test tasks exclude it and only `./gradlew :app:generateCatalog` runs it (output `app/build/outputs/catalog/`, contract in `.claude/rules/docs.md`). New catalog axes go into `CatalogMatrix`, never a second list.
