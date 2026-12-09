package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.ScreenshotCompareOptions
import io.github.seijikohara.femto.testfixtures.climbingSCurveTrip
import io.github.seijikohara.femto.testfixtures.goldenPath
import io.github.seijikohara.femto.testfixtures.selectedTripUiState
import io.github.seijikohara.femto.ui.home.components.TripListItem
import io.github.seijikohara.femto.ui.home.components.TripPanel
import io.github.seijikohara.femto.ui.home.components.rememberTripScenePalette
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.TimeZone

/**
 * Golden for the trip panel's head-up display over the flyover: the collapse
 * control, the trip selector, the selected trip's stats and the playback row,
 * rendered by the pure [TripPanel] from fixture state. Robolectric has no
 * native flyover library, so the scene under the HUD is the 2D fallback.
 *
 * The panel's playhead and orbit clock run every frame and never go idle, so
 * the capture holds the rule's clock and advances it a fixed time, which also
 * makes the frame reproducible. The chip labels format the trip start in the
 * default time zone, pinned to UTC for the capture.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TripPanelHudScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var defaultZone: TimeZone

    @Before
    fun pinTimeZone() {
        defaultZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun restoreTimeZone() = TimeZone.setDefault(defaultZone)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun trip_panel_hud_dark() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FemtoTheme(darkTheme = true) {
                val palette = rememberTripScenePalette()
                TripPanel(
                    uiState =
                        selectedTripUiState(
                            trip =
                                climbingSCurveTrip(
                                    tripId = CURRENT_TRIP_ID,
                                    startMs = CURRENT_TRIP_START_MS,
                                    stepMs = 10_000L,
                                ),
                            palette = palette,
                            tripId = CURRENT_TRIP_ID,
                            trips = TRIPS,
                        ),
                    onAction = {},
                    onClose = {},
                    palette = palette,
                    speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                    settled = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        rule.mainClock.advanceTimeBy(PLAYED_MS)
        rule.onRoot().captureRoboImage(
            filePath = goldenPath("trip-panel-hud-dark-853x512"),
            roborazziOptions = ScreenshotCompareOptions,
        )
    }

    private companion object {
        const val CURRENT_TRIP_ID = 2L

        // 2026-05-28 08:26:40 UTC.
        const val CURRENT_TRIP_START_MS = 1_779_956_800_000L

        // Two seconds of the 22-second draw-on: the frame shows the playhead running.
        const val PLAYED_MS = 2_000L

        val TRIPS =
            listOf(
                TripListItem(
                    tripId = CURRENT_TRIP_ID,
                    startMs = CURRENT_TRIP_START_MS,
                    endMs = CURRENT_TRIP_START_MS + 590_000L,
                    pointCount = 60,
                    isCurrent = true,
                ),
                TripListItem(
                    tripId = 1L,
                    startMs = CURRENT_TRIP_START_MS - 86_400_000L,
                    endMs = CURRENT_TRIP_START_MS - 84_000_000L,
                    pointCount = 412,
                    isCurrent = false,
                ),
            )
    }
}
