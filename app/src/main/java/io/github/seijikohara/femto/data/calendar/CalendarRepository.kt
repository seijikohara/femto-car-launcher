package io.github.seijikohara.femto.data.calendar

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.Cursor
import android.provider.CalendarContract
import android.util.Log
import io.github.seijikohara.femto.data.clock.ClockTick
import io.github.seijikohara.femto.data.common.broadcastFlow
import io.github.seijikohara.femto.data.common.hasReadCalendarPermission
import io.github.seijikohara.femto.data.system.SystemPermissionSignals
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

private const val TAG = "CalendarRepository"

/**
 * Calendar surface for the dashboard.
 *
 * Combines two upstream signals — the wall clock (so today / weekday /
 * month follow real time without an extra timer) and the events provider
 * (so the per-day events refresh when the user edits a calendar event). The
 * events query window is `today + WINDOW_DAYS` so the card can render a vertical
 * scrollable list of the coming days; each day's full event list is attached to
 * its day cell (days with no events are present too, with an empty list).
 *
 * When `READ_CALENDAR` is denied the snapshot still emits from the clock
 * alone, but with `hasCalendarAccess = false` so the card renders the denial
 * message rather than a hollow strip. The calling UI treats a null snapshot
 * as "loading"; a non-null snapshot with `hasCalendarAccess = true` and an
 * empty events list means "granted but nothing scheduled". An unexpected
 * provider fault (anything other than the mid-stream `SecurityException`
 * revoke) sets `queryFailed = true` so an empty list never fakes that
 * "nothing scheduled" contract.
 */
internal class CalendarRepository(
    private val context: Context,
    private val clockFlow: Flow<ClockTick>,
    private val hiddenCalendarIds: Flow<Set<Long>>,
    // Read per rebuild rather than captured at construction: the repository
    // outlives timezone and locale changes (a phone mounted as car nav crosses
    // borders), and captured values would pin the agenda to the old zone /
    // labels until the process dies.
    private val zoneProvider: () -> ZoneId = ZoneId::systemDefault,
    private val localeProvider: () -> Locale = Locale::getDefault,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    fun snapshotFlow(): Flow<CalendarSnapshot?> =
        combine(
            // The snapshot depends on the calendar date, the permission state,
            // the zone, and the locale — not on the tick's minute. Keying the
            // clock side on those drops the old once-a-minute full 30-day
            // Instances scan (recurrence expansion included) while keeping the
            // ≤1-minute pickup of a timezone change that the per-tick rebuild
            // provided. [SystemPermissionSignals.refreshes] re-reads the key as
            // well, so a runtime grant shows the events at once instead of at
            // the next minute tick; onStart(Unit) lets the first tick through
            // alone. The locale broadcast, which the system sends for the
            // device's language and for one picked for this app alone, does the
            // same for the labels; it reports once when it registers.
            combine(
                clockFlow,
                SystemPermissionSignals.refreshes.onStart { emit(Unit) },
                context.broadcastFlow(IntentFilter(Intent.ACTION_LOCALE_CHANGED)) { },
            ) { tick, _, _ ->
                SnapshotKey(tick.date, context.hasReadCalendarPermission(), zoneProvider(), localeProvider())
            }.distinctUntilChanged(),
            calendarChangeFlow(context).onStart { emit(Unit) },
            hiddenCalendarIds,
        ) { key, _, hidden ->
            // The build consumes the key's own values (not fresh provider
            // reads) so the snapshot always matches the key that produced it.
            buildSnapshot(key.date, key.granted, key.zone, key.locale, hidden)
        }.distinctUntilChanged().flowOn(ioDispatcher)

    private data class SnapshotKey(
        val date: LocalDate,
        val granted: Boolean,
        val zone: ZoneId,
        val locale: Locale,
    )

    private fun buildSnapshot(
        today: LocalDate,
        granted: Boolean,
        zone: ZoneId,
        locale: Locale,
        hidden: Set<Long>,
    ): CalendarSnapshot {
        // null marks a provider fault (see readWindow); the days still build
        // from the clock alone so the strip never disappears.
        val scan = if (granted) readWindow(today, zone, hidden) else WindowScan.Empty
        val days = (0 until WINDOW_DAYS).map { offset ->
            val date = today.plusDays(offset.toLong())
            DayCell(
                date = date,
                weekdayLetter = date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale),
                events = scan?.eventsByDay?.get(date).orEmpty(),
            )
        }
        return CalendarSnapshot(
            today = today,
            locale = locale,
            weekday = today.dayOfWeek.getDisplayName(TextStyle.FULL, locale),
            monthLabel = monthYearLabel(today, locale),
            monthLabelFallbacks = monthLabelFallbacks(today, locale),
            days = days,
            hasCalendarAccess = granted,
            queryFailed = scan == null,
            // A per-event color bar only tells calendars apart when the events
            // actually on screen span more than one calendar — distinct
            // CALENDAR_IDs, not distinct colors, so a single calendar whose events
            // carry per-event color overrides sprouts no indicators. readWindow
            // counts an id only once its row lands on a rendered day, so an
            // overlapping row clamped out of the window cannot raise the gate on
            // its own. The denied path is an empty scan and the query-failed path
            // is null; both leave it false.
            multipleCalendarsVisible = (scan?.calendarIds?.size ?: 0) > 1,
        )
    }

    /**
     * Build the `Instances` content URI for the `today .. today + WINDOW_DAYS`
     * window. `Instances` requires the begin / end millis embedded as path ids
     * rather than passed as a selection.
     */
    private fun windowUri(
        today: LocalDate,
        zone: ZoneId,
    ) = CalendarContract.Instances.CONTENT_URI
        .buildUpon()
        .let {
            ContentUris.appendId(it, today.atStartOfDay(zone).toInstant().toEpochMilli())
        }.let {
            ContentUris.appendId(
                it,
                today
                    .plusDays(WINDOW_DAYS.toLong())
                    .atStartOfDay(zone)
                    .toInstant()
                    .toEpochMilli(),
            )
        }.build()

    /**
     * One window scan: the day-grouped events plus the distinct calendars they
     * came from. [calendarIds] feeds `multipleCalendarsVisible`.
     */
    internal data class WindowScan(
        val eventsByDay: Map<LocalDate, List<EventItem>>,
        val calendarIds: Set<Long>,
    ) {
        companion object {
            /** The permission-denied scan: no events, no calendars. */
            val Empty = WindowScan(emptyMap(), emptySet())
        }
    }

    /**
     * One titled `Instances` row as the window query's projection reads it. A
     * column the provider leaves null reads as the cursor reads it: 0 for the
     * numbers and false for [allDay]; [calendarId] alone keeps null apart.
     */
    internal data class InstanceRow(
        val beginMs: Long,
        val title: String,
        val allDay: Boolean,
        val endMs: Long,
        val location: String?,
        val color: Int,
        val calendarId: Long?,
    )

    /**
     * Query the window once and scan its rows with [scanRows].
     *
     * A mid-stream permission revoke (SecurityException) or an OEM provider
     * fault (SQLiteException) must not tear down the dashboard StateFlow, so the
     * whole scan is guarded. The two faults degrade differently: a revoke is the
     * documented permission path and yields an empty scan, while any other fault
     * returns null so [buildSnapshot] can flag `queryFailed` instead of faking
     * "granted but nothing scheduled".
     */
    private fun readWindow(
        today: LocalDate,
        zone: ZoneId,
        hidden: Set<Long>,
    ): WindowScan? =
        runCatching {
            // Respect the user's per-calendar visibility: events from a calendar
            // hidden in the calendar app must not surface on the dashboard.
            // Instances joins Calendars, so VISIBLE filters here. Additionally
            // exclude any calendar the user has hidden via dashboard preferences.
            // IDs are Longs (no injection risk); inline them as a NOT IN list.
            val selection =
                buildString {
                    append("${CalendarContract.Calendars.VISIBLE} = 1")
                    if (hidden.isNotEmpty()) {
                        append(" AND ${CalendarContract.Instances.CALENDAR_ID} NOT IN (")
                        append(hidden.joinToString(","))
                        append(")")
                    }
                }
            context.contentResolver
                .query(
                    windowUri(today, zone),
                    arrayOf(
                        CalendarContract.Instances.BEGIN,
                        CalendarContract.Instances.TITLE,
                        CalendarContract.Instances.ALL_DAY,
                        CalendarContract.Instances.END,
                        CalendarContract.Instances.EVENT_LOCATION,
                        // DISPLAY_COLOR resolves to the per-event color if set, else
                        // the owning calendar's color — the value the multi-calendar
                        // color bar paints.
                        CalendarContract.Instances.DISPLAY_COLOR,
                        // Drives the multipleCalendarsVisible gate: the bar shows
                        // only when the window spans more than one distinct calendar.
                        CalendarContract.Instances.CALENDAR_ID,
                    ),
                    selection,
                    null,
                    "${CalendarContract.Instances.BEGIN} ASC",
                )
                // A null cursor scans as no rows, the same empty window a cursor
                // without rows yields.
                .use { cursor -> scanRows(cursor?.instanceRows().orEmpty(), today, zone) }
        }.onFailure {
            when (it) {
                // Mid-stream revoke is the expected degradation path (see KDoc);
                // anything else is a real provider fault and must be visible.
                is SecurityException -> Log.d(TAG, "calendar window query denied", it)

                else -> Log.e(TAG, "calendar window query failed", it)
            }
        }.getOrElse { if (it is SecurityException) WindowScan.Empty else null }

    /**
     * Read the cursor's rows by the column order of [readWindow]'s projection.
     * The read stays lazy, so it runs inside the query's `use` and its guard.
     */
    private fun Cursor.instanceRows(): Sequence<InstanceRow> =
        sequence {
            while (moveToNext()) {
                yield(
                    InstanceRow(
                        beginMs = getLong(0),
                        // Skip null-title rows entirely: a row that cannot be shown
                        // must not contribute to its day's list either.
                        title = getString(1) ?: continue,
                        allDay = getInt(2) != 0,
                        endMs = getLong(3),
                        location = getString(4),
                        color = getInt(5),
                        // Column 6 is CALENDAR_ID. An OEM provider may answer the
                        // projection with a null id; treat that as "unknown" rather
                        // than crash the scan: the row still lists, but counts
                        // toward no calendar for the color-bar gate.
                        calendarId = if (isNull(6)) null else getLong(6),
                    ),
                )
            }
        }

    internal companion object {
        /**
         * Group every row onto each local day it covers (see [coveredDays]), and
         * collect the distinct calendars those rows belong to. The card lists
         * each day's full set of events (no per-day cap — the card scrolls), so
         * the whole day is held with no `BEGIN >= now` future-only filter. Rows
         * arrive `BEGIN ASC` (the order [readWindow] queries) and keep that
         * order, so each day's list stays time-ordered, with a multi-day event
         * leading the days it carries into.
         */
        fun scanRows(
            rows: Sequence<InstanceRow>,
            today: LocalDate,
            zone: ZoneId,
        ): WindowScan {
            val byDay = linkedMapOf<LocalDate, MutableList<EventItem>>()
            val calendarIds = mutableSetOf<Long>()
            for (row in rows) {
                val startDate = localDateOf(row.beginMs, row.allDay, zone)
                // END is exclusive on both row shapes (all-day rows end at
                // the next UTC midnight, timed rows at the closing instant),
                // so the last covered day is read one millisecond earlier —
                // which also keeps an event ending exactly at midnight off
                // the following day. A zero-length, absent, or reversed END
                // collapses to the start day.
                val endDate = localDateOf(maxOf(row.endMs - 1, row.beginMs), row.allDay, zone)
                // A row whose covered days fall wholly outside the rendered
                // window contributes nothing — neither an event nor a
                // calendar id for the color-bar gate.
                val covered = coveredDays(startDate, endDate, today)
                if (covered.isEmpty()) continue
                val location = row.location?.takeUnless { it.isBlank() }
                // DISPLAY_COLOR may arrive with a zero alpha byte, which would
                // render the bar invisible; force it opaque before storing.
                val color = row.color or 0xFF000000.toInt()
                if (row.calendarId != null) calendarIds += row.calendarId
                // All-day rows carry no clock time; surface null so the card
                // renders an "all day" label instead of a spurious 00:00
                // derived from the system zone. All-day END is the
                // next-midnight boundary, not a meaningful clock time, so it
                // goes the same way.
                val startTime = if (row.allDay) null else LocalTime.ofInstant(Instant.ofEpochMilli(row.beginMs), zone)
                val endTime = if (row.allDay) null else LocalTime.ofInstant(Instant.ofEpochMilli(row.endMs), zone)
                covered.forEach { date ->
                    byDay.getOrPut(date) { mutableListOf() } +=
                        EventItem(
                            // A clock time belongs only to the day it falls
                            // on: printing an event's 14:00 start under each
                            // day it runs through would claim it starts afresh
                            // every morning. A day it merely spans carries
                            // neither bound and reads as "all day", which is
                            // what it is.
                            time = startTime.takeIf { date == startDate },
                            title = row.title,
                            endTime = endTime.takeIf { date == endDate },
                            location = location,
                            color = color,
                        )
                }
            }
            return WindowScan(byDay.mapValues { (_, events) -> events.toList() }, calendarIds)
        }

        /**
         * The local days an instance occupies, clamped to the rendered window.
         *
         * `Instances` returns every row that **overlaps** the query window, so an
         * event already running when the window opens arrives with a BEGIN before
         * [windowStart]. Bucketing on BEGIN's day alone dropped those rows on the
         * floor — a five-day holiday vanished from the agenda on its third day, and
         * its calendar still counted toward the color-bar gate. Listing an instance
         * under every day it covers puts an ongoing event back under today and
         * repeats a multi-day event across the days it spans, which is what an
         * agenda answers "am I free on Thursday?" with.
         *
         * The window's last day is `windowStart + WINDOW_DAYS - 1`, matching the
         * cells `buildSnapshot` builds; a row landing wholly outside yields no days.
         */
        private fun coveredDays(
            startDate: LocalDate,
            endDate: LocalDate,
            windowStart: LocalDate,
        ): List<LocalDate> {
            val first = maxOf(startDate, windowStart)
            val last = minOf(endDate, windowStart.plusDays(WINDOW_DAYS - 1L))
            return if (first > last) {
                emptyList()
            } else {
                (0..ChronoUnit.DAYS.between(first, last)).map(first::plusDays)
            }
        }

        /**
         * Resolve an Instances epoch-millis to the local calendar day.
         *
         * All-day instances store their bounds as UTC midnight of the event day, so
         * they must be read with [ZoneOffset.UTC]; applying the system zone west of
         * UTC shifts the day one earlier. Timed instances are absolute instants and
         * resolve in the system [zone].
         */
        private fun localDateOf(
            epochMs: Long,
            allDay: Boolean,
            zone: ZoneId,
        ): LocalDate =
            Instant
                .ofEpochMilli(epochMs)
                .atZone(if (allDay) ZoneOffset.UTC else zone)
                .toLocalDate()

        // Vertical day-list horizon (today .. today + WINDOW_DAYS). Internal
        // rather than private because it is the contract the surfaces and their
        // tests are written against, not a detail of the scan.
        const val WINDOW_DAYS = 30
    }
}
