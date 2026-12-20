package io.github.seijikohara.femto.i18n

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.seijikohara.femto.data.apps.DrawerIconSize
import io.github.seijikohara.femto.data.apps.DrawerLayout
import io.github.seijikohara.femto.data.infopanel.InfoPanelSnapshot
import io.github.seijikohara.femto.data.infopanel.SourceApproval
import io.github.seijikohara.femto.data.music.QueueEntry
import io.github.seijikohara.femto.data.music.RepeatMode
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.MainLooperDrainRule
import io.github.seijikohara.femto.testfixtures.MapBackdrop
import io.github.seijikohara.femto.testfixtures.RobolectricHaze
import io.github.seijikohara.femto.testfixtures.SettingsForCapture
import io.github.seijikohara.femto.testfixtures.TRANSITION_BOUND_MS
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.testfixtures.climbingSCurveTrip
import io.github.seijikohara.femto.testfixtures.endIdle
import io.github.seijikohara.femto.testfixtures.fakeAppEntry
import io.github.seijikohara.femto.testfixtures.fakeCalendarSnapshot
import io.github.seijikohara.femto.testfixtures.fakeDiagnosticSections
import io.github.seijikohara.femto.testfixtures.fakeKnownInfoSource
import io.github.seijikohara.femto.testfixtures.fakeNowPlaying
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.testfixtures.routingOfferedSettingsState
import io.github.seijikohara.femto.testfixtures.selectedTripUiState
import io.github.seijikohara.femto.ui.diagnostics.DiagnosticsScreen
import io.github.seijikohara.femto.ui.diagnostics.DiagnosticsUiState
import io.github.seijikohara.femto.ui.drawer.AppDrawerUiState
import io.github.seijikohara.femto.ui.drawer.AppsPanel
import io.github.seijikohara.femto.ui.drawer.AppsPanelUiState
import io.github.seijikohara.femto.ui.drawer.DrawerOptions
import io.github.seijikohara.femto.ui.home.components.CalendarPanel
import io.github.seijikohara.femto.ui.home.components.InfoCard
import io.github.seijikohara.femto.ui.home.components.InfoPanel
import io.github.seijikohara.femto.ui.home.components.NowPlayingPanel
import io.github.seijikohara.femto.ui.home.components.TripListItem
import io.github.seijikohara.femto.ui.home.components.TripPanel
import io.github.seijikohara.femto.ui.home.components.WeatherPanel
import io.github.seijikohara.femto.ui.home.components.rememberTripScenePalette
import io.github.seijikohara.femto.ui.home.components.sampleInfoSnapshot
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.settings.SettingsCategoryId
import io.github.seijikohara.femto.ui.settings.SettingsUiState
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertTrue

/**
 * Every text the app writes on its main surfaces comes from the string resources. Under the accented pseudolocale a
 * translatable string is drawn accented and bracketed, so a plain English word left over is copy written in Kotlin,
 * which no translation can reach. The words the app does not write itself are taken out first: the
 * `translatable="false"` strings, the unit symbols, the platform's month and weekday names, and every string in the
 * fixture state the surface is drawn from (see [UnlocalizedWords]). Text drawn on a canvas is not in the semantics tree, so this check
 * does not see it.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "$PSEUDOLOCALE-${DashboardGeometries.HEAD_UNIT_853X512}")
internal class PseudolocaleTextTest(
    private val surface: Surface,
) {
    @get:Rule(order = 0)
    val drainRule = MainLooperDrainRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    @Test
    fun every_text_the_app_writes_comes_from_the_resources() {
        // Held, because the trip panel's playhead never lets the clock go idle; the run covers every enter transition.
        rule.mainClock.autoAdvance = false
        rule.setContent { RobolectricHaze { FemtoTheme { surface.Content() } } }
        rule.mainClock.advanceTimeBy(TRANSITION_BOUND_MS)
        val drawn = rule.drawnTexts()
        val words = UnlocalizedWords(surface.fixtureData)
        val leaks = drawn.associateWith(words::of).filterValues { it.isNotEmpty() }
        if (surface.settles) rule.endIdle()
        check(drawn.any(String::hasPseudolocalizedRun)) { "The $surface drew no $PSEUDOLOCALE text" }
        assertTrue(
            leaks.isEmpty(),
            "The $surface draws text that is not in the string resources:\n" +
                leaks.entries.joinToString("\n") { (text, found) -> "  \"$text\" (${found.joinToString()})" } +
                "\nMove each into res/values/strings.xml with every translation, or mark it translatable=\"false\" " +
                "if it reads the same in every language (the Translations rule in .claude/rules/design-system.md).",
        )
    }

    /** A surface the check draws, with the fixture state it draws from. */
    internal sealed class Surface(
        private val name: String,
    ) {
        abstract val fixtureData: Any?

        /** False for a surface that animates forever, so the test cannot end on an idle frame. */
        open val settles: Boolean = true

        @Composable
        abstract fun Content()

        override fun toString() = name
    }

    private object Dashboard : Surface("dashboard") {
        override val fixtureData by lazy { DashboardFixtures.state }

        @Composable
        override fun Content() =
            TestDashboard(
                uiState = fixtureData,
                clock = DashboardFixtures.fixedClock,
                mapSurface = { _, config -> MapBackdrop(darkTheme = false, mapConfig = config) },
            )
    }

    private object Weather : Surface("weather panel") {
        override val fixtureData by lazy { fakeWeatherSnapshot() }

        @Composable
        override fun Content() =
            WeatherPanel(
                snapshot = fixtureData,
                temperatureUnit = TemperatureUnit.CELSIUS,
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                is24Hour = true,
                onOpenExternal = {},
                onClose = {},
                modifier = Modifier.fillMaxSize(),
            )
    }

    private object Calendar : Surface("calendar panel") {
        override val fixtureData by lazy { fakeCalendarSnapshot() }

        @Composable
        override fun Content() =
            CalendarPanel(
                snapshot = fixtureData,
                is24Hour = true,
                onOpenExternal = {},
                onClose = {},
                modifier = Modifier.fillMaxSize(),
            )
    }

    private object Apps : Surface("apps panel") {
        override val fixtureData by lazy {
            val apps =
                listOf("Calendar", "Maps", "Music", "Phone").map {
                    fakeAppEntry(packageName = "com.example.${it.lowercase()}", className = ".Main", label = it)
                }
            AppsPanelUiState(
                apps = AppDrawerUiState.Content(apps = apps, recentApps = apps.take(2)),
                options =
                    DrawerOptions(
                        layout = DrawerLayout.GRID,
                        iconSize = DrawerIconSize.MEDIUM,
                        pinned = listOf("com.example.maps/.Main"),
                        hidden = emptySet(),
                    ),
            )
        }

        @Composable
        override fun Content() =
            AppsPanel(uiState = fixtureData, onAction = {}, onClose = {}, modifier = Modifier.fillMaxSize())
    }

    private object MusicPlayer : Surface("music player") {
        override val fixtureData by lazy {
            fakeNowPlaying(
                canSeek = true,
                canShuffle = true,
                canRepeat = true,
                canSkipToQueueItem = true,
                repeatMode = RepeatMode.ALL,
                queue = listOf(QueueEntry(1L, "Next Track", "The Wayfinders")),
            )
        }

        @Composable
        override fun Content() =
            NowPlayingPanel(
                nowPlaying = fixtureData,
                onCommand = {},
                onLaunchSource = {},
                onClose = {},
                modifier = Modifier.fillMaxSize(),
            )
    }

    private object Trip : Surface("trip panel") {
        private const val TRIP_ID = 2L

        // 2026-05-28 08:26:40 UTC.
        private const val TRIP_START_MS = 1_779_956_800_000L

        override val fixtureData by lazy {
            listOf(
                TripListItem(TRIP_ID, TRIP_START_MS, TRIP_START_MS + 590_000L, pointCount = 60, isCurrent = true),
                TripListItem(1L, TRIP_START_MS - 86_400_000L, TRIP_START_MS - 84_000_000L, 412, isCurrent = false),
            )
        }

        override val settles = false

        @Composable
        override fun Content() {
            val palette = rememberTripScenePalette()
            TripPanel(
                uiState =
                    selectedTripUiState(
                        trip = climbingSCurveTrip(tripId = TRIP_ID, startMs = TRIP_START_MS, stepMs = 10_000L),
                        palette = palette,
                        tripId = TRIP_ID,
                        trips = fixtureData,
                    ),
                onAction = {},
                onClose = {},
                palette = palette,
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                settled = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    private object Diagnostics : Surface("diagnostics screen") {
        override val fixtureData by lazy { DiagnosticsUiState(sections = fakeDiagnosticSections(issue = true)) }

        @Composable
        override fun Content() =
            DiagnosticsScreen(uiState = fixtureData, onAction = {}, onBack = {}, modifier = Modifier.fillMaxSize())
    }

    private object Info : Surface("info panel") {
        override val fixtureData by lazy { sampleInfoSnapshot() }

        @Composable
        override fun Content() = InfoPanel(snapshot = fixtureData, onClose = {}, modifier = Modifier.fillMaxSize())
    }

    // The empty card, with apps waiting for approval, so the count draws.
    private object InfoEmpty : Surface("info card empty") {
        override val fixtureData by lazy { InfoPanelSnapshot(nowMs = 0, sources = emptyList(), pendingApps = 2) }

        @Composable
        override fun Content() = InfoCard(snapshot = fixtureData, onExpand = {})
    }

    // The Panels category with an app waiting for approval and one allowed, so the info sources' rows draw.
    private object InfoSources : Surface("settings info sources") {
        override val fixtureData by lazy {
            SettingsUiState.Initial.copy(
                infoSources =
                    listOf(
                        fakeKnownInfoSource(),
                        fakeKnownInfoSource(
                            packageName = "com.example.charger",
                            label = "Charger",
                            approval = SourceApproval.APPROVED,
                        ),
                    ),
            )
        }

        @Composable
        override fun Content() = SettingsForCapture(initialCategory = SettingsCategoryId.PANELS, uiState = fixtureData)
    }

    // Every category from the state that offers routing, the one state that lists all of them.
    private class Settings(
        private val category: SettingsCategoryId,
    ) : Surface("settings ${category.name.lowercase()}") {
        override val fixtureData by lazy { routingOfferedSettingsState() }

        @Composable
        override fun Content() = SettingsForCapture(initialCategory = category, uiState = fixtureData)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> =
            (
                listOf(
                    Dashboard,
                    Weather,
                    Calendar,
                    Info,
                    InfoEmpty,
                    Apps,
                    MusicPlayer,
                    Trip,
                    Diagnostics,
                    InfoSources,
                ) +
                    SettingsCategoryId.entries.map(::Settings)
            ).map { arrayOf<Any>(it) }
    }
}
