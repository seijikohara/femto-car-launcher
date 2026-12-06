package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.ScreenshotCompareOptions
import io.github.seijikohara.femto.testfixtures.fakeTrackPoint
import io.github.seijikohara.femto.testfixtures.goldenPath
import io.github.seijikohara.femto.ui.home.components.TripGeometry
import io.github.seijikohara.femto.ui.home.components.TripListItem
import io.github.seijikohara.femto.ui.home.components.TripPanel
import io.github.seijikohara.femto.ui.home.components.TripSelection
import io.github.seijikohara.femto.ui.home.components.TripVizUiState
import io.github.seijikohara.femto.ui.home.components.TripWireframe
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
import kotlin.math.sin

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
                val geometry = requireNotNull(TripGeometry.from(sCurveTrip()))
                TripPanel(
                    uiState =
                        TripVizUiState(
                            loading = false,
                            trips = TRIPS,
                            selectedTripId = CURRENT_TRIP_ID,
                            selection =
                                TripSelection(
                                    tripId = CURRENT_TRIP_ID,
                                    wireframe = TripWireframe.build(geometry, palette),
                                    stats = geometry.stats,
                                    geometry = geometry,
                                ),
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

    // The flyover golden's climbing S-curve, ten seconds a point so the
    // duration stat reads in minutes.
    private fun sCurveTrip() =
        (0 until 60).map { i ->
            fakeTrackPoint(
                tripId = CURRENT_TRIP_ID,
                timeMs = CURRENT_TRIP_START_MS + i * 10_000L,
                latitude = 35.6580 + i * 0.0004,
                longitude = 139.7016 + 0.0008 * sin(i * 0.25),
                speedMps = 6f + 10f * (0.5f + 0.5f * sin(i * 0.4f)),
                altitudeM = 20.0 + i * 2.5,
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
