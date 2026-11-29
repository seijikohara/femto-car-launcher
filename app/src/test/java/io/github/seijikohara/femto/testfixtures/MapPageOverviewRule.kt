package io.github.seijikohara.femto.testfixtures

import java.io.File

// Gradle runs the :app JVM test tasks with app/ as the working directory, so
// the webmap source sits one level up from there.
private val CameraSource = File("../webmap/src/camera.ts")

/**
 * The OSM page's rule for the rectangle a route overview is fitted into: mirrors the refusal in `overviewFit`
 * (`webmap/src/camera.ts`) with the page's own constants, read from that source. The TypeScript is the SSOT; change
 * both together.
 *
 * Robolectric's WebView runs no script, so a host test that asks whether the page would show the overview it was
 * asked for plays the page's verdict with this object, never with the host's own floor.
 */
internal object MapPageOverviewRule {
    /** `OVERVIEW_MIN_FREE_PX`: the least the rectangle may measure on either axis once the margin is off both sides. */
    val minFreePx: Int = readCameraConstant("OVERVIEW_MIN_FREE_PX")

    /** `OVERVIEW_MARGIN_PX`: the clearance the page keeps inside each side of the rectangle. */
    val marginPx: Int = readCameraConstant("OVERVIEW_MARGIN_PX")

    /**
     * Return whether the page fits the routes into what the insets leave of a map [widthPx] × [heightPx] CSS px. The
     * insets are the shares of the map's height ([top], [bottom]) or width ([right], [left]) a `setRouteOverview` call
     * carries, multiplied out as the page does it.
     */
    fun accepts(
        widthPx: Double,
        heightPx: Double,
        top: Double,
        right: Double,
        bottom: Double,
        left: Double,
    ): Boolean =
        widthPx - left * widthPx - right * widthPx - 2 * marginPx >= minFreePx &&
            heightPx - top * heightPx - bottom * heightPx - 2 * marginPx >= minFreePx

    private fun readCameraConstant(name: String): Int {
        check(CameraSource.isFile) {
            "${CameraSource.path} not found - expected the JVM test working directory to be app/"
        }
        return checkNotNull(Regex("""export const $name = (\d+);""").find(CameraSource.readText())) {
            "${CameraSource.path} declares no whole-number constant $name"
        }.groupValues[1].toInt()
    }
}
