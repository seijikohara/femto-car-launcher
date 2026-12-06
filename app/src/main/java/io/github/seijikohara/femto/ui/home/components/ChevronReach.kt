package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.display.MapBackend
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Half the vehicle chevron's box: webmap/index.html draws #self-marker's svg 34 px (dp in the WebView) square, its tip
 * at the top edge's middle.
 */
internal val ChevronHalfBox: Dp = 17.dp

/**
 * Return the vertical squash the map's [tiltDeg] puts on the chevron: the page lays it on the ground with
 * `perspective(600px) rotateX(tilt)` (webmap/src/chevron.ts), whose first-order effect is cos(tilt); the perspective
 * shrinks the receding top further.
 */
internal fun chevronSquash(tiltDeg: Int): Float = cos(Math.toRadians(tiltDeg.toDouble())).toFloat()

/**
 * Return an upper bound on how far above its centre the vehicle's chevron draws on the map [mapConfig] describes. On
 * the OpenStreetMap map it points up heading-up, so its tip reaches half the box; north-up turns it in plane, so a
 * corner of the box may come to the top; either is squashed by the tilt. On Google the page lays no perspective on a
 * raster map and turns the chevron there, and the launcher cannot tell raster from vector (Automatic leaves it to the
 * provider), so the corner counts unsquashed.
 */
internal fun chevronReach(mapConfig: MapConfig): Dp =
    with(mapConfig) {
        when (backend) {
            MapBackend.OSM -> ChevronHalfBox * (if (northUp) CornerPerHalfSide else 1f) * chevronSquash(tiltDeg)
            MapBackend.GOOGLEMAPS -> ChevronHalfBox * CornerPerHalfSide
        }
    }

// The box's corner distance from its centre, per half side.
private val CornerPerHalfSide = sqrt(2f)
