package io.github.seijikohara.femto.data.location

import android.content.Context
import android.util.Log
import androidx.datastore.core.CorruptionException
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog
import kotlin.test.assertEquals

// 'n' (0x6E) opens a protobuf field with wire type 6, which does not exist, so DataStore cannot parse the file.
private const val DAMAGED_CONTENT = "not a preferences file"

// The `preferencesDataStore` delegate is a process-wide singleton bound to the first Application's filesDir, and it
// reads its file once. No other test touches the trip-state store, so its first read meets the file written here.
@RunWith(RobolectricTestRunner::class)
class TripStatePreferencesTest {
    @Test
    fun `a damaged file is replaced with defaults so a later write is kept`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context
                .preferencesDataStoreFile(TRIP_STATE_STORE_NAME)
                .apply { parentFile?.mkdirs() }
                .writeText(DAMAGED_CONTENT)
            val store = TripStatePreferences(context)
            val trip = PersistedTrip.Initial.copy(totalMeters = 1234.5, tripId = 7L)

            store.write(trip)

            assertEquals(trip, store.read())
            // One warn line naming the exception class: no file content, no throwable whose message could quote it.
            assertEquals(
                listOf(
                    Triple(
                        Log.WARN,
                        "preferences file corrupt; replaced with defaults: ${CorruptionException::class.java.simpleName}",
                        null,
                    ),
                ),
                ShadowLog.getLogsForTag("TripStatePreferences").map { Triple(it.type, it.msg, it.throwable) },
            )
        }
}
