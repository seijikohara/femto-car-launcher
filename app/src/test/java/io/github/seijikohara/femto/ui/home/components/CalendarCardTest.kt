package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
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
    fun `the last day stays on a card a pixel short of its line boxes`() {
        // The fixture's last day (Wed 6, Holiday). Left to size itself, the card shows
        // the day down to its line boxes; a pixel shorter, it cuts the blank below the
        // numeral's baseline rather than drop the day, as counting the line boxes'
        // leading as part of the row once did on cards that had room for its marks.
        setCappedCard(fakeCalendarSnapshot())
        val looseBottom = regionBottom()
        val numeral = rule.onNodeWithText("6", useUnmergedTree = true).fetchSemanticsNode()
        assertTrue(looseBottom >= numeral.positionInRoot.y + numeral.size.height)

        cutCardByOnePixel()
        val cutBottom = regionBottom()
        val title = rule.onNodeWithText("Holiday", useUnmergedTree = true).fetchSemanticsNode()
        assertEquals(looseBottom - 1f, cutBottom)
        assertTrue(cutBottom >= numeral.positionInRoot.y + numeral.getAlignmentLinePosition(LastBaseline))
        assertTrue(cutBottom >= title.positionInRoot.y + title.getAlignmentLinePosition(LastBaseline))
    }

    @Test
    fun `today's pill shows whole where the card has room and is cut below the numeral where it has not`() {
        // Today alone, with one event: its gutter's tinted pill reaches the gutter's
        // inset below the numeral's line box, past the event's marks. Left to size
        // itself, the card shows the pill whole; a pixel shorter, it cuts the pill
        // below the numeral rather than drop the event.
        val today = fakeCalendarSnapshot().days[0]
        setCappedCard(fakeCalendarSnapshot(days = listOf(today.copy(events = today.events.take(1)))))
        val looseBottom = regionBottom()
        // The gutter's "1", not the head's.
        val numeral = rule
            .onNode(
                hasText("1") and hasAnyAncestor(ScrollRegion),
                useUnmergedTree = true,
            ).fetchSemanticsNode()
        assertTrue(looseBottom > numeral.positionInRoot.y + numeral.size.height)

        cutCardByOnePixel()
        val cutBottom = regionBottom()
        assertEquals(looseBottom - 1f, cutBottom)
        assertTrue(cutBottom >= numeral.positionInRoot.y + numeral.getAlignmentLinePosition(LastBaseline))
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

    // The card under a height cap, none until cutCardByOnePixel sets one.
    private var cap by mutableStateOf(Dp.Unspecified)

    private fun setCappedCard(snapshot: CalendarSnapshot) {
        rule.setContent {
            FemtoTheme {
                Box(Modifier.heightIn(max = cap).testTag(CAPPED_TAG)) {
                    CalendarCard(snapshot = snapshot, is24Hour = true, onExpand = {})
                }
            }
        }
        rule.waitForIdle()
    }

    private fun cutCardByOnePixel() {
        cap = rule.onNodeWithTag(CAPPED_TAG).getUnclippedBoundsInRoot().height - with(rule.density) { 1.toDp() }
        rule.waitForIdle()
    }

    private fun regionBottom(): Float =
        rule.onNode(ScrollRegion, useUnmergedTree = true).fetchSemanticsNode().let { region ->
            region.positionInRoot.y + region.size.height
        }

    private companion object {
        val ScrollRegion = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        const val CAPPED_TAG = "capped-card"
        const val LOADING_TAG = "loading-card"
        const val HEAD_TAG = "date-only-card"
    }
}
