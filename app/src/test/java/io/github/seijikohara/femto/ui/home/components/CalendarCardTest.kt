package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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

    private fun setCard(
        snapshot: CalendarSnapshot,
        onExpand: () -> Unit = {},
    ) = rule.setContent {
        FemtoTheme {
            CalendarCard(snapshot = snapshot, is24Hour = true, onExpand = onExpand)
        }
    }
}
