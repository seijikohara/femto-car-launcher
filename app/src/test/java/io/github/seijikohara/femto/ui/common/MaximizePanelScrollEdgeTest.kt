package io.github.seijikohara.femto.ui.common

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import io.github.seijikohara.femto.data.apps.DrawerLayout
import io.github.seijikohara.femto.data.calendar.DayCell
import io.github.seijikohara.femto.data.calendar.EventItem
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.fakeAppEntry
import io.github.seijikohara.femto.testfixtures.fakeCalendarSnapshot
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.ui.drawer.AppDrawerUiState
import io.github.seijikohara.femto.ui.drawer.AppsPanel
import io.github.seijikohara.femto.ui.drawer.AppsPanelUiState
import io.github.seijikohara.femto.ui.drawer.DrawerOptions
import io.github.seijikohara.femto.ui.home.components.CalendarPanel
import io.github.seijikohara.femto.ui.home.components.WeatherPanel
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The maximize panels that scroll (weather, calendar, apps) mark where their content scrolls on: a divider at the top
 * edge while it can scroll back, one at the bottom edge while it can scroll forward ([ScrollEdgeFrame]), and the last
 * row stays reachable inside the scroller at the end.
 *
 * Each panel gets content taller than the head unit's 853x512 viewport. A divider that is hidden still takes its place
 * and keeps its node, so the test reads whether it is drawn off the rendered pixels: the divider's row against the
 * backdrop at the same height in the panel's side padding.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class MaximizePanelScrollEdgeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `weather panel marks the bottom edge at rest and the top edge at the end`() {
        rule.setContent {
            FemtoTheme {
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
        }

        assertEdgesAtRestAndAtEnd(lastRows = listOf(hasText("Weather data from", substring = true), hasText("Thu")))
    }

    @Test
    fun `calendar panel marks the bottom edge at rest and the top edge at the end`() {
        rule.setContent {
            FemtoTheme {
                CalendarPanel(
                    snapshot = fakeCalendarSnapshot(days = busyAgenda()),
                    is24Hour = true,
                    onOpenExternal = {},
                    onClose = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        assertEdgesAtRestAndAtEnd(lastRows = listOf(hasText("Event ${AGENDA_DAYS - 1}")))
    }

    @Test
    fun `apps panel grid marks the bottom edge at rest and the top edge at the end`() =
        assertAppsPanelEdges(DrawerLayout.GRID)

    @Test
    fun `apps panel list marks the bottom edge at rest and the top edge at the end`() =
        assertAppsPanelEdges(DrawerLayout.LIST)

    private fun assertAppsPanelEdges(layout: DrawerLayout) {
        val apps = (0 until APP_COUNT).map { fakeAppEntry(packageName = "com.app$it", label = "App %02d".format(it)) }
        rule.setContent {
            FemtoTheme {
                AppsPanel(
                    uiState =
                        AppsPanelUiState(
                            apps = AppDrawerUiState.Content(apps),
                            options = DrawerOptions.Default.copy(layout = layout),
                        ),
                    onAction = {},
                    onClose = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        assertEdgesAtRestAndAtEnd(lastRows = listOf(hasText("App %02d".format(APP_COUNT - 1))))
    }

    // At rest the content continues below the edge, so only the bottom divider is drawn. At the end it continues above,
    // so only the top one is, and every row [lastRows] matches lies whole inside the scroller.
    private fun assertEdgesAtRestAndAtEnd(lastRows: List<SemanticsMatcher>) {
        rule.waitForIdle()
        assertFalse(isDrawn(SCROLL_EDGE_TOP_TEST_TAG), "the top divider is drawn at rest")
        assertTrue(isDrawn(SCROLL_EDGE_BOTTOM_TEST_TAG), "the bottom divider is missing at rest")

        // One scroll far past the content's end: the scroll clamps, so this lands exactly on it.
        scroller().performSemanticsAction(SemanticsActions.ScrollBy) {
            assertTrue(it(0f, END_OF_CONTENT_PX), "the panel did not scroll")
        }
        rule.waitForIdle()

        assertTrue(isDrawn(SCROLL_EDGE_TOP_TEST_TAG), "the top divider is missing at the end")
        assertFalse(isDrawn(SCROLL_EDGE_BOTTOM_TEST_TAG), "the bottom divider is drawn at the end")
        val viewport = scroller().fetchSemanticsNode().boundsInRoot
        lastRows.forEach { row ->
            val bounds = rule.onNode(row).fetchSemanticsNode().boundsInRoot
            assertTrue(viewport.contains(bounds), "the last row $row $bounds is cut by the scroller $viewport")
        }
        rule.waitForIdle()
    }

    private fun scroller() = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))

    // Drawn when the divider's row differs from the backdrop at the same height just left of it, half way into the
    // panel's side padding ([FemtoDimens.CardPadding]), which no content reaches.
    private fun isDrawn(tag: String): Boolean {
        val bounds = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val y = bounds.center.y.toInt()
        val onDivider = bitmap.getPixel((bounds.left + bounds.width / 2).toInt(), y)
        val backdrop = bitmap.getPixel(
            (bounds.left - with(rule.density) { (FemtoDimens.CardPadding / 2).toPx() }).toInt(),
            y,
        )
        return onDivider != backdrop
    }

    private fun Rect.contains(other: Rect) =
        other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

    // One event a day over the repository's whole window: several times what the panel shows at once.
    private fun busyAgenda(): List<DayCell> =
        (0 until AGENDA_DAYS).map { offset ->
            DayCell(
                date = LocalDate.of(2026, 5, 1).plusDays(offset.toLong()),
                weekdayLetter = "D",
                events = listOf(EventItem(LocalTime.of(9, 0), "Event $offset")),
            )
        }

    private companion object {
        const val AGENDA_DAYS = 30
        const val APP_COUNT = 80

        // Far beyond any content here, so the clamped scroll ends on the content's end.
        const val END_OF_CONTENT_PX = 100_000f
    }
}
