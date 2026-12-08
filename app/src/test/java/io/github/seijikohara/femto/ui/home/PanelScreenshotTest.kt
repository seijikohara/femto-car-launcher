package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.seijikohara.femto.data.apps.DrawerIconSize
import io.github.seijikohara.femto.data.apps.DrawerLayout
import io.github.seijikohara.femto.data.calendar.DayCell
import io.github.seijikohara.femto.data.calendar.EventItem
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.data.routing.RouteConditions
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.DestinationPanelUnderTest
import io.github.seijikohara.femto.testfixtures.ScreenshotCompareOptions
import io.github.seijikohara.femto.testfixtures.TokyoStation
import io.github.seijikohara.femto.testfixtures.destinationState
import io.github.seijikohara.femto.testfixtures.fakeAppEntry
import io.github.seijikohara.femto.testfixtures.fakeCalendarSnapshot
import io.github.seijikohara.femto.testfixtures.fakeSavedPlace
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.testfixtures.goldenPath
import io.github.seijikohara.femto.ui.destination.LastFix
import io.github.seijikohara.femto.ui.destination.RenameDraft
import io.github.seijikohara.femto.ui.destination.RouteStep
import io.github.seijikohara.femto.ui.drawer.AppDrawerUiState
import io.github.seijikohara.femto.ui.drawer.AppsPanel
import io.github.seijikohara.femto.ui.drawer.AppsPanelUiState
import io.github.seijikohara.femto.ui.drawer.DrawerOptions
import io.github.seijikohara.femto.ui.home.components.CalendarCard
import io.github.seijikohara.femto.ui.home.components.CalendarPanel
import io.github.seijikohara.femto.ui.home.components.WeatherPanel
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime

/**
 * Calendar / weather maximize-panel goldens across a head-unit landscape and a
 * portrait geometry, plus the calendar card with its colour bars, its centred
 * hints and its free-day line. Same
 * recording flow as the music panel: goldens are
 * recorded on CI and committed from the artifact (macOS and Linux anti-alias
 * differently, so a local record would not match the CI runner).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelScreenshotTest {
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun calendar_panel_head_unit() =
        capture("calendar-panel-head-unit-853x512") {
            CalendarPanel(
                snapshot = fakeCalendarSnapshot(),
                is24Hour = true,
                onOpenExternal = {},
                onClose = {},
                modifier = Modifier.fillMaxSize(),
            )
        }

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun calendar_panel_portrait() =
        capture("calendar-panel-portrait-412x915") {
            CalendarPanel(
                snapshot = fakeCalendarSnapshot(),
                is24Hour = true,
                onOpenExternal = {},
                onClose = {},
                modifier = Modifier.fillMaxSize(),
            )
        }

    // Dark variant: the agenda's per-calendar colour bars and dots are the one
    // thing here that a dark scheme can break — they are curated colours drawn
    // over the glass rather than Material roles that follow the theme. Weather
    // and apps already have a dark golden; the calendar was the gap.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun calendar_panel_head_unit_dark() =
        capture("calendar-panel-head-unit-853x512-dark", darkTheme = true) {
            CalendarPanel(
                snapshot = COLOURED_CALENDAR,
                is24Hour = true,
                onOpenExternal = {},
                onClose = {},
                modifier = Modifier.fillMaxSize(),
            )
        }

    // The card's colour-bar path, which lays its event rows out apart from the
    // panel's: each bar spans its title's lines, and the time shares the
    // title's left edge.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun calendar_card_colour_bars_head_unit() =
        capture("calendar-card-head-unit-853x512-colour-bars") {
            CalendarCard(
                snapshot = COLOURED_CALENDAR,
                is24Hour = true,
                onExpand = {},
                modifier = Modifier.width(CALENDAR_CARD_WIDTH),
            )
        }

    // The card's centred hints, on a card narrow enough that each wraps: a
    // body-size message centred per line and inset by the card padding.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun calendar_card_permission_denied_head_unit() =
        capture("calendar-card-head-unit-853x512-permission-denied") {
            CalendarCard(
                snapshot = fakeCalendarSnapshot(hasCalendarAccess = false),
                is24Hour = true,
                onExpand = {},
                modifier = Modifier.size(HINT_CARD_WIDTH, STATE_CARD_HEIGHT),
            )
        }

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun calendar_card_query_failed_head_unit() =
        capture("calendar-card-head-unit-853x512-query-failed") {
            CalendarCard(
                snapshot = fakeCalendarSnapshot(queryFailed = true),
                is24Hour = true,
                onExpand = {},
                modifier = Modifier.size(HINT_CARD_WIDTH, STATE_CARD_HEIGHT),
            )
        }

    // A free day: only today stays, carrying the agenda's no-events line.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun calendar_card_no_events_head_unit() =
        capture("calendar-card-head-unit-853x512-no-events") {
            CalendarCard(
                snapshot = fakeCalendarSnapshot(days = listOf(DayCell(LocalDate.of(2026, 5, 1), "Fri", emptyList()))),
                is24Hour = true,
                onExpand = {},
                modifier = Modifier.size(CALENDAR_CARD_WIDTH, STATE_CARD_HEIGHT),
            )
        }

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun weather_panel_head_unit() =
        capture("weather-panel-head-unit-853x512") {
            WeatherPanel(
                snapshot = fakeWeatherSnapshot(),
                temperatureUnit = TemperatureUnit.CELSIUS,
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                is24Hour = true,
                onOpenExternal = {},
                onClose = {},
                modifier = Modifier.fillMaxSize(),
            )
        }

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun weather_panel_portrait() =
        capture("weather-panel-portrait-412x915") {
            WeatherPanel(
                snapshot = fakeWeatherSnapshot(),
                temperatureUnit = TemperatureUnit.CELSIUS,
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                is24Hour = true,
                onOpenExternal = {},
                onClose = {},
                modifier = Modifier.fillMaxSize(),
            )
        }

    // Dark variant: the weather charts draw from a curated dark palette
    // (temperature ramp, precipitation blue, UV scale) that the light-theme
    // goldens above never exercise.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun weather_panel_head_unit_dark() =
        capture("weather-panel-head-unit-853x512-dark", darkTheme = true) {
            WeatherPanel(
                snapshot = fakeWeatherSnapshot(),
                temperatureUnit = TemperatureUnit.CELSIUS,
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                is24Hour = true,
                onOpenExternal = {},
                onClose = {},
                modifier = Modifier.fillMaxSize(),
            )
        }

    // Apps maximize panel: the #273 fix is layout, not colour — the pinned dock,
    // the Recent row, and the full all-apps grid are visible together, none of
    // them collapsed to a single line. Head-unit + portrait geometries, plus a
    // dark variant (the grid/dock render over the dark glass chrome).
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun apps_panel_head_unit() = capture("apps-panel-head-unit-853x512") { AppsPanelSample() }

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun apps_panel_portrait() = capture("apps-panel-portrait-412x915") { AppsPanelSample() }

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun apps_panel_head_unit_dark() =
        capture("apps-panel-head-unit-853x512-dark", darkTheme = true) { AppsPanelSample() }

    // Destination panel with route preview (issue #389 phase 3, nightly builds
    // only): Show route under Open in maps app and on each saved place, the route condition
    // chips under it (one on), then the download confirmation that takes the
    // panel's body over. The tests run the stable build, where routing is off,
    // so the state turns it on explicitly.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun destination_panel_route_head_unit() =
        capture("destination-panel-head-unit-853x512-route") {
            DestinationPanelSample(RouteStep.Idle, conditions = RouteConditions(avoidTolls = true))
        }

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun destination_panel_route_download_head_unit() =
        capture("destination-panel-head-unit-853x512-route-download") {
            DestinationPanelSample(RouteStep.ConfirmDownload(bytes = 48_200_000L))
        }

    // The panel a long press on the map opens: the picked point in place of
    // the search, with Open in maps app and Show route.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun destination_panel_map_point_head_unit() =
        capture("destination-panel-head-unit-853x512-map-point") {
            DestinationPanelSample(RouteStep.Idle, pickedPoint = PlaceTarget.Point(35.658581, 139.745433))
        }

    // A place another app sent: a point with the name it came with, shown over its coordinates; and a share the
    // launcher could not read a place from, which says so under the search field.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun destination_panel_received_point_head_unit() =
        capture("destination-panel-head-unit-853x512-received-point") {
            DestinationPanelSample(
                RouteStep.Idle,
                pickedPoint = PlaceTarget.Point(33.845556, 132.765556),
                pickedLabel = "Matsuyama Castle",
            )
        }

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun destination_panel_received_unreadable_head_unit() =
        capture("destination-panel-head-unit-853x512-received-unreadable") {
            DestinationPanelSample(RouteStep.Idle, query = "", receivedUnreadable = true)
        }

    // Saved places the driver named: a typed place and a saved point carry a name over the line that says what they
    // were saved as, next to one that was never named, each row with its route, rename and delete buttons.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun destination_panel_named_places_head_unit() =
        capture("destination-panel-head-unit-853x512-named-places") {
            DestinationPanelSample(RouteStep.Idle, places = NamedPlaces)
        }

    // The row of the place being renamed turns into a name field with Save and Cancel; the other rows stay. A named
    // place starts with its name selected; an unnamed one (the dark capture) with an empty field that shows what it
    // was saved as.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun destination_panel_rename_head_unit() =
        capture("destination-panel-head-unit-853x512-rename") {
            DestinationPanelSample(
                RouteStep.Idle,
                places = NamedPlaces,
                renaming = RenameDraft(id = 1L, text = "Office"),
            )
        }

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun destination_panel_rename_head_unit_dark() =
        capture("destination-panel-head-unit-853x512-rename-dark", darkTheme = true) {
            DestinationPanelSample(RouteStep.Idle, places = NamedPlaces, renaming = RenameDraft(id = 3L, text = ""))
        }

    @Composable
    private fun DestinationPanelSample(
        route: RouteStep,
        pickedPoint: PlaceTarget.Point? = null,
        conditions: RouteConditions = RouteConditions(),
        places: List<SavedPlace> = DefaultPlaces,
        renaming: RenameDraft? = null,
        pickedLabel: String = "",
        query: String = "Central Station",
        receivedUnreadable: Boolean = false,
    ) {
        DestinationPanelUnderTest(
            uiState =
                destinationState(
                    query = query,
                    places = places,
                    routeAvailable = true,
                    geocoderAvailable = true,
                    route = route,
                    pickedPoint = pickedPoint,
                    pickedLabel = pickedLabel,
                    receivedUnreadable = receivedUnreadable,
                    conditions = conditions,
                    renaming = renaming,
                ),
            lastFix = LastFix(TokyoStation, elapsedRealtimeNanos = 0L),
            currentAddress = "1-9-1 Marunouchi",
        )
    }

    @Composable
    private fun AppsPanelSample() {
        // A 1x1 icon renders as a dot — the goldens verify the panel's LAYOUT
        // (pins + recents + grid coexisting), not icon art. Apps arrive
        // alphabetically sorted (AppsRepository.queryApps orders them), so the
        // fixture sorts to match — the A-Z rail buckets depend on it.
        val apps =
            listOf("Maps", "Music", "Phone", "Messages", "Calendar", "Weather", "Camera", "Clock", "Notes", "Settings")
                .sorted()
                .map { fakeAppEntry(packageName = "com.example.${it.lowercase()}", className = ".Main", label = it) }
        // Recents are recency-ordered (not alphabetical), a distinct signal.
        val recentLabels = setOf("Maps", "Weather", "Phone", "Music")
        AppsPanel(
            uiState =
                AppsPanelUiState(
                    apps = AppDrawerUiState.Content(apps = apps, recentApps = apps.filter { it.label in recentLabels }),
                    options =
                        DrawerOptions(
                            layout = DrawerLayout.GRID,
                            iconSize = DrawerIconSize.MEDIUM,
                            pinned = listOf("com.example.maps/.Main", "com.example.phone/.Main"),
                            hidden = emptySet(),
                        ),
                ),
            onAction = {},
            onClose = {},
            modifier = Modifier.fillMaxSize(),
        )
    }

    private companion object {
        // A card wide enough that the titles wrap only where they are long.
        val CALENDAR_CARD_WIDTH = 320.dp

        // A card narrow enough that the centred hints wrap, and a height for the
        // state captures, whose content would otherwise fill the window.
        val HINT_CARD_WIDTH = 180.dp
        val STATE_CARD_HEIGHT = 160.dp

        val DefaultPlaces =
            listOf(
                fakeSavedPlace(id = 1L, label = "Office", target = PlaceTarget.Query("1st & Pike, Seattle")),
                fakeSavedPlace(id = 2L, label = "Home", target = TokyoStation),
            )

        // A named typed place, a named point saved under its address, and a point never named.
        val NamedPlaces =
            listOf(
                fakeSavedPlace(
                    id = 1L,
                    label = "1st & Pike, Seattle",
                    target = PlaceTarget.Query("1st & Pike, Seattle"),
                    name = "Office",
                ),
                fakeSavedPlace(
                    id = 2L,
                    label = "1-9-1 Marunouchi",
                    target = TokyoStation,
                    name = "Home",
                ),
                fakeSavedPlace(id = 3L, label = "35.65858, 139.74543", target = PlaceTarget.Point(35.65858, 139.74543)),
            )

        // Two calendars with provider colours, so multipleCalendarsVisible opens the
        // colour-bar path. The default fixture leaves the bar off (one calendar, no
        // colours), which would have made a "colour bar" golden prove nothing.
        val COLOURED_CALENDAR =
            fakeCalendarSnapshot(
                multipleCalendarsVisible = true,
                days =
                    listOf(
                        DayCell(
                            LocalDate.of(2026, 5, 1),
                            "Fri",
                            listOf(
                                EventItem(
                                    LocalTime.of(10, 30),
                                    "Team standup",
                                    endTime = LocalTime.of(11, 0),
                                    location = "Room 4",
                                    color = 0xFF4285F4.toInt(),
                                ),
                                EventItem(
                                    LocalTime.of(14, 0),
                                    "Pick up kids",
                                    endTime = LocalTime.of(14, 30),
                                    color = 0xFFEA4335.toInt(),
                                ),
                            ),
                        ),
                        DayCell(LocalDate.of(2026, 5, 2), "Sat", emptyList()),
                        DayCell(
                            LocalDate.of(2026, 5, 3),
                            "Sun",
                            listOf(EventItem(LocalTime.of(9, 0), "Brunch", color = 0xFF34A853.toInt())),
                        ),
                        DayCell(
                            LocalDate.of(2026, 5, 6),
                            "Wed",
                            listOf(EventItem(null, "Holiday", color = 0xFFFBBC04.toInt())),
                        ),
                    ),
            )
    }

    private fun capture(
        name: String,
        darkTheme: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        captureRoboImage(filePath = goldenPath(name), roborazziOptions = ScreenshotCompareOptions) {
            FemtoTheme(darkTheme = darkTheme) {
                if (darkTheme) {
                    // The glass panel is translucent; the light captures read fine
                    // over Robolectric's white window, but a dark capture needs a
                    // theme backdrop behind the glass or it renders milky.
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
                } else {
                    content()
                }
            }
        }
    }
}
