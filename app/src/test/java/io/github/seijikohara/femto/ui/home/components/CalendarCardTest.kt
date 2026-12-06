package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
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
import kotlin.test.assertTrue

/**
 * The agenda calendar card: a free day's no-events line, the maximize tap on an event row, and the query-failed hint.
 * The date-only card is `CalendarDateOnlyClickTest`; the goldens pin the agenda's pixels.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class CalendarCardTest {
    @get:Rule
    val rule = createComposeRule()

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

    private fun setCard(
        snapshot: CalendarSnapshot,
        onExpand: () -> Unit = {},
    ) = rule.setContent {
        FemtoTheme {
            CalendarCard(snapshot = snapshot, is24Hour = true, onExpand = onExpand)
        }
    }
}
