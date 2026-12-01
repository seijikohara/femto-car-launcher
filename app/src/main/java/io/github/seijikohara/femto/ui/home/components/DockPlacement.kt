package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DockWidth

// The width a horizontal bar lays out in on a [viewportWidth] dashboard: the
// viewport less the start and end margins dockFloatPadding insets the floating
// bar by. Read off dockFloatPadding rather than restating the margin, so the two
// move together. The layout direction only decides which of the two margins is
// the start one; their sum — all this needs — is the same either way.
private fun horizontalDockWidth(
    viewportWidth: Dp,
    dockMargin: Dp,
): Dp {
    // BOTTOM stands in for either horizontal position: dockFloatPadding gives
    // BOTTOM and TOP the same start/end margins, and only their sum is read here.
    val floatPadding = dockFloatPadding(DockPosition.BOTTOM, dockMargin)
    return viewportWidth -
        floatPadding.calculateStartPadding(LayoutDirection.Ltr) -
        floatPadding.calculateEndPadding(LayoutDirection.Ltr)
}

// Whether the map's bottom-start attribution credit must be lifted clear of the
// dock instead of sitting flush in the corner as OSM/OpenFreeMap intend. Only a
// bottom-hosted dock reaches that corner, and only while the bar spans the width:
// a centred pill leaves the corner free.
//
// [viewportWidth] is the dashboard viewport, NOT the bar's own width, so this
// converts (horizontalDockWidth) before asking horizontalDockUsesPill. That
// conversion is the whole point of taking [dockMargin]: HorizontalDock answers
// the same question against the width it was actually given, and handing this
// one the raw viewport instead put the two answers a float margin apart —
// enough to disagree in real width bands and leave the credit under a
// full-width bar. Per-backend map attribution is an invariant here, so this
// stays a second evaluation of the SAME predicate on the SAME width; changing
// either side's inputs means changing both.
internal fun mapCreditClearsDock(
    dockPosition: DockPosition,
    dockWidth: DockWidth,
    viewportWidth: Dp,
    dockMargin: Dp,
    navCount: Int,
    statusCount: Int,
): Boolean {
    if (dockPosition != DockPosition.BOTTOM) return false
    val barWidth = horizontalDockWidth(viewportWidth, dockMargin)
    if (horizontalDockUsesPill(dockWidth, barWidth, navCount, statusCount)) return false
    // A bar wider than the content cap is clamped and centred (see
    // extendedDockMaxWidth), so it no longer reaches the bottom-start corner and
    // the credit belongs flush in it again.
    return barWidth <= extendedDockMaxWidth(dockShowsStatus(barWidth, navCount, statusCount))
}

// Margins that float the dock off its free edges by [margin] (a vertical rail's
// inner edge faces the dashboard, where the overlay inset already opens the gap).
// A horizontal bar floats off its start / end / hosting edges — the fixed pill
// centres within that inset band and the weight-shared fallback fills it; a
// vertical rail floats off its top / bottom / hosting edges.
internal fun dockFloatPadding(
    position: DockPosition,
    margin: Dp,
): PaddingValues =
    when (position) {
        DockPosition.BOTTOM -> PaddingValues(start = margin, end = margin, bottom = margin)
        DockPosition.TOP -> PaddingValues(start = margin, end = margin, top = margin)
        DockPosition.LEFT -> PaddingValues(top = margin, bottom = margin, start = margin)
        DockPosition.RIGHT -> PaddingValues(top = margin, bottom = margin, end = margin)
    }

// Padding that keeps the overlay region clear of the dock on its hosting edge.
internal fun dockEdgePadding(
    position: DockPosition,
    extent: Dp,
): PaddingValues =
    when (position) {
        DockPosition.BOTTOM -> PaddingValues(bottom = extent)
        DockPosition.TOP -> PaddingValues(top = extent)
        DockPosition.LEFT -> PaddingValues(start = extent)
        DockPosition.RIGHT -> PaddingValues(end = extent)
    }

// Alignment that pins the dock to its hosting edge within the full-screen box.
internal fun dockAlignment(position: DockPosition): Alignment =
    when (position) {
        DockPosition.BOTTOM -> Alignment.BottomCenter
        DockPosition.TOP -> Alignment.TopCenter
        DockPosition.LEFT -> Alignment.CenterStart
        DockPosition.RIGHT -> Alignment.CenterEnd
    }
