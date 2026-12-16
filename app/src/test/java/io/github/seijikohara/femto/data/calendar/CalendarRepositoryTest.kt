@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.data.calendar

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.Intent
import android.database.Cursor
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.os.Looper
import android.provider.CalendarContract
import android.text.format.DateFormat
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.data.clock.ClockTick
import io.github.seijikohara.femto.data.system.SystemPermissionSignals
import io.github.seijikohara.femto.testfixtures.MatrixContentProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class CalendarRepositoryTest {
    private val application: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `emits a clock-only snapshot when calendar permission is denied`() =
        runTest {
            // READ_CALENDAR is intentionally not granted: the events list must
            // be empty while the clock-driven day strip still renders fully.
            val repository =
                CalendarRepository(
                    application,
                    clockFlow = flowOf(ClockTick(LocalTime.NOON, LocalDate.of(2026, 6, 3))),
                    hiddenCalendarIds = flowOf(emptySet()),
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                )

            val snapshot = repository.snapshotFlow().first()

            assertNotNull(snapshot)
            // The snapshot must mark access denied in-band so the card can
            // render the denial message rather than a hollow strip.
            assertFalse(snapshot.hasCalendarAccess)
            assertTrue(snapshot.days.all { it.events.isEmpty() })
            assertEquals(30, snapshot.days.size)
        }

    // The grant dialog only pauses the launcher, so nothing else re-reads the
    // grant: without the refresh the events would wait for the next minute tick.
    @Test
    fun `a grant refresh shows the events without waiting for the clock`() =
        runTest {
            Robolectric
                .buildContentProvider(MultiDayCalendarProvider::class.java)
                .create(CalendarContract.AUTHORITY)
            val snapshots = mutableListOf<CalendarSnapshot?>()
            // In the test's own scope: advanceUntilIdle leaves backgroundScope's work alone.
            val collectJob =
                launch(UnconfinedTestDispatcher(testScheduler)) {
                    CalendarRepository(
                        application,
                        // One tick that never advances.
                        clockFlow = flowOf(ClockTick(LocalTime.NOON, MultiDayCalendarProvider.TODAY)),
                        hiddenCalendarIds = flowOf(emptySet()),
                        zoneProvider = { ZoneOffset.UTC },
                        ioDispatcher = StandardTestDispatcher(testScheduler),
                    ).snapshotFlow().collect { snapshots += it }
                }
            advanceUntilIdle()
            assertFalse(assertNotNull(snapshots.last()).hasCalendarAccess)

            shadowOf(application).grantPermissions(Manifest.permission.READ_CALENDAR)
            SystemPermissionSignals.refreshes.emit(Unit)
            advanceUntilIdle()

            val granted = assertNotNull(snapshots.last())
            assertTrue(granted.hasCalendarAccess)
            assertTrue(granted.days.any { it.events.isNotEmpty() })
            collectJob.cancel()
        }

    // The repository outlives the activity that a language change recreates, so without the broadcast the labels would
    // wait for the next minute tick.
    @Test
    fun `a language change rebuilds the labels without waiting for the clock`() =
        runTest {
            var locale = Locale.ENGLISH
            val snapshots = mutableListOf<CalendarSnapshot?>()
            val collectJob =
                launch(UnconfinedTestDispatcher(testScheduler)) {
                    CalendarRepository(
                        application,
                        // One tick that never advances.
                        clockFlow = flowOf(ClockTick(LocalTime.NOON, LocalDate.of(2026, 6, 3))),
                        hiddenCalendarIds = flowOf(emptySet()),
                        localeProvider = { locale },
                        ioDispatcher = StandardTestDispatcher(testScheduler),
                    ).snapshotFlow().collect { snapshots += it }
                }
            advanceUntilIdle()
            assertEquals("Wednesday", assertNotNull(snapshots.last()).weekday)

            locale = Locale.JAPANESE
            application.sendBroadcast(Intent(Intent.ACTION_LOCALE_CHANGED))
            shadowOf(Looper.getMainLooper()).idle()
            advanceUntilIdle()

            val changed = assertNotNull(snapshots.last())
            assertEquals(Locale.JAPANESE, changed.locale)
            assertEquals("水曜日", changed.weekday)
            assertEquals("水", changed.days.first().weekdayLetter)
            collectJob.cancel()
        }

    @Test
    fun `keeps emitting when the calendar provider throws`() =
        runTest {
            // Grant the permission so the repository attempts the provider
            // query, then make the registered provider throw to simulate a
            // mid-stream revoke. The snapshot must still resolve with an empty
            // events list rather than tearing down the dashboard StateFlow —
            // and a revoke is the documented permission-degradation path, so
            // it must NOT be flagged as a provider fault.
            ThrowingCalendarProvider.failure = SecurityException("calendar permission revoked")

            val snapshot = snapshotWith(ThrowingCalendarProvider::class.java, LocalDate.of(2026, 6, 3))

            assertNotNull(snapshot)
            assertFalse(snapshot.queryFailed)
            assertTrue(snapshot.days.all { it.events.isEmpty() })
            assertEquals(30, snapshot.days.size)
        }

    @Test
    fun `flags queryFailed when the provider throws an unexpected exception`() =
        runTest {
            // An OEM provider fault (anything other than the SecurityException
            // revoke) must surface in-band: the empty events list is a read
            // failure, not "granted but nothing scheduled", so the snapshot
            // carries queryFailed = true for the card to render the failure hint.
            ThrowingCalendarProvider.failure = SQLiteException("disk I/O error")

            val snapshot = snapshotWith(ThrowingCalendarProvider::class.java, LocalDate.of(2026, 6, 3))

            assertNotNull(snapshot)
            assertTrue(snapshot.queryFailed)
            // Access itself is still granted: queryFailed is the orthogonal
            // provider-fault axis, not a second denial flag.
            assertTrue(snapshot.hasCalendarAccess)
            assertTrue(snapshot.days.all { it.events.isEmpty() })
        }

    @Test
    fun `places an all-day event on the correct local day in a negative-offset zone`() {
        // An all-day Instances row stores BEGIN as UTC midnight of the event
        // day. Read with the system zone, an event at 2099-06-15T00:00Z
        // lands a day early (2099-06-14) west of UTC. Reading all-day rows
        // in UTC keeps the dot on the real local day.
        val newYork = ZoneId.of("America/New_York")
        val scan = scan(AllDayInstances.ROWS, AllDayInstances.TODAY, newYork)

        // The event day is one day after today, so a correct read dots the
        // second strip cell and leaves today (cell 0) undotted; a system-zone
        // read would shift the dot to today.
        val eventDay = AllDayInstances.EVENT_DATE
        val dottedDays = windowDays(AllDayInstances.TODAY).filter { scan.eventsOn(it).isNotEmpty() }
        assertEquals(listOf(eventDay), dottedDays)
        assertTrue(scan.eventsOn(eventDay).isNotEmpty())
        assertTrue(
            scan
                .eventsOn(AllDayInstances.TODAY)
                .isNotEmpty()
                .not(),
        )

        // The all-day event lands on its own day's cell and carries no clock
        // time.
        val eventDayEvents = scan.eventsOn(eventDay)
        assertEquals(1, eventDayEvents.size)
        assertNull(eventDayEvents.single().time)
    }

    @Test
    fun `groups every event onto its own day cell in time order`() =
        runTest {
            // Four events on today plus one two days out. Each lands on its day's
            // cell; today keeps all four in time order (no per-day cap); the day
            // between carries nothing.
            val snapshot = snapshotWith(MultiDayCalendarProvider::class.java, MultiDayCalendarProvider.TODAY)
            assertNotNull(snapshot)

            val today = snapshot.days.first { it.date == MultiDayCalendarProvider.TODAY }
            assertEquals(listOf("A", "B", "C", "D"), today.events.map { it.title })

            val later = snapshot.days.first { it.date == MultiDayCalendarProvider.TODAY.plusDays(2) }
            assertEquals(listOf("E"), later.events.map { it.title })

            assertTrue(
                snapshot.days
                    .first { it.date == MultiDayCalendarProvider.TODAY.plusDays(1) }
                    .events
                    .isEmpty(),
            )
        }

    @Test
    fun `maps event end time and location`() =
        runTest {
            val today = snapshotWith(MultiDayCalendarProvider::class.java, MultiDayCalendarProvider.TODAY)!!
                .days
                .first { it.date == MultiDayCalendarProvider.TODAY }
            val first = today.events.first { it.title == "A" }

            // "A" starts 09:00 UTC; the provider ends it one hour later and puts it in Room 4.
            assertEquals(LocalTime.of(9, 0), first.time)
            assertEquals(LocalTime.of(10, 0), first.endTime)
            assertEquals("Room 4", first.location)

            // "B" has a blank ("") location in the provider → mapped to null;
            // still carries an end time.
            val second = today.events.first { it.title == "B" }
            assertEquals(LocalTime.of(11, 0), second.endTime)
            assertNull(second.location)
        }

    @Test
    fun `reads every projection column of an Instances row`() =
        runTest {
            // The day-coverage tests feed scanRows directly, so this is the test
            // that reads a real cursor. Each of the seven columns carries a value
            // no other column holds, so a reordered projection or a wrong column
            // index changes the event or the gate.
            val snapshot = snapshotWith(MultiDayCalendarProvider::class.java, MultiDayCalendarProvider.TODAY)
            assertNotNull(snapshot)
            // The permission is granted here, so the snapshot must report
            // access true (the mirror of the denied-path assertion above).
            assertTrue(snapshot.hasCalendarAccess)
            assertFalse(snapshot.queryFailed)

            assertEquals(
                EventItem(
                    time = LocalTime.of(9, 0),
                    title = "A",
                    endTime = LocalTime.of(10, 0),
                    location = "Room 4",
                    color = 0xFF123456.toInt(),
                ),
                snapshot.days
                    .first { it.date == MultiDayCalendarProvider.TODAY }
                    .events
                    .first(),
            )
            // Every row shares one color and "E" alone sits in calendar 8, so a
            // gate read from the color or the all-day column stays down.
            assertTrue(snapshot.multipleCalendarsVisible)
        }

    @Test
    fun `scans the events window once for ticks sharing the same date`() =
        runTest {
            shadowOf(application).grantPermissions(Manifest.permission.READ_CALENDAR)
            CountingCalendarProvider.queryCount = 0
            Robolectric
                .buildContentProvider(CountingCalendarProvider::class.java)
                .create(CalendarContract.AUTHORITY)

            val date = LocalDate.of(2026, 6, 3)
            val repository =
                CalendarRepository(
                    application,
                    // Three ticks a minute apart on the same calendar date — the
                    // production cadence between midnights.
                    clockFlow =
                        flowOf(
                            ClockTick(LocalTime.of(12, 0), date),
                            ClockTick(LocalTime.of(12, 1), date),
                            ClockTick(LocalTime.of(12, 2), date),
                        ),
                    hiddenCalendarIds = flowOf(emptySet()),
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                )

            val snapshot = repository.snapshotFlow().first()

            assertNotNull(snapshot)
            // Same-date ticks collapse to one rebuild key, so the 30-day
            // Instances window is scanned once — not once per minute.
            assertEquals(1, CountingCalendarProvider.queryCount)
        }

    /**
     * Calendar IDs hidden in the preferences must not appear in the agenda.
     *
     * The provider fake captures the selection string and also applies the
     * NOT IN filter so the end-to-end title assertion is meaningful.
     */
    @Test
    fun `hides events from hidden calendars`() =
        runTest {
            HiddenCalendarProvider.lastSelection = null
            val snapshot =
                snapshotWith(HiddenCalendarProvider::class.java, HiddenCalendarProvider.TODAY, hidden = setOf(2L))

            assertNotNull(snapshot)
            // The repository must build a NOT IN clause so the resolver can filter.
            val sel = HiddenCalendarProvider.lastSelection
            assertNotNull(sel)
            assertTrue(sel.contains("NOT IN (2)"), "expected NOT IN clause but got: $sel")
            // The provider honours the NOT IN clause; only the Work event (cal 1) survives.
            val titles = snapshot.days.flatMap { it.events }.map { it.title }
            assertEquals(listOf("Work"), titles)
        }

    @Test
    fun `keeps the color-bar gate off when one calendar carries two event colors`() {
        val scan =
            scan(
                GateInstances.rows(
                    GateInstances.Row(calId = 1L, color = 0xFF0000),
                    GateInstances.Row(calId = 1L, color = 0x00FF00),
                ),
                GateInstances.TODAY,
            )

        // Two display colors from ONE calendar must not sprout indicators:
        // the gate counts calendars, not colors.
        assertEquals(setOf(1L), scan.calendarIds)
    }

    @Test
    fun `raises the color-bar gate when the window spans two calendars`() {
        val scan =
            scan(
                GateInstances.rows(
                    GateInstances.Row(calId = 1L, color = 0xFF0000),
                    GateInstances.Row(calId = 2L, color = 0xFF0000),
                ),
                GateInstances.TODAY,
            )

        // Both rows share one display color: only the distinct CALENDAR_IDs
        // may raise the gate.
        assertEquals(setOf(1L, 2L), scan.calendarIds)
    }

    @Test
    fun `keeps the snapshot color-bar gate off for events from one calendar`() =
        runTest {
            // The card reads the gate from the snapshot, so the step from the
            // scan's calendar ids to multipleCalendarsVisible keeps its own
            // check: two events from one calendar show no color bars.
            GateCalendarProvider.calendarIds = listOf(1L, 1L)

            val snapshot = snapshotWith(GateCalendarProvider::class.java, GateCalendarProvider.TODAY)

            assertNotNull(snapshot)
            assertEquals(
                2,
                snapshot.days
                    .first { it.date == GateCalendarProvider.TODAY }
                    .events.size,
            )
            assertFalse(snapshot.multipleCalendarsVisible)
        }

    @Test
    fun `raises the snapshot color-bar gate for events from two calendars`() =
        runTest {
            GateCalendarProvider.calendarIds = listOf(1L, 2L)

            val snapshot = snapshotWith(GateCalendarProvider::class.java, GateCalendarProvider.TODAY)

            assertNotNull(snapshot)
            assertEquals(
                2,
                snapshot.days
                    .first { it.date == GateCalendarProvider.TODAY }
                    .events.size,
            )
            assertTrue(snapshot.multipleCalendarsVisible)
        }

    /**
     * `Instances` answers with every row that **overlaps** the window, so a
     * multi-day event already running when the window opens arrives with a BEGIN
     * before today. Bucketing on BEGIN's day alone dropped it — a holiday
     * vanished from the agenda partway through itself.
     */
    @Test
    fun `lists an ongoing multi-day event under today and the days it still spans`() {
        val scan = spanningScan()

        fun titlesOn(offset: Long) =
            scan
                .eventsOn(SpanningInstances.TODAY.plusDays(offset))
                .map { it.title }

        // The holiday runs Oct 3 – Oct 7 and today is Oct 5: it belongs to
        // today and to each remaining day, never to the days already past.
        assertTrue("Holiday" in titlesOn(0))
        // Tomorrow also carries the tail of the midnight-crossing "Overtime";
        // the holiday leads it because Instances hands rows back BEGIN ASC.
        assertEquals(listOf("Holiday", "Overtime"), titlesOn(1))
        assertEquals(listOf("Holiday"), titlesOn(2))
        assertEquals(emptyList(), titlesOn(3))
    }

    @Test
    fun `keeps an event ending exactly at midnight off the following day`() {
        // END is exclusive, so a 22:00 – 00:00 event occupies its own day
        // only. Reading the end instant itself would spill a zero-length
        // entry onto the next morning.
        val scan = spanningScan()

        assertTrue(
            "Late shift" in
                scan
                    .eventsOn(SpanningInstances.TODAY)
                    .map { it.title },
        )
        assertFalse(
            "Late shift" in
                scan
                    .eventsOn(SpanningInstances.TODAY.plusDays(1))
                    .map { it.title },
        )
    }

    @Test
    fun `keeps the color-bar gate off for a calendar whose only row lands outside the window`() {
        // The gate used to count every scanned row's calendar, including
        // rows that never reached a rendered day — so a second calendar
        // could raise color bars with no second calendar on screen.
        val scan = spanningScan()

        // Calendar 2's single row ended yesterday, so nothing it owns renders.
        assertTrue(windowDays(SpanningInstances.TODAY).flatMap { scan.eventsOn(it) }.none { it.title == "Yesterday" })
        assertEquals(setOf(1L), scan.calendarIds)
    }

    @Test
    fun `carries no clock time onto a day a multi-day event merely spans`() {
        // The start and end times belong to the days they fall on. Printing
        // the event's own 14:00 – 11:00 under every day it runs through would
        // claim it restarts each morning; a spanned day carries neither bound
        // and reads as "all day", which is what it is.
        val scan = spanningScan()

        // "Overtime" runs today 20:00 → tomorrow 02:00.
        val startDay = scan.eventsOn(SpanningInstances.TODAY)
        val spanDay = scan.eventsOn(SpanningInstances.TODAY.plusDays(1))
        assertEquals(LocalTime.of(20, 0), startDay.first { it.title == "Overtime" }.time)
        assertNull(startDay.first { it.title == "Overtime" }.endTime)
        assertNull(spanDay.first { it.title == "Overtime" }.time)
        assertEquals(LocalTime.of(2, 0), spanDay.first { it.title == "Overtime" }.endTime)
    }

    @Test
    fun `reads an all-day span in UTC whatever the device zone`() {
        // All-day bounds are stored as UTC midnights, so the covered days must
        // not shift with the device zone — the same trap the single-day
        // negative-offset test guards, now across a span. Tokyo is east of UTC;
        // the earlier test covers the west side.
        val scan = spanningScan(ZoneId.of("Asia/Tokyo"))

        val holidayDays =
            windowDays(SpanningInstances.TODAY)
                .filter { day -> scan.eventsOn(day).any { it.title == "Holiday" } }
        assertEquals((0L..2L).map { SpanningInstances.TODAY.plusDays(it) }, holidayDays)
        // The out-of-window row is still out of window east of UTC, so the
        // second calendar must not reach the color-bar gate either.
        assertEquals(setOf(1L), scan.calendarIds)
    }

    private fun spanningScan(zone: ZoneId = ZoneOffset.UTC) =
        scan(SpanningInstances.ROWS, SpanningInstances.TODAY, zone)

    private fun scan(
        rows: List<CalendarRepository.InstanceRow>,
        today: LocalDate,
        zone: ZoneId = ZoneOffset.UTC,
    ) = CalendarRepository.scanRows(rows.asSequence(), today, zone)

    /** The window's days in the order `buildSnapshot` lays out its day cells. */
    private fun windowDays(today: LocalDate) = (0L until CalendarRepository.WINDOW_DAYS).map(today::plusDays)

    /** The events `buildSnapshot` attaches to [date]'s day cell. */
    private fun CalendarRepository.WindowScan.eventsOn(date: LocalDate) = eventsByDay[date].orEmpty()

    /**
     * Grant READ_CALENDAR, register [provider] as the calendar provider, and
     * return the first snapshot of a repository whose clock reads noon on
     * [today].
     */
    private suspend fun <T : ContentProvider> TestScope.snapshotWith(
        provider: Class<T>,
        today: LocalDate,
        hidden: Set<Long> = emptySet(),
        zone: ZoneId = ZoneOffset.UTC,
    ): CalendarSnapshot? {
        shadowOf(application).grantPermissions(Manifest.permission.READ_CALENDAR)
        Robolectric
            .buildContentProvider(provider)
            .create(CalendarContract.AUTHORITY)
        return CalendarRepository(
            application,
            clockFlow = flowOf(ClockTick(LocalTime.NOON, today)),
            hiddenCalendarIds = flowOf(hidden),
            zoneProvider = { zone },
            ioDispatcher = StandardTestDispatcher(testScheduler),
        ).snapshotFlow().first()
    }

    @Test
    fun `month label follows the locale field order`() =
        runTest {
            // The label is produced from getBestDateTimePattern(locale, "yMMMM").
            // en places the month first; ja / ko place the year first. Asserting
            // against the same pattern-derived expectation (rather than a
            // hardcoded English string) proves the formatter is locale-aware
            // without baking a brittle literal per locale.
            val today = LocalDate.of(2026, 3, 30)
            listOf(Locale.ENGLISH, Locale.JAPANESE, Locale.KOREAN).forEach { locale ->
                val repository =
                    CalendarRepository(
                        application,
                        clockFlow = flowOf(ClockTick(LocalTime.NOON, today)),
                        hiddenCalendarIds = flowOf(emptySet()),
                        localeProvider = { locale },
                        ioDispatcher = StandardTestDispatcher(testScheduler),
                    )

                val snapshot = repository.snapshotFlow().first()
                assertNotNull(snapshot)

                val expected =
                    today.format(
                        DateTimeFormatter.ofPattern(
                            DateFormat.getBestDateTimePattern(locale, "yMMMM"),
                            locale,
                        ),
                    )
                assertEquals(expected, snapshot.monthLabel)
            }

            // The English and Japanese labels must differ: ja leads with the
            // year, en leads with the month name. This guards against a
            // regression to the old hand-joined "Month Year" ordering.
            val enLabel =
                CalendarRepository(
                    application,
                    clockFlow = flowOf(ClockTick(LocalTime.NOON, today)),
                    hiddenCalendarIds = flowOf(emptySet()),
                    localeProvider = { Locale.ENGLISH },
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                ).snapshotFlow().first()!!.monthLabel
            val jaLabel =
                CalendarRepository(
                    application,
                    clockFlow = flowOf(ClockTick(LocalTime.NOON, today)),
                    hiddenCalendarIds = flowOf(emptySet()),
                    localeProvider = { Locale.JAPANESE },
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                ).snapshotFlow().first()!!.monthLabel
            assertTrue(enLabel != jaLabel)
        }

    @Test
    fun builds_every_month_label_form_from_the_one_locale() =
        runTest {
            val today = LocalDate.of(2026, 12, 9)
            val snapshot =
                CalendarRepository(
                    application,
                    clockFlow = flowOf(ClockTick(LocalTime.NOON, today)),
                    hiddenCalendarIds = flowOf(emptySet()),
                    localeProvider = { Locale.GERMANY },
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                ).snapshotFlow().first()!!

            // Dezember / Dez. / Dez: German throughout. A form built with the device's
            // other language would read "December 2026" or "Dec 2026" beside it.
            assertEquals(listOf("Dezember 2026", "Dez. 2026", "Dez"), snapshot.monthLabels)
        }

    /**
     * A single all-day Instances row whose BEGIN is UTC midnight of
     * [EVENT_DATE].
     */
    private object AllDayInstances {
        // Far-future so the event stays ahead of the real `Instant.now()`
        // floor the events query applies, keeping the test stable over time.
        val EVENT_DATE: LocalDate = LocalDate.of(2099, 6, 15)
        val TODAY: LocalDate = EVENT_DATE.minusDays(1)
        val EVENT_BEGIN_MS: Long = utcMillis(EVENT_DATE, 0)

        val ROWS: List<CalendarRepository.InstanceRow> =
            listOf(instanceRow(beginMs = EVENT_BEGIN_MS, title = "Holiday", allDay = true))
    }

    /**
     * Stand-in calendar provider returning four timed rows on [TODAY] and one on
     * `TODAY + 2`, all titled, in `BEGIN ASC` order. Exercises per-day grouping and
     * time-ordering (all four of today's rows are kept — there is no per-day cap).
     * Every row carries one display color, and only "E" belongs to calendar 8, so
     * the seven projection columns all hold values no other column holds.
     */
    class MultiDayCalendarProvider : MatrixContentProvider() {
        override fun rows(columns: Array<out String>): List<Map<String, Any?>> =
            ROWS.map { (beginMs, title) ->
                mapOf(
                    CalendarContract.Instances.BEGIN to beginMs,
                    CalendarContract.Instances.ALL_DAY to 0,
                    CalendarContract.Instances.TITLE to title,
                    CalendarContract.Instances.END to beginMs + 60 * 60 * 1000L,
                    CalendarContract.Instances.EVENT_LOCATION to
                        when (title) {
                            "A" -> "Room 4"
                            "B" -> ""
                            else -> null
                        },
                    CalendarContract.Instances.DISPLAY_COLOR to 0x123456,
                    CalendarContract.Instances.CALENDAR_ID to if (title == "E") 8L else 7L,
                )
            }

        companion object {
            val TODAY: LocalDate = LocalDate.of(2099, 7, 1)

            val ROWS: List<Pair<Long, String>> =
                listOf(
                    utcMillis(TODAY, 9) to "A",
                    utcMillis(TODAY, 10) to "B",
                    utcMillis(TODAY, 11) to "C",
                    utcMillis(TODAY, 12) to "D",
                    utcMillis(TODAY.plusDays(2), 14) to "E",
                )
        }
    }

    /**
     * Stand-in calendar provider that counts [query] invocations and returns an
     * empty cursor. [queryCount] is reset explicitly by each test because
     * Robolectric can share the companion across test methods.
     */
    class CountingCalendarProvider : MatrixContentProvider() {
        override fun rows(columns: Array<out String>): List<Map<String, Any?>> {
            queryCount += 1
            return emptyList()
        }

        companion object {
            var queryCount: Int = 0
        }
    }

    /**
     * Stand-in calendar provider with two rows — calendar 1 ("Work") and calendar 2
     * ("Private"). It captures the [selection] argument passed by the repository and
     * also applies the NOT IN filter so the end-to-end title assertion is meaningful.
     * [lastSelection] is reset by the test before registering the provider because
     * Robolectric can share the companion across test methods.
     */
    class HiddenCalendarProvider : MatrixContentProvider() {
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            lastSelection = selection
            return super.query(uri, projection, selection, selectionArgs, sortOrder)
        }

        override fun rows(columns: Array<out String>): List<Map<String, Any?>> {
            val excludedIds = parseNotInIds(lastSelection)
            return ROWS
                .filter { row -> row.calId !in excludedIds }
                .map { row ->
                    mapOf(
                        CalendarContract.Instances.BEGIN to row.beginMs,
                        CalendarContract.Instances.ALL_DAY to 0,
                        CalendarContract.Instances.TITLE to row.title,
                    )
                }
        }

        data class Row(
            val calId: Long,
            val title: String,
            val beginMs: Long,
        )

        companion object {
            var lastSelection: String? = null
            val TODAY: LocalDate = LocalDate.of(2099, 8, 1)

            val ROWS: List<Row> =
                listOf(
                    Row(1L, "Work", utcMillis(TODAY, 9)),
                    Row(2L, "Private", utcMillis(TODAY, 10)),
                )

            // Extracts the IDs from a "NOT IN (1,2,3)" clause in the selection string.
            // IDs are Longs without spaces, matching the joinToString(",") format the
            // repository produces.
            fun parseNotInIds(selection: String?): Set<Long> =
                Regex("""NOT IN \(([0-9,]+)\)""")
                    .find(selection.orEmpty())
                    ?.groupValues
                    ?.get(1)
                    ?.split(",")
                    ?.mapNotNull { it.toLongOrNull() }
                    ?.toSet()
                    .orEmpty()
        }
    }

    /**
     * Rows for the multipleCalendarsVisible gate: one timed row per [Row] the
     * test stages, an hour apart on [TODAY], carrying the DISPLAY_COLOR and
     * CALENDAR_ID columns the gate reads.
     */
    private object GateInstances {
        val TODAY: LocalDate = LocalDate.of(2099, 9, 1)

        fun rows(vararg rows: Row): List<CalendarRepository.InstanceRow> =
            rows.mapIndexed { index, row ->
                instanceRow(
                    beginMs = utcMillis(TODAY, 9 + index),
                    title = "Event $index",
                    color = row.color,
                    calendarId = row.calId,
                )
            }

        data class Row(
            val calId: Long,
            val color: Int,
        )
    }

    /**
     * Stand-in calendar provider for the snapshot's multipleCalendarsVisible
     * gate: one timed row per staged [calendarIds] entry, an hour apart on
     * [TODAY], all in one display color so only CALENDAR_ID can raise the
     * gate. [calendarIds] is set by each test before registering the provider
     * because Robolectric can share the companion across test methods.
     */
    class GateCalendarProvider : MatrixContentProvider() {
        override fun rows(columns: Array<out String>): List<Map<String, Any?>> =
            calendarIds.mapIndexed { index, calendarId ->
                mapOf(
                    CalendarContract.Instances.BEGIN to utcMillis(TODAY, 9 + index),
                    CalendarContract.Instances.END to utcMillis(TODAY, 10 + index),
                    CalendarContract.Instances.ALL_DAY to 0,
                    CalendarContract.Instances.TITLE to "Event $index",
                    CalendarContract.Instances.DISPLAY_COLOR to 0xFF0000,
                    CalendarContract.Instances.CALENDAR_ID to calendarId,
                )
            }

        companion object {
            var calendarIds: List<Long> = emptyList()
            val TODAY: LocalDate = LocalDate.of(2099, 9, 1)
        }
    }

    /**
     * Rows for the day-coverage rules: the three row shapes `Instances` can
     * hand back for a window opening on [TODAY]:
     *
     * - an all-day holiday that began two days ago and runs two days on, the
     *   overlap case BEGIN-only bucketing dropped;
     * - a timed row that ended yesterday — returned here to stand in for any
     *   row that clamps out of the window, and owned by a second calendar so
     *   the color-bar gate is exercised too;
     * - a timed row ending exactly at midnight, which must not spill onto
     *   tomorrow.
     *
     * Rows are listed in `BEGIN ASC` order, as the real provider serves them.
     */
    private object SpanningInstances {
        val TODAY: LocalDate = LocalDate.of(2099, 10, 5)

        val ROWS: List<CalendarRepository.InstanceRow> =
            listOf(
                // Oct 3 – Oct 7 inclusive; all-day END is the next UTC midnight.
                instanceRow(
                    calendarId = 1L,
                    title = "Holiday",
                    beginMs = utcMillis(TODAY.minusDays(2), 0),
                    endMs = utcMillis(TODAY.plusDays(3), 0),
                    allDay = true,
                ),
                instanceRow(
                    calendarId = 2L,
                    title = "Yesterday",
                    beginMs = utcMillis(TODAY.minusDays(1), 9),
                    endMs = utcMillis(TODAY.minusDays(1), 10),
                    allDay = false,
                ),
                // Crosses midnight, so it covers two days with one bound on each.
                instanceRow(
                    calendarId = 1L,
                    title = "Overtime",
                    beginMs = utcMillis(TODAY, 20),
                    endMs = utcMillis(TODAY.plusDays(1), 2),
                    allDay = false,
                ),
                instanceRow(
                    calendarId = 1L,
                    title = "Late shift",
                    beginMs = utcMillis(TODAY, 22),
                    endMs = utcMillis(TODAY.plusDays(1), 0),
                    allDay = false,
                ),
            )
    }

    /**
     * Stand-in calendar provider whose [query] throws [failure], the fault the
     * repository's `runCatching` guards must absorb. [failure] is set explicitly
     * by each test (rather than relying on a default) because Robolectric can
     * share the companion across test methods.
     */
    class ThrowingCalendarProvider : MatrixContentProvider() {
        override fun rows(columns: Array<out String>): List<Map<String, Any?>> = throw failure

        companion object {
            // SecurityException exercises the permission-degradation path;
            // any other exception exercises the queryFailed provider-fault path.
            var failure: RuntimeException = SecurityException("calendar provider unavailable")
        }
    }
}

/** The epoch millis of [hour]:00 UTC on [date]. */
private fun utcMillis(
    date: LocalDate,
    hour: Int,
): Long =
    date
        .atTime(hour, 0)
        .atZone(ZoneOffset.UTC)
        .toInstant()
        .toEpochMilli()

/**
 * Build an [CalendarRepository.InstanceRow]. Each column a test leaves out
 * reads as the cursor reads a null column: 0, false, or null for the location
 * and the calendar id.
 */
private fun instanceRow(
    beginMs: Long,
    title: String,
    allDay: Boolean = false,
    endMs: Long = 0L,
    location: String? = null,
    color: Int = 0,
    calendarId: Long? = null,
) = CalendarRepository.InstanceRow(beginMs, title, allDay, endMs, location, color, calendarId)
