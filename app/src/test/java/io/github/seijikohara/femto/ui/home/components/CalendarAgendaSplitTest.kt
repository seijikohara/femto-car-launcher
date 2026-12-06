package io.github.seijikohara.femto.ui.home.components

import io.github.seijikohara.femto.data.calendar.DayCell
import io.github.seijikohara.femto.data.calendar.EventItem
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertEquals

/**
 * The landscape calendar panel's two-column split: earlier days fill the left
 * column until it carries half the agenda's weight (a free day weighs one, a
 * busy day its event count), later days go right, and the right column always
 * gets at least one day.
 */
class CalendarAgendaSplitTest {
    @Test
    fun `a lone day goes right`() {
        val days = listOf(day(1, events = 2))

        assertEquals(emptyList<DayCell>() to days, days.splitAgendaColumns())
    }

    @Test
    fun `free days split down the middle`() {
        val days = (1..4).map { day(it, events = 0) }

        assertEquals(days.take(2) to days.drop(2), days.splitAgendaColumns())
    }

    @Test
    fun `a busy first day fills the left column alone`() {
        // Five events against three free days: the first day already carries more
        // than half the weight.
        val days = listOf(day(1, events = 5)) + (2..4).map { day(it, events = 0) }

        assertEquals(days.take(1) to days.drop(1), days.splitAgendaColumns())
    }

    @Test
    fun `the last day goes right even when the left is still light`() {
        // The left column holds two of eight weight when the busy last day comes
        // up; by weight it would go left, but the right column must not stay empty.
        val days = listOf(day(1, events = 0), day(2, events = 0), day(3, events = 6))

        assertEquals(days.take(2) to days.drop(2), days.splitAgendaColumns())
    }

    private fun day(
        dayOfMonth: Int,
        events: Int,
    ) = DayCell(
        date = LocalDate.of(2026, 5, dayOfMonth),
        weekdayLetter = "D$dayOfMonth",
        events = (1..events).map { EventItem(time = LocalTime.of(8 + it, 0), title = "Event $it") },
    )
}
