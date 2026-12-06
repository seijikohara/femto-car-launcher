package io.github.seijikohara.femto.data.diagnostics

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.testfixtures.MainDispatcherRule
import io.github.seijikohara.femto.ui.diagnostics.diagnosticsReport
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs

@RunWith(RobolectricTestRunner::class)
class PerformanceFactsTest {
    // The frame sample runs on Dispatchers.Main; a test dispatcher there lets the sample time out
    // in virtual time instead of waiting for a Choreographer frame that never comes.
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val application: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `the battery line reads level, plug and temperature from the sticky intent`() =
        runTest {
            val line =
                batteryLine(
                    batteryIntent(
                        level = 57,
                        scale = 100,
                        plugged = BatteryManager.BATTERY_PLUGGED_AC,
                        temperature = 250,
                    ),
                )

            assertEquals("57%, AC, 25.0°C", line)
        }

    @Test
    fun `an absent battery reads none (vehicle powered)`() =
        runTest {
            val line = batteryLine(batteryIntent(level = 57, scale = 100, present = false))

            assertEquals("none (vehicle powered)", line)
        }

    @Test
    fun `no sticky intent reads unknown`() =
        runTest {
            assertEquals("unknown", batteryLine(sticky = null))
        }

    @Test
    fun `a scale other than 100 is scaled to a percent`() =
        runTest {
            assertEquals("50%, unplugged, 0.0°C", batteryLine(batteryIntent(level = 100, scale = 200)))
        }

    @Test
    fun `a missing level reads unknown`() =
        runTest {
            assertEquals("unknown, unplugged, 0.0°C", batteryLine(batteryIntent(level = null, scale = 100)))
        }

    @Test
    fun `a level above the scale is capped at 100`() =
        runTest {
            assertEquals("100%, unplugged, 0.0°C", batteryLine(batteryIntent(level = 120, scale = 100)))
        }

    @Test
    fun `the report prints the battery line as a bullet of the performance section`() =
        runTest {
            val facts =
                PerformanceFactsCollector(StickyBatteryContext(application, batteryIntent(level = 57, scale = 100)))
                    .performanceFacts()
            val report =
                diagnosticsReport(
                    listOf(DiagnosticSection(SectionId.PERFORMANCE, facts)),
                    generatedAtEpochMs = 0L,
                )

            assertContains(report, "\n- Battery: 57%, unplugged, 0.0°C\n")
        }

    private suspend fun batteryLine(sticky: Intent?): String =
        PerformanceFactsCollector(StickyBatteryContext(application, sticky))
            .performanceFacts()
            .facts
            .single { it.label == "Battery" }
            .value
            .let { assertIs<FactValue.Text>(it).value }

    private fun batteryIntent(
        level: Int?,
        scale: Int,
        plugged: Int = 0,
        temperature: Int = 0,
        present: Boolean = true,
    ): Intent =
        Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            level?.let { putExtra(BatteryManager.EXTRA_LEVEL, it) }
            putExtra(BatteryManager.EXTRA_SCALE, scale)
            putExtra(BatteryManager.EXTRA_PLUGGED, plugged)
            putExtra(BatteryManager.EXTRA_TEMPERATURE, temperature)
            putExtra(BatteryManager.EXTRA_PRESENT, present)
        }

    // A context whose null-receiver registration answers with [sticky], standing in for the system's
    // sticky battery broadcast, which Robolectric seeds only through a deprecated call.
    private class StickyBatteryContext(
        base: Context,
        private val sticky: Intent?,
    ) : ContextWrapper(base) {
        override fun registerReceiver(
            receiver: BroadcastReceiver?,
            filter: IntentFilter?,
        ): Intent? = sticky
    }
}
