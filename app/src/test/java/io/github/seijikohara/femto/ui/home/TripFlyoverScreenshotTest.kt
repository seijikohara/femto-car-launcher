package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.seijikohara.femto.data.location.TrackPointEntity
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.ScreenshotCompareOptions
import io.github.seijikohara.femto.testfixtures.fakeTrackPoint
import io.github.seijikohara.femto.testfixtures.goldenPath
import io.github.seijikohara.femto.ui.home.components.TripFlyoverFallback
import io.github.seijikohara.femto.ui.home.components.TripGeometry
import io.github.seijikohara.femto.ui.home.components.TripWireframe
import io.github.seijikohara.femto.ui.home.components.backgroundColor
import io.github.seijikohara.femto.ui.home.components.rememberTripScenePalette
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.sin

/**
 * Goldens for the trip-flyover scene in both themes, plus a trip due north along the grid's centre line, rendered through the 2D
 * fallback — which shares the baked wireframe (and therefore the exact scene
 * colours) with the native Vulkan path. This pins the "mesmerize" look: the
 * turbo gradient bright-on-dark, and the jewel-toned gradient on the light
 * scene (a plain darkening once collapsed it into near-black line work). The
 * frame is deterministic: fixed synthetic geometry, a fixed draw-on playhead,
 * and the orbit clock frozen just past the intro dolly so the camera sits at
 * its settled orbit distance.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TripFlyoverScreenshotTest {
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun flyover_scene_dark() = capture("trip-flyover-dark-853x512", darkTheme = true)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun flyover_scene_light() = capture("trip-flyover-light-853x512", darkTheme = false)

    // A flat trip due north lies on the grid's centre line: the track must stay
    // readable over it in both themes.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun flyover_due_north_dark() = capture("trip-flyover-due-north-dark-853x512", darkTheme = true, dueNorthTrip())

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun flyover_due_north_light() = capture("trip-flyover-due-north-light-853x512", darkTheme = false, dueNorthTrip())

    private fun capture(
        name: String,
        darkTheme: Boolean,
        trip: List<TrackPointEntity> = sCurveTrip(),
    ) {
        captureRoboImage(filePath = goldenPath(name), roborazziOptions = ScreenshotCompareOptions) {
            FemtoTheme(darkTheme = darkTheme) {
                FlyoverScene(trip)
            }
        }
    }

    @Composable
    private fun FlyoverScene(trip: List<TrackPointEntity>) {
        val palette = rememberTripScenePalette()
        val geometry = requireNotNull(TripGeometry.from(trip))
        Box(Modifier.fillMaxSize().background(palette.backgroundColor())) {
            TripFlyoverFallback(
                wireframe = TripWireframe.build(geometry, palette),
                progress = 0.85f,
                elapsed = 6f,
                palette = palette,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    // A straight, level drive due north across the speed range.
    private fun dueNorthTrip() =
        (0 until 60).map { i ->
            fakeTrackPoint(
                tripId = 0L,
                timeMs = i * 1_000L,
                latitude = 35.6580 + i * 0.0004,
                speedMps = 6f + 10f * (0.5f + 0.5f * sin(i * 0.4f)),
                altitudeM = null,
            )
        }

    // The preview's climbing S-curve: exercises the speed gradient across its
    // range, the elevation curtain, and the grid in one deterministic frame.
    private fun sCurveTrip() =
        (0 until 60).map { i ->
            fakeTrackPoint(
                tripId = 0L,
                timeMs = i * 1_000L,
                latitude = 35.6580 + i * 0.0004,
                longitude = 139.7016 + 0.0008 * sin(i * 0.25),
                speedMps = 6f + 10f * (0.5f + 0.5f * sin(i * 0.4f)),
                altitudeM = 20.0 + i * 2.5,
            )
        }
}
