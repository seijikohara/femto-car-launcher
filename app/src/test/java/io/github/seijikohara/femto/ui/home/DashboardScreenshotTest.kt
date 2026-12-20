package io.github.seijikohara.femto.ui.home

import com.github.takahirom.roborazzi.captureRoboImage
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.data.display.UiScale
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardForCapture
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.RobolectricHaze
import io.github.seijikohara.femto.testfixtures.ScreenshotCompareOptions
import io.github.seijikohara.femto.testfixtures.fakeLastPlayedState
import io.github.seijikohara.femto.testfixtures.goldenPath
import io.github.seijikohara.femto.ui.home.components.PanelVisibility
import io.github.seijikohara.femto.ui.home.components.PreviewDashboardSettings
import io.github.seijikohara.femto.ui.home.components.sampleInfoSnapshot
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * JVM/Robolectric screenshot regression for the main dashboard across the display
 * geometries the launcher realistically ships on. Each `@Config(qualifiers = …)`
 * lays the dashboard out in a real window of that size (the idiomatic Roborazzi way
 * to test multiple device sizes), so this catches visual breakage — clipping,
 * overlap, truncation — that the composition smoke test (DashboardResponsiveTest)
 * cannot. CI compares the images through verifyRoborazziStableDebug.
 *
 * The geometries are [DashboardGeometries] — see its KDoc for the selection
 * rationale; the catalog generator renders the same list.
 *
 * Runs on API 33 like the other Robolectric tests, pinned in the test resources'
 * `robolectric.properties` (sidesteps the compileSdk gap). The map slot draws `MapBackdrop` (testfixtures), a still capture with the
 * self-marker, in place of the live map (no WebView).
 * Caveats baked into the goldens: the glass overlays render without Haze's noise
 * grain ([RobolectricHaze] explains why), and downloadable Google Fonts fall back
 * to the system face — both deterministic.
 * Goldens must be recorded on the CI OS (Linux) so verifyRoborazziStableDebug matches; a
 * small changeThreshold absorbs residual sub-pixel antialiasing differences.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DashboardScreenshotTest {
    // --- Landscape head units (right-column layout) ---

    @Test
    @Config(qualifiers = DashboardGeometries.FLOOR_800X480)
    fun dashboard_floor_800x480_5x3() = capture("floor-800x480")

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_853x512_5x3() = capture("head-unit-853x512")

    @Test
    @Config(qualifiers = DashboardGeometries.BUDGET_1024X600)
    fun dashboard_budget_1024x600() = capture("budget-1024x600")

    @Test
    @Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
    fun dashboard_mainstream_1280x720_16x9() = capture("mainstream-1280x720")

    @Test
    @Config(qualifiers = DashboardGeometries.ULTRAWIDE_1920X720)
    fun dashboard_ultrawide_1920x720_8x3() = capture("ultrawide-1920x720")

    @Test
    @Config(qualifiers = DashboardGeometries.FLAGSHIP_1920X1080)
    fun dashboard_flagship_1920x1080_16x9() = capture("flagship-1920x1080")

    @Test
    @Config(qualifiers = DashboardGeometries.PREMIUM_2000X1200)
    fun dashboard_premium_2000x1200_5x3() = capture("premium-2000x1200")

    // --- Dashboard phone (single bottom card row) ---

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_LANDSCAPE_915X412)
    fun dashboard_phone_landscape_915x412() = capture("phone-landscape-915x412")

    // --- Portrait (bottom card band): phone, tablet, native car portrait ---

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun dashboard_phone_portrait_412x915() = capture("phone-portrait-412x915")

    @Test
    @Config(qualifiers = DashboardGeometries.TABLET_800X1280)
    fun dashboard_tablet_800x1280() = capture("tablet-800x1280")

    @Test
    @Config(qualifiers = DashboardGeometries.CAR_PORTRAIT_1024X1365)
    fun dashboard_car_portrait_1024x1365() = capture("car-portrait-1024x1365")

    @Test
    @Config(qualifiers = DashboardGeometries.CAR_PORTRAIT_TALL_1200X1920)
    fun dashboard_car_portrait_tall_1200x1920() = capture("car-portrait-tall-1200x1920")

    // --- UI-scale opt-ins: SMALL fits the tight phone-landscape, LARGE enlarges a
    // comfortable head unit. Default MEDIUM is the no-op baseline of every case above. ---

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_LANDSCAPE_915X412)
    fun dashboard_phone_landscape_small_scale() = capture("phone-landscape-915x412-small", UiScale.SMALL)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_large_scale() = capture("head-unit-853x512-large", UiScale.LARGE)

    // --- Driver-side opt-ins: LEFT mirrors the dashboard column to the driver's
    // left. Default RIGHT is the no-op baseline of every case above. ---

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_driver_left() = capture("head-unit-853x512-driver-left", driverSide = DriverSide.LEFT)

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun dashboard_phone_portrait_driver_left() =
        capture("phone-portrait-412x915-driver-left", driverSide = DriverSide.LEFT)

    // Dark variant: the glass chrome, the card surfaces and the map style all
    // swap, and none of the light goldens above exercise that pairing.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_dark() = capture("head-unit-853x512-dark", darkTheme = true)

    // The music card offering the track that played last while no session is
    // live: the Playing card's layout with the placeholder art and a lone
    // play button.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_last_played() =
        capture(
            "head-unit-853x512-last-played",
            uiState = DashboardFixtures.state.copy(musicState = fakeLastPlayedState()),
        )

    // The 12-hour clock: the meridiem word beside the hero digits, after them
    // in English and before them in Japanese, as each language's pattern puts it.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_12_hour() = capture("head-unit-853x512-12-hour", is24Hour = false)

    @Test
    @Config(qualifiers = "ja-" + DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_12_hour_japanese() = capture("head-unit-853x512-12-hour-ja", is24Hour = false)

    // --- Route preview (issue #389 phase 3, nightly builds only): the speed
    // readout grows its route row under the address. The tests run the stable
    // build, where routing is off, so the state carries the route explicitly. ---

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_route() = capture("head-unit-853x512-route", uiState = DashboardFixtures.routeState)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_route_dark() =
        capture("head-unit-853x512-route-dark", darkTheme = true, uiState = DashboardFixtures.routeState)

    // The route row set to the time remaining (Settings → Navigation): the bare
    // duration, "18 min", in place of the arrival time.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_route_remaining() =
        capture("head-unit-853x512-route-remaining", uiState = DashboardFixtures.routeRemainingState)

    // The vehicle left the route: "Rerouting…" takes the arrival time's place.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_rerouting() =
        capture("head-unit-853x512-rerouting", uiState = DashboardFixtures.reroutingState)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_rerouting_dark() =
        capture("head-unit-853x512-rerouting-dark", darkTheme = true, uiState = DashboardFixtures.reroutingState)

    // The route choice card over the map: two routes found and a third being
    // searched for, then all three with the second chosen. The narrower
    // geometries show where the card goes when the map leaves it less room:
    // beside the clock on a phone in landscape, below it elsewhere.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_route_choice_finding() =
        capture("head-unit-853x512-route-choice-finding", uiState = DashboardFixtures.routeChoiceFindingState)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_route_choice_dark() =
        capture("head-unit-853x512-route-choice-dark", darkTheme = true, uiState = DashboardFixtures.routeChoiceState)

    @Test
    @Config(qualifiers = DashboardGeometries.FLOOR_800X480)
    fun dashboard_floor_route_choice() =
        capture("floor-800x480-route-choice", uiState = DashboardFixtures.routeChoiceState)

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun dashboard_phone_portrait_route_choice() =
        capture("phone-portrait-412x915-route-choice", uiState = DashboardFixtures.routeChoiceState)

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_LANDSCAPE_915X412)
    fun dashboard_phone_landscape_route_choice() =
        capture("phone-landscape-915x412-route-choice", uiState = DashboardFixtures.routeChoiceState)

    // The turn card over the map (issue #389 phase 4), in the choice card's
    // corner: a turn, a turn with the turn after next, and the destination on
    // the head unit, the turn in dark, and the turn on the narrower geometries,
    // where the card sits under the clock or, on a phone in portrait, at its
    // narrowest.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_turn_card() =
        capture("head-unit-853x512-turn-card", uiState = DashboardFixtures.routeTurnState)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_turn_card_dark() =
        capture("head-unit-853x512-turn-card-dark", darkTheme = true, uiState = DashboardFixtures.routeTurnState)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_turn_card_then() =
        capture("head-unit-853x512-turn-card-then", uiState = DashboardFixtures.routeTurnThenState)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_turn_card_arrive() =
        capture("head-unit-853x512-turn-card-arrive", uiState = DashboardFixtures.routeArriveState)

    // The largest Display size leaves the turn card less room above the speed
    // readout than the full card needs: the compact card shows instead.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_large_scale_turn_card() =
        capture("head-unit-853x512-large-turn-card", UiScale.LARGE, uiState = DashboardFixtures.routeTurnState)

    @Test
    @Config(qualifiers = DashboardGeometries.FLOOR_800X480)
    fun dashboard_floor_turn_card() = capture("floor-800x480-turn-card", uiState = DashboardFixtures.routeTurnState)

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun dashboard_phone_portrait_turn_card() =
        capture("phone-portrait-412x915-turn-card", uiState = DashboardFixtures.routeTurnState)

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_LANDSCAPE_915X412)
    fun dashboard_phone_landscape_turn_card() =
        capture("phone-landscape-915x412-turn-card", uiState = DashboardFixtures.routeTurnState)

    // The info card in the weather card's place beside the calendar, its default: the pair keeps its height, the info
    // card's warnings first.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_info_beside_calendar() =
        capture(
            "head-unit-853x512-info",
            uiState = DashboardFixtures.state.copy(info = sampleInfoSnapshot()),
            panels = PanelVisibility(info = true),
        )

    // The same at night, for the dark theme's tones on the card.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_info_beside_calendar_dark() =
        capture(
            "head-unit-853x512-info-dark",
            darkTheme = true,
            uiState = DashboardFixtures.state.copy(info = sampleInfoSnapshot()),
            panels = PanelVisibility(info = true),
        )

    // The info card alone in the pair (calendar and weather off) across the column's width.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun dashboard_head_unit_info_alone() =
        capture(
            "head-unit-853x512-info-alone",
            uiState = DashboardFixtures.state.copy(info = sampleInfoSnapshot()),
            panels = PanelVisibility(calendar = false, weather = false, info = true),
        )

    private fun capture(
        name: String,
        uiScale: UiScale = UiScale.MEDIUM,
        driverSide: DriverSide = DriverSide.RIGHT,
        darkTheme: Boolean = false,
        uiState: HomeUiState = DashboardFixtures.state,
        is24Hour: Boolean = PreviewDashboardSettings.is24Hour,
        panels: PanelVisibility = PreviewDashboardSettings.panels,
    ) {
        captureRoboImage(
            filePath = goldenPath("dashboard-$name"),
            roborazziOptions = ScreenshotCompareOptions,
        ) {
            DashboardForCapture(
                uiScale = uiScale,
                darkTheme = darkTheme,
                driverSide = driverSide,
                uiState = uiState,
                is24Hour = is24Hour,
                panels = panels,
            )
        }
    }
}
