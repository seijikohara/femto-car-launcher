package io.github.seijikohara.femto.data.location

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

// The `preferencesDataStore` delegate is a process-wide singleton bound to the first Application's filesDir, while
// Robolectric hands each test method a fresh Application, so the whole round trip lives in one test method (as in
// RoutePreferencesTest) and starts from a reset.
@RunWith(RobolectricTestRunner::class)
class LocationPreferencesTest {
    @Test
    fun `an empty store reads Default and a reset restores it after every field changed`() =
        runTest {
            val store = LocationPreferences(ApplicationProvider.getApplicationContext())
            store.resetToDefaults()
            val empty = store.settings.first()

            store.setQuality(LocationQualitySetting.LOW_POWER)
            store.setIntervalMillis(5_000L)
            store.setMinUpdateDistanceMeters(25)
            store.setBackgroundRangingEnabled(true)
            store.setTripAutoReset(TripAutoResetSetting.OFF)
            store.setTrackRecordingEnabled(false)
            store.setTrackRetention(TrackRetentionSetting.UNLIMITED)
            val changed = store.settings.first()
            store.resetToDefaults()

            assertEquals(LocationSettings.Default, empty)
            assertEquals(
                LocationSettings(
                    quality = LocationQualitySetting.LOW_POWER,
                    intervalMillis = 5_000L,
                    minUpdateDistanceMeters = 25,
                    backgroundRangingEnabled = true,
                    tripAutoReset = TripAutoResetSetting.OFF,
                    trackRecordingEnabled = false,
                    trackRetention = TrackRetentionSetting.UNLIMITED,
                ),
                changed,
            )
            assertEquals(LocationSettings.Default, store.settings.first())
        }
}
