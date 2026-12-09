package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.MainLooperDrainRule
import io.github.seijikohara.femto.testfixtures.climbingSCurveTrip
import io.github.seijikohara.femto.testfixtures.selectedTripUiState
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.asReading
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The trip panel's altitude envelope follows the speed unit: metres for the metric unit, feet for the imperial one,
 * each end converted before it is rounded. The fixture trip climbs from 20 m to 167.5 m.
 *
 * The panel's playhead and orbit clock never go idle, so the test holds the clock like the panel's golden does.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class TripPanelAltitudeUnitTest {
    @get:Rule(order = 0)
    val mainLooperDrain = MainLooperDrainRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    @Test
    fun the_envelope_reads_in_metres_for_the_metric_unit() {
        setPanel(SpeedUnit.KILOMETERS_PER_HOUR)

        rule.onNodeWithText("${20.asReading()}–${168.asReading()}").assertIsDisplayed()
        rule.onNodeWithText("m").assertIsDisplayed()
    }

    @Test
    fun the_envelope_reads_in_feet_for_the_imperial_unit() {
        // 20 m is 65.6 ft and 167.5 m is 549.5 ft.
        setPanel(SpeedUnit.MILES_PER_HOUR)

        rule.onNodeWithText("${66.asReading()}–${550.asReading()}").assertIsDisplayed()
        rule.onNodeWithText("ft").assertIsDisplayed()
    }

    private fun setPanel(speedUnit: SpeedUnit) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FemtoTheme {
                val palette = rememberTripScenePalette()
                TripPanel(
                    uiState = selectedTripUiState(climbingSCurveTrip(tripId = TRIP_ID), palette, TRIP_ID),
                    onAction = {},
                    onClose = {},
                    palette = palette,
                    speedUnit = speedUnit,
                    settled = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        rule.mainClock.advanceTimeBy(FRAME_MS)
    }

    private companion object {
        const val TRIP_ID = 2L
        const val FRAME_MS = 100L
    }
}
