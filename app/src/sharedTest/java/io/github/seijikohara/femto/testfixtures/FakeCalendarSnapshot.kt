package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.calendar.CalendarSnapshot
import io.github.seijikohara.femto.data.calendar.DayCell
import io.github.seijikohara.femto.data.calendar.EventItem
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

internal fun fakeCalendarSnapshot(
    today: LocalDate = LocalDate.of(2026, 5, 1),
    // The locale the labels below are written in; a caller that passes labels of
    // another language passes their locale with them.
    locale: Locale = Locale.ENGLISH,
    weekday: String = "Friday",
    monthLabel: String = "May 2026",
    monthLabelFallbacks: List<String> = emptyList(),
    days: List<DayCell> =
        listOf(
            DayCell(
                LocalDate.of(2026, 5, 1),
                "Fri",
                listOf(
                    EventItem(LocalTime.of(10, 30), "Team standup", endTime = LocalTime.of(11, 0), location = "Room 4"),
                    EventItem(LocalTime.of(14, 0), "Pick up kids", endTime = LocalTime.of(14, 30)),
                ),
            ),
            DayCell(LocalDate.of(2026, 5, 2), "Sat", emptyList()),
            DayCell(LocalDate.of(2026, 5, 3), "Sun", listOf(EventItem(LocalTime.of(9, 0), "Brunch"))),
            DayCell(LocalDate.of(2026, 5, 4), "Mon", emptyList()),
            DayCell(LocalDate.of(2026, 5, 5), "Tue", emptyList()),
            DayCell(LocalDate.of(2026, 5, 6), "Wed", listOf(EventItem(null, "Holiday"))),
        ),
    hasCalendarAccess: Boolean = true,
    queryFailed: Boolean = false,
    // Gates the per-calendar colour bar. False by default so the existing captures
    // stay byte-identical; a caller that wants the bar must also give its events a
    // non-zero EventItem.color, exactly as the provider does.
    multipleCalendarsVisible: Boolean = false,
): CalendarSnapshot =
    CalendarSnapshot(
        today = today,
        locale = locale,
        weekday = weekday,
        monthLabel = monthLabel,
        monthLabelFallbacks = monthLabelFallbacks,
        days = days,
        hasCalendarAccess = hasCalendarAccess,
        queryFailed = queryFailed,
        multipleCalendarsVisible = multipleCalendarsVisible,
    )

/**
 * The head's month line of [fakeCalendarSnapshot] as its semantics read it: the label as written. The head draws it
 * uppercased but gives a screen reader the label in normal case.
 */
internal val FAKE_CALENDAR_HEAD_MONTH = fakeCalendarSnapshot().monthLabel
