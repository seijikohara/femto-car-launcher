package io.github.seijikohara.femto.ui.home.components

import io.github.seijikohara.femto.data.calendar.EventItem
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.test.assertEquals

/**
 * Decision table for [eventTimeRangeOrNull], the calendar panel's time line: both
 * bounds as a range, a start alone for an event that runs on past the day, an
 * open start for one that began earlier, and null (the panel's "All day") when
 * neither bound falls on the day.
 */
@RunWith(Parameterized::class)
internal class EventTimeRangeTest(
    private val start: LocalTime?,
    private val end: LocalTime?,
    private val expected: String?,
) {
    @Test
    fun `formats the bounds that fall on the day`() {
        val event = EventItem(time = start, title = "Event", endTime = end)

        assertEquals(expected, eventTimeRangeOrNull(event, DateTimeFormatter.ofPattern("HH:mm")))
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "start={0} end={1} -> {2}")
        fun cases(): List<Array<Any?>> =
            listOf(
                arrayOf(LocalTime.of(10, 30), LocalTime.of(11, 0), "10:30 – 11:00"),
                arrayOf(LocalTime.of(10, 30), null, "10:30"),
                arrayOf(null, LocalTime.of(11, 0), "– 11:00"),
                arrayOf(null, null, null),
            )
    }
}
