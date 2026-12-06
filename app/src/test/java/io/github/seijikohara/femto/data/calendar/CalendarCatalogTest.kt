package io.github.seijikohara.femto.data.calendar

import android.Manifest
import android.app.Application
import android.provider.CalendarContract
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.testfixtures.MatrixContentProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class CalendarCatalogTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `lists visible calendars when permission granted`() =
        runTest {
            shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
            Robolectric
                .buildContentProvider(VisibleCalendarsProvider::class.java)
                .create(CalendarContract.AUTHORITY)

            val catalog = CalendarCatalog(app, ioDispatcher = StandardTestDispatcher(testScheduler))
            val state = catalog.availableCalendarsFlow().first()

            assertTrue(state.hasAccess)
            assertEquals(listOf(1L, 2L), state.calendars.map { it.id })
            assertEquals("Personal", state.calendars.first().displayName)
        }

    @Test
    fun `emits empty when permission denied`() =
        runTest {
            // READ_CALENDAR intentionally not granted: hasAccess must be false
            // and the calendar list must be empty.
            val catalog = CalendarCatalog(app, ioDispatcher = StandardTestDispatcher(testScheduler))
            val state = catalog.availableCalendarsFlow().first()

            assertFalse(state.hasAccess)
            assertTrue(state.calendars.isEmpty())
        }

    /**
     * Fake Calendars provider returning two visible rows (id 1 "Personal", id 2 "Work")
     * ordered by CALENDAR_DISPLAY_NAME ASC, matching the query in [CalendarCatalog].
     */
    class VisibleCalendarsProvider : MatrixContentProvider() {
        override fun rows(columns: Array<out String>): List<Map<String, Any?>> =
            ROWS.map { (id, displayName, accountName, color) ->
                mapOf(
                    CalendarContract.Calendars._ID to id,
                    CalendarContract.Calendars.CALENDAR_DISPLAY_NAME to displayName,
                    CalendarContract.Calendars.ACCOUNT_NAME to accountName,
                    CalendarContract.Calendars.CALENDAR_COLOR to color,
                )
            }

        companion object {
            data class Row(
                val id: Long,
                val displayName: String,
                val accountName: String,
                val color: Int,
            )

            // Ordered by displayName ASC to mirror the sort the catalog applies, so the
            // fake provider's insertion order matches what the catalog would return.
            val ROWS =
                listOf(
                    Row(1L, "Personal", "user@example.com", 0xFF0000.toInt()),
                    Row(2L, "Work", "work@example.com", 0x0000FF.toInt()),
                )
        }
    }
}
