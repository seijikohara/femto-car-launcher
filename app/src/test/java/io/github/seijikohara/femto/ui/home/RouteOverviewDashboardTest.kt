package io.github.seijikohara.femto.ui.home

import android.os.Looper
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.toSize
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.data.display.UiScale
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.MapPageOverviewRule
import io.github.seijikohara.femto.testfixtures.ScriptRecordingWebView
import io.github.seijikohara.femto.testfixtures.evaluatedScripts
import io.github.seijikohara.femto.testfixtures.reportPageLoaded
import io.github.seijikohara.femto.testfixtures.sendMapEvent
import io.github.seijikohara.femto.testfixtures.webViews
import io.github.seijikohara.femto.ui.home.components.CLEAR_ROUTE_OVERVIEW_SCRIPT
import io.github.seijikohara.femto.ui.home.components.DashboardScaffold
import io.github.seijikohara.femto.ui.home.components.DashboardTags
import io.github.seijikohara.femto.ui.home.components.GlassConfig
import io.github.seijikohara.femto.ui.home.components.MapConfig
import io.github.seijikohara.femto.ui.home.components.OVERVIEW_EVENT_KIND
import io.github.seijikohara.femto.ui.home.components.PanelVisibility
import io.github.seijikohara.femto.ui.home.components.ROUTE_OVERVIEW_MIN_SIDE_CSS_PX
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The dashboard's side of the route overview, at the 853 × 512 head unit unless a test names another display: what it
 * asks the OSM page to show the route in while the choice card is open, when the info cards step aside for it and
 * when they return, and how the zoom buttons step the overview. The map is the real WebMapView over a Robolectric
 * WebView (the page played as in WebMapViewReloadTest), so the request is read as the page receives it.
 *
 * Every length here is in the page's CSS px, one dp of the window's own density: the unit the page judges the
 * rectangle in, and the same at every Display size, which scales the dashboard's dp but not the page's pixels.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = DashboardGeometries.HEAD_UNIT_853X512, shadows = [ScriptRecordingWebView::class])
class RouteOverviewDashboardTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var uiState by mutableStateOf(DashboardFixtures.routeChoiceState)
    private var panels by mutableStateOf(PanelVisibility())
    private var calendarDateOnly by mutableStateOf(false)
    private val actions = mutableListOf<HomeAction>()

    @Test fun `no overview is asked for without a choice`() {
        uiState = DashboardFixtures.routeState
        showDashboard()
        assertEquals(emptyList(), page().evaluatedScripts.filter { "RouteOverview" in it })
    }

    @Test fun `with the info cards hidden the route is shown clear of every overlay`() {
        panels = NO_INFO_CARDS
        showDashboard()
        val rect = requestedRect()
        assertEquals(emptyList(), overlaysUnder(rect), "the overview $rect")
        assertTrue(minOf(rect.width, rect.height) >= ROUTE_OVERVIEW_MIN_SIDE_CSS_PX - TOLERANCE, "$rect")
    }

    // At the head unit the clock, the speed readout and the choice card leave no room for the routes beside the info
    // cards, so the cards step aside and the routes take the column they stood in.
    @Test fun `a choice on a crowded dashboard sends the info cards away and asks for the room they leave`() {
        uiState = DashboardFixtures.routeState
        showDashboard()
        openChoice()
        val rect = requestedRect()
        assertEquals(
            Triple(0, emptyList<String>(), true),
            Triple(count(DashboardTags.CARDS), overlaysUnder(rect), pageAcceptsRequest()),
            "the overview $rect of the map ${mapSize()}",
        )
    }

    // One request for the whole leave: the rectangle is the same with the cards fading, gone, or not yet measured.
    @Test fun `the request does not change while the info cards leave`() {
        uiState = DashboardFixtures.routeState
        showDashboard()
        openChoice()
        assertEquals(1, overviewScripts().size, "${overviewScripts()}")
    }

    // Only the cards go: what is placed beside them keeps the place it had with them, to the pixel. The clock is held
    // so the places are read once with the choice card laid out and the cards still fading, and again without them.
    // At the reduced tier, which fades without the scale that draws an entering choice card off its place.
    @Test fun `the info cards leaving moves neither the clock, the speed readout nor the choice card`() {
        uiState = DashboardFixtures.routeState
        showDashboard(motionTier = MotionTier.REDUCED)
        val before = placesOf(DashboardTags.CLOCK, DashboardTags.SPEED)
        rule.mainClock.autoAdvance = false
        uiState = DashboardFixtures.routeChoiceState
        advanceFrames(LEAVE_STARTED_FRAMES)
        val leaving = count(DashboardTags.CARDS) to placesOf(*BESIDE_THE_CARDS)
        rule.mainClock.autoAdvance = true
        settle()
        val gone = count(DashboardTags.CARDS) to placesOf(*BESIDE_THE_CARDS)
        // The choice card has no place before the choice: the one it takes with the cards still there stands in.
        val unmoved = before + leaving.second.last()
        assertEquals(listOf(1 to unmoved, 0 to unmoved), listOf(leaving, gone))
    }

    // The band wraps a date-only calendar and tells the dashboard its height, which places the speed readout above
    // it. The cards' leave must not read as a band of no height.
    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun `a portrait band that wraps its cards leaves the speed readout in place when it steps aside`() {
        uiState = DashboardFixtures.routeState
        panels = PanelVisibility(weather = false)
        calendarDateOnly = true
        showDashboard(UiScale.LARGE)
        val before = placesOf(DashboardTags.SPEED)
        openChoice()
        assertEquals(0 to before, count(DashboardTags.CARDS) to placesOf(DashboardTags.SPEED))
    }

    @Test
    @Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
    fun `where the routes fit beside the info cards the cards stay`() {
        uiState = DashboardFixtures.routeState
        showDashboard()
        openChoice()
        val rect = requestedRect()
        assertEquals(
            Triple(1, emptyList<String>(), true),
            Triple(
                count(DashboardTags.CARDS),
                overlaysUnder(rect, OVERLAYS + DashboardTags.CARDS),
                pageAcceptsRequest(),
            ),
            "the overview $rect of the map ${mapSize()}",
        )
    }

    @Test fun `the choice ending brings the info cards back`() {
        showDashboard()
        val aside = count(DashboardTags.CARDS)
        uiState = DashboardFixtures.routeState
        settle()
        assertEquals(0 to 1, aside to count(DashboardTags.CARDS))
    }

    // The driver pressed locate while the choice is still open: the page follows again and says the overview is gone.
    // The cards return, the host clears its request and sends no other, although the cards are measured again.
    @Test fun `the page leaving the overview brings the info cards back and ends the requests for that choice`() {
        showDashboard()
        val asked = overviewScripts()
        reportOverview(shown = true)
        reportOverview(shown = false)
        assertEquals(
            1 to asked + CLEAR_ROUTE_OVERVIEW_SCRIPT,
            count(DashboardTags.CARDS) to overviewScripts(),
        )
    }

    @Test fun `a new choice after an overview the driver left sends the info cards away again`() {
        showDashboard()
        reportOverview(shown = true)
        reportOverview(shown = false)
        val back = count(DashboardTags.CARDS)
        openChoice(session = 2L)
        assertEquals(
            Triple(1, 0, true),
            Triple(back, count(DashboardTags.CARDS), REQUEST.matches(overviewScripts().last())),
            "${overviewScripts()}",
        )
    }

    // The page's word that an overview is gone, arriving after the host itself replaced it for a new choice, is the
    // echo of the host's clear and no dismissal: the new choice keeps its request and the cards stay away.
    @Test fun `the old overview's end reported after a new choice began does not end the new one`() {
        showDashboard()
        reportOverview(shown = true)
        openChoice(session = 2L)
        reportOverview(shown = false)
        reportOverview(shown = true)
        assertEquals(
            0 to true,
            count(DashboardTags.CARDS) to REQUEST.matches(overviewScripts().last()),
            "${overviewScripts()}",
        )
    }

    // The dashboard's dp shrink to two thirds at the Small size, and the phone in landscape then has a rectangle clear
    // of every overlay that is 137 CSS px tall: over a floor counted in the dashboard's dp, under the page's.
    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_LANDSCAPE_915X412)
    fun `at the Small display size the rectangle asked for is one the page accepts`() {
        showDashboard(UiScale.SMALL)
        assertTrue(pageAcceptsRequest(), "the overview ${requestedRect()} of the map ${mapSize()}")
    }

    // The dashboard's dp grow to four thirds at the Large size, and the head unit's clear rectangle is 184 CSS px
    // wide: over the page's floor, under one counted in the dashboard's dp, which would ask for nothing.
    @Test fun `at the Large display size the page accepts the clear rectangle, and the host asks for it`() {
        panels = NO_INFO_CARDS
        showDashboard(UiScale.LARGE)
        val rect = requestedRect()
        assertEquals(
            emptyList<String>() to true,
            overlaysUnder(rect) to pageAcceptsRequest(),
            "the overview $rect of the map ${mapSize()}",
        )
    }

    // The overlays report their bounds only while a choice is open, through a modifier that joins nodes already laid
    // out: each must still learn where its node is, or the rectangle is the whole map.
    @Test fun `a choice opened on a dashboard already shown gets a rectangle clear of every overlay`() {
        uiState = DashboardFixtures.routeState
        panels = NO_INFO_CARDS
        showDashboard()
        uiState = DashboardFixtures.routeChoiceState
        settle()
        val rect = requestedRect()
        assertEquals(emptyList(), overlaysUnder(rect), "the overview $rect")
    }

    @Test fun `the zoom buttons step the overview only while the page shows it`() {
        showDashboard()
        tap(R.string.map_zoom_in_desc)
        assertEquals(listOf<HomeAction>(HomeAction.AdjustMapZoom(1)), zoomActions(), "before the overview shows")
        reportOverview(shown = true)
        tap(R.string.map_zoom_in_desc)
        tap(R.string.map_zoom_in_desc)
        tap(R.string.map_zoom_out_desc)
        assertEquals(1, requestedZoomSteps())
        assertEquals(listOf<HomeAction>(HomeAction.AdjustMapZoom(1)), zoomActions(), "the persisted zoom is untouched")
    }

    @Test fun `the zoom steps start from 0 for a new choice`() {
        showDashboard()
        reportOverview(shown = true)
        tap(R.string.map_zoom_in_desc)
        tap(R.string.map_zoom_in_desc)
        assertEquals(2, requestedZoomSteps())
        uiState =
            uiState.copy(
                activeRoute = uiState.activeRoute?.copy(choice = uiState.activeRoute?.choice?.copy(session = 2L)),
            )
        settle()
        assertEquals(0, requestedZoomSteps())
    }

    // The dashboard over the whole window, which the test's qualifiers size.
    private fun showDashboard(
        uiScale: UiScale = UiScale.MEDIUM,
        motionTier: MotionTier = MotionTier.STANDARD,
    ) {
        rule.setContent {
            FemtoTheme(uiScale = uiScale, motionTier = motionTier) {
                DashboardScaffold(
                    uiState = uiState,
                    is24Hour = true,
                    showClockSeconds = true,
                    speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                    temperatureUnit = TemperatureUnit.CELSIUS,
                    mapConfig = MapConfig(),
                    panels = panels,
                    glassConfig = GlassConfig(),
                    onAction = { actions += it },
                    modifier = Modifier.fillMaxSize(),
                    calendarDateOnly = calendarDateOnly,
                    motionTier = motionTier,
                    clock = DashboardFixtures.fixedClock,
                )
            }
        }
        settle()
        page().reportPageLoaded()
        settle()
    }

    // The fixture's choice, as the choice [session], on the dashboard shown.
    private fun openChoice(session: Long = 1L) {
        uiState =
            DashboardFixtures.routeChoiceState.let { state ->
                state.copy(
                    activeRoute = state.activeRoute?.copy(choice = state.activeRoute?.choice?.copy(session = session)),
                )
            }
        settle()
    }

    private fun page(): WebView =
        rule.activity.window.decorView
            .webViews()
            .single()

    // The page's `overview` event: the overview came on screen, or left it.
    private fun reportOverview(shown: Boolean) {
        page().sendMapEvent(OVERVIEW_EVENT_KIND, shown.toString())
        settle()
    }

    private fun tap(description: Int) {
        rule.onNodeWithContentDescription(rule.activity.getString(description)).performClick()
        rule.waitForIdle()
    }

    private fun zoomActions(): List<HomeAction> = actions.filterIsInstance<HomeAction.AdjustMapZoom>()

    // The overview calls among everything the host evaluated on the page: requests and clears, in order.
    private fun overviewScripts(): List<String> = page().evaluatedScripts.filter { "RouteOverview" in it }

    // The latest overview request's five arguments, as the page's numbers: top, right, bottom, left, zoom steps.
    private fun requestedArguments(): List<Double> =
        overviewScripts().let { scripts ->
            checkNotNull(scripts.mapNotNull { REQUEST.find(it) }.lastOrNull()) { "no overview request among $scripts" }
                .groupValues[1]
                .split(',')
                .map(String::toDouble)
        }

    // The map as the page measures it. The map fills the dashboard and the dashboard the composition's root, whose
    // size is read here: Robolectric never lays the WebView itself out.
    private fun mapSize(): Size =
        rule
            .onRoot()
            .fetchSemanticsNode()
            .size
            .toSize() / cssPx()

    // The rectangle the latest request leaves free (the map fills the dashboard from its top left corner).
    private fun requestedRect(): Rect =
        mapSize().let { map ->
            requestedArguments().map(Double::toFloat).let { (top, right, bottom, left) ->
                Rect(
                    left = map.width * left,
                    top = map.height * top,
                    right = map.width * (1 - right),
                    bottom = map.height * (1 - bottom),
                )
            }
        }

    private fun requestedZoomSteps(): Int = requestedArguments()[4].toInt()

    // The page's verdict on the latest request, by its own rule and never by the host's floor.
    private fun pageAcceptsRequest(): Boolean =
        mapSize().let { map ->
            requestedArguments().let { (top, right, bottom, left) ->
                MapPageOverviewRule.accepts(map.width.toDouble(), map.height.toDouble(), top, right, bottom, left)
            }
        }

    // The device pixels in a CSS px of the page: the window's density, without the Display size.
    private fun cssPx(): Float = rule.activity.resources.displayMetrics.density

    // The node's place in the dashboard, unclipped. Not the test API's dp bounds, which count in the dp of the
    // Display size the node is laid out at.
    private fun bounds(tag: String): Rect =
        rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().let { node ->
            Rect(node.positionInRoot / cssPx(), node.size.toSize() / cssPx())
        }

    private fun overlaysUnder(
        rect: Rect,
        overlays: List<String> = OVERLAYS,
    ): List<String> = overlays.filter { rect.overlapsBeyondTolerance(bounds(it)) }.map { "$it ${bounds(it)}" }

    // How many nodes carry [tag]: 0 once the element has left the composition.
    private fun count(tag: String): Int =
        rule
            .onAllNodes(hasTestTag(tag), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .size

    // Where each tagged node is, in device pixels, for comparing a place with itself to the pixel.
    private fun placesOf(vararg tags: String): List<Rect> =
        tags.map { tag ->
            rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().let { node ->
                Rect(node.positionInRoot, node.size.toSize())
            }
        }

    // Runs [frames] frames of a held clock, and the bridge's main-thread posts before each.
    private fun advanceFrames(frames: Int) =
        repeat(frames) {
            shadowOf(Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeByFrame()
        }

    // The shares go out to the thousandth: under a pixel of slack at these sizes.
    private fun Rect.overlapsBeyondTolerance(other: Rect): Boolean =
        left < other.right - TOLERANCE &&
            other.left < right - TOLERANCE &&
            top < other.bottom - TOLERANCE &&
            other.top < bottom - TOLERANCE

    // Runs the bridge's main-thread posts, then lets the composition settle.
    private fun settle() {
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
    }

    private companion object {
        const val TOLERANCE = 1f

        // The frames in which a new choice is laid out and the plan made from it starts the cards' exit: far fewer
        // than the exit takes.
        const val LEAVE_STARTED_FRAMES = 2

        val NO_INFO_CARDS = PanelVisibility(calendar = false, weather = false, music = false)

        // Every overlay a clear rectangle keeps off, on a dashboard without the info cards or a video.
        val OVERLAYS =
            listOf(
                DashboardTags.COMPASS,
                DashboardTags.MAP_CONTROLS,
                DashboardTags.CLOCK,
                DashboardTags.SPEED,
                DashboardTags.ROUTE_CHOICE,
                DashboardTags.DOCK,
            )

        // What is placed beside the info cards, or over the map they share.
        val BESIDE_THE_CARDS = arrayOf(DashboardTags.CLOCK, DashboardTags.SPEED, DashboardTags.ROUTE_CHOICE)
        val REQUEST = Regex("""^window\.setRouteOverview && window\.setRouteOverview\(([^)]*)\)$""")
    }
}
