package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.calendar.CalendarSnapshot
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.fakeCalendarSnapshot
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The agenda calendar card: every day's events, no row for a free day, today's day number, a free day's no-events
 * line, the gap between the events of a day, the maximize tap on an event row, and the query-failed hint. The date-only card is `CalendarDateOnlyClickTest`;
 * the goldens pin the agenda's pixels.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class CalendarCardTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun renders_each_days_events_in_the_agenda_list() {
        val snapshot = fakeCalendarSnapshot()
        setCard(snapshot)
        // The agenda lists every day, so events from different days all render
        // simultaneously (no per-day selection).
        rule.onNodeWithText(snapshot.days[0].events[0].title).assertIsDisplayed()
        rule.onNodeWithText(snapshot.days[2].events[0].title).assertIsDisplayed()
    }

    @Test
    fun omits_days_without_events_from_the_agenda() {
        val snapshot = fakeCalendarSnapshot()
        setCard(snapshot)
        // The fixture's second day is a free day (and not today), so its gutter
        // day number must not render — free days no longer occupy agenda rows.
        rule.onAllNodesWithText("${snapshot.days[1].date.dayOfMonth}").assertCountEquals(0)
    }

    @Test
    fun shows_today_number_for_granted_snapshot() {
        val snapshot = fakeCalendarSnapshot()
        setCard(snapshot)
        // The day-of-month of the fixture's `today` renders at least once. Both the
        // hero head and today's agenda row show it, so a blank hero number still
        // passes. Compose has no assertCountIsAtLeast, so fetch the matching nodes.
        val dayNodes = rule.onAllNodesWithText("${snapshot.today.dayOfMonth}").fetchSemanticsNodes()
        assertTrue(dayNodes.isNotEmpty(), "expected the day-of-month to render at least once")
    }

    @Test
    fun shows_no_events_line_when_today_is_free() {
        setCard(
            fakeCalendarSnapshot(
                days = fakeCalendarSnapshot().days.map { it.copy(events = emptyList()) },
            ),
        )
        // Today stays in the agenda even with no events, carrying an explicit
        // no-events line instead of silently vanishing.
        rule.onNodeWithText(stringRes(R.string.calendar_no_events)).assertIsDisplayed()
    }

    @Test
    fun tapping_an_agenda_row_also_invokes_onExpand() {
        // The maximize tap sits on the whole populated agenda, not just the head,
        // so a tap on an event row (which carries no click of its own) still opens
        // the full-screen panel.
        var expanded = false
        val snapshot = fakeCalendarSnapshot()
        setCard(snapshot, onExpand = { expanded = true })
        val eventTitle = snapshot.days[0].events[0].title
        rule.onNodeWithText(eventTitle).performClickAndSettle(rule)
        assertTrue(expanded)
    }

    @Test
    fun shows_query_failed_message_when_the_provider_query_failed() {
        setCard(fakeCalendarSnapshot(queryFailed = true))
        rule.onNodeWithText(stringRes(R.string.calendar_query_failed)).assertIsDisplayed()
    }

    @Test
    fun `the events of a day sit 3 dp apart whatever the date gutter beside the first one`() {
        // The fixture's today carries two events, the first beside the day's gutter.
        val events = fakeCalendarSnapshot().days[0].events
        setCard(fakeCalendarSnapshot())
        rule.waitForIdle()
        val firstTitle = rule.onNodeWithText(events[0].title, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val secondTime = rule.onNodeWithText("14:00", useUnmergedTree = true).getUnclippedBoundsInRoot()
        // mdpi: a dp is one pixel, and the layout rounds to whole ones.
        assertEquals(3.dp, secondTime.top - firstTitle.bottom)
    }

    @Test
    fun `the agenda ends on the last day's marks, not on the blank below them`() {
        // The fixture's last day (Wed 6, Holiday): the blank below the numeral's
        // baseline may be clipped. Counting the line boxes' leading as part of the
        // row dropped a whole day on cards that had room for its marks.
        setCard(fakeCalendarSnapshot())
        rule.waitForIdle()
        val region = rule.onNode(ScrollRegion, useUnmergedTree = true).fetchSemanticsNode()
        val regionBottom = region.positionInRoot.y + region.size.height
        val numeral = rule.onNodeWithText("6", useUnmergedTree = true).fetchSemanticsNode()
        val title = rule.onNodeWithText("Holiday", useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(regionBottom >= numeral.positionInRoot.y + numeral.getAlignmentLinePosition(LastBaseline))
        assertTrue(regionBottom >= title.positionInRoot.y + title.getAlignmentLinePosition(LastBaseline))
        // The numeral's digits end on its baseline; the blank below it is clipped. (The
        // title keeps the deepest descent a script may need, its whole line box here.)
        assertTrue(regionBottom < numeral.positionInRoot.y + numeral.size.height)
    }

    @Test
    fun `today's first event ends the agenda on its marks, clipping the pill below the numeral`() {
        // Today alone, with one event: its gutter's tinted pill reaches the gutter's
        // inset below the numeral, past the event's marks. The pill may be clipped
        // there, so a card one pill edge too short still shows the event.
        val today = fakeCalendarSnapshot().days[0]
        setCard(fakeCalendarSnapshot(days = listOf(today.copy(events = today.events.take(1)))))
        rule.waitForIdle()
        val region = rule.onNode(ScrollRegion, useUnmergedTree = true).fetchSemanticsNode()
        val regionBottom = region.positionInRoot.y + region.size.height
        // The gutter's "1", not the head's.
        val numeral = rule
            .onNode(
                hasText("1") and hasAnyAncestor(ScrollRegion),
                useUnmergedTree = true,
            ).fetchSemanticsNode()
        assertTrue(regionBottom >= numeral.positionInRoot.y + numeral.getAlignmentLinePosition(LastBaseline))
        // The pill ends the gutter's inset below the numeral's line box.
        assertTrue(regionBottom < numeral.positionInRoot.y + numeral.size.height)
    }

    @Test
    fun `a loading card keeps the head's frame rather than collapsing`() {
        // Left to size itself (the weather card off), the card at cold start is as
        // tall as the head it shows once loaded, which the date-only card draws alone.
        rule.setContent {
            FemtoTheme {
                Column {
                    Box(Modifier.testTag(LOADING_TAG)) {
                        CalendarCard(snapshot = null, is24Hour = true, onExpand = {})
                    }
                    Box(Modifier.testTag(HEAD_TAG)) {
                        CalendarCard(snapshot = fakeCalendarSnapshot(), is24Hour = true, onExpand = {}, dateOnly = true)
                    }
                }
            }
        }
        rule.waitForIdle()
        val loading = rule.onNodeWithTag(LOADING_TAG).getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue(loading > 0.dp)
        assertEquals(rule.onNodeWithTag(HEAD_TAG).getUnclippedBoundsInRoot().let { it.bottom - it.top }, loading)
    }

    private fun setCard(
        snapshot: CalendarSnapshot,
        onExpand: () -> Unit = {},
    ) = rule.setContent {
        FemtoTheme {
            CalendarCard(snapshot = snapshot, is24Hour = true, onExpand = onExpand)
        }
    }

    private companion object {
        val ScrollRegion = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        const val LOADING_TAG = "loading-card"
        const val HEAD_TAG = "date-only-card"
    }
}
