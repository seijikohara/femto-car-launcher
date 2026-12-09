package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.fakeAddress
import io.github.seijikohara.femto.testfixtures.fakeLocation
import io.github.seijikohara.femto.testfixtures.fakeTripState
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.asReading
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * The speed overlay's placeholder without a fix, its imperial unit labels (the goldens render metric only) and its
 * trip-reset tap. The width is `SpeedOverlayWidthTest`, the readout's motion `SpeedReadoutMotionTest`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class SpeedOverlayTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun renders_em_dash_for_live_speed_when_no_fix() {
        rule.setContent {
            FemtoTheme {
                SpeedOverlay(
                    location = null,
                    address = fakeAddress(),
                    tripState = fakeTripState(currentSpeedMs = 18.0),
                    speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                    is24Hour = true,
                    onReset = {},
                )
            }
        }
        // With no fix the hero cell shows the em-dash placeholder instead of "0",
        // so a denied/missing location reads as "unknown", not "standstill".
        rule.onNodeWithText("—").assertIsDisplayed()
    }

    @Test
    fun renders_imperial_distance_and_speed_labels_for_imperial_unit() {
        rule.setContent {
            FemtoTheme {
                SpeedOverlay(
                    location = fakeLocation(),
                    address = fakeAddress(),
                    tripState = fakeTripState(currentSpeedMs = 18.0),
                    speedUnit = SpeedUnit.MILES_PER_HOUR,
                    is24Hour = true,
                    onReset = {},
                )
            }
        }
        // The imperial set is "mph" on the hero + avg cells and "mi" on the
        // distance cell, with no metric "km" label present. "mi" matches only
        // the distance cell ("mph" does not contain "mi").
        rule.onAllNodesWithText("mph", substring = true).assertCountEquals(2)
        rule.onAllNodesWithText("mi", substring = true).assertCountEquals(1)
        rule.onAllNodesWithText("km", substring = true).assertCountEquals(0)
    }

    @Test
    fun shows_the_altitude_in_metres_for_the_metric_unit() {
        setOverlay(SpeedUnit.KILOMETERS_PER_HOUR, altitudeM = 100.3)

        rule.onNodeWithText(stringRes(R.string.speed_altitude, 100.asReading())).assertIsDisplayed()
        rule.onNodeWithText("m").assertIsDisplayed()
        rule.onAllNodesWithText("ft").assertCountEquals(0)
    }

    @Test
    fun shows_the_altitude_in_feet_for_the_imperial_unit() {
        // 100.3 m is 329.07 ft; rounding the metres first would read 328.
        setOverlay(SpeedUnit.MILES_PER_HOUR, altitudeM = 100.3)

        rule.onNodeWithText(stringRes(R.string.speed_altitude, 329.asReading())).assertIsDisplayed()
        rule.onNodeWithText("ft").assertIsDisplayed()
        rule.onAllNodesWithText("m").assertCountEquals(0)
    }

    private fun setOverlay(
        speedUnit: SpeedUnit,
        altitudeM: Double,
    ) = rule.setContent {
        FemtoTheme {
            SpeedOverlay(
                location = fakeLocation(altitudeM = altitudeM),
                address = fakeAddress(),
                tripState = fakeTripState(),
                speedUnit = speedUnit,
                is24Hour = true,
                onReset = {},
            )
        }
    }

    @Test
    fun reset_button_invokes_on_reset_callback() {
        var resetCount = 0
        rule.setContent {
            FemtoTheme {
                SpeedOverlay(
                    location = fakeLocation(),
                    address = fakeAddress(),
                    tripState = fakeTripState(currentSpeedMs = 18.0),
                    speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                    is24Hour = true,
                    onReset = { resetCount++ },
                )
            }
        }
        // The trip-reset control is labelled by its content description and
        // tapping it raises the reset callback.
        rule.onNodeWithContentDescription(stringRes(R.string.speed_reset_trip)).performClickAndSettle(rule)
        assertEquals(1, resetCount)
    }
}
