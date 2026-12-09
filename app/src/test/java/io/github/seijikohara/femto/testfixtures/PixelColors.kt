package io.github.seijikohara.femto.testfixtures

import androidx.compose.ui.graphics.Color

/**
 * Return the squared distance between this colour and [other] in RGB, alpha ignored: how a pixel test tells a drawn
 * fill from the track beside it without pinning exact colour values.
 */
internal fun Color.distanceTo(other: Color): Float =
    listOf(red - other.red, green - other.green, blue - other.blue).sumOf { (it * it).toDouble() }.toFloat()
