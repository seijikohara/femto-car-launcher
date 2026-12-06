package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * The speed overlay's placeholder without a fix and its trip-reset tap. The width is `SpeedOverlayWidthTest`, the
 * readout's motion `SpeedReadoutMotionTest`.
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
