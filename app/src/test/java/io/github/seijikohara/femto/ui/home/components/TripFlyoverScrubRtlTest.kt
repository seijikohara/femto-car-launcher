package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.MainLooperDrainRule
import io.github.seijikohara.femto.testfixtures.climbingSCurveTrip
import io.github.seijikohara.femto.testfixtures.distanceTo
import io.github.seijikohara.femto.testfixtures.selectedTripUiState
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
import kotlin.test.assertTrue

/**
 * The trip flyover's scrub bar keeps left-to-right in Arabic, a right-to-left language, like the music card's
 * progress (`MediaControlsRtlTest`): the flyover is a playback timeline, which Material's bidirectionality guidance
 * leaves unmirrored. Its tap and drag count from the left edge, so a fill that grew from the right put the playhead
 * on the other side of the bar from the finger.
 *
 * The panel's playhead and orbit clock never go idle, so the test holds the clock like `TripPanelAltitudeUnitTest`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ar-rEG-" + DashboardGeometries.HEAD_UNIT_853X512)
class TripFlyoverScrubRtlTest {
    @get:Rule(order = 0)
    val mainLooperDrain = MainLooperDrainRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private var layoutDirection: LayoutDirection? = null
    private var fill = Color.Unspecified

    @Test
    fun `a tap near the left seeks near the start`() {
        setPanel()

        tapAtTenthOfWidth()

        val progress = scrubBar().fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        assertEquals(TAP_FRACTION, progress, absoluteTolerance = 0.02f)
    }

    // A tap at a tenth of the bar stops the playhead there, so the fill covers the bar's first tenth only.
    @Test
    fun `the fill starts at the left`() {
        setPanel()

        tapAtTenthOfWidth()

        val pixels = scrubBar().captureToImage().toPixelMap()
        val middle = pixels.height / 2
        val left = pixels[pixels.width / 20, middle]
        val right = pixels[pixels.width / 2, middle]
        assertTrue(left.distanceTo(fill) < right.distanceTo(fill), "left $left, right $right, fill $fill")
    }

    private fun setPanel() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FemtoTheme {
                layoutDirection = LocalLayoutDirection.current
                fill = MaterialTheme.colorScheme.primary
                val palette = rememberTripScenePalette()
                TripPanel(
                    uiState = selectedTripUiState(climbingSCurveTrip(tripId = TRIP_ID), palette, TRIP_ID),
                    onAction = {},
                    onClose = {},
                    palette = palette,
                    speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                    settled = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        rule.mainClock.advanceTimeBy(FRAME_MS)
        assertEquals(LayoutDirection.Rtl, layoutDirection)
    }

    private fun tapAtTenthOfWidth() {
        scrubBar().performTouchInput { click(Offset(width * TAP_FRACTION, centerY)) }
        rule.mainClock.advanceTimeBy(FRAME_MS)
    }

    private fun scrubBar(): SemanticsNodeInteraction =
        rule.onNodeWithContentDescription(stringRes(R.string.trip_viz_scrub))

    private companion object {
        const val TRIP_ID = 2L
        const val FRAME_MS = 100L
        const val TAP_FRACTION = 0.1f
    }
}
