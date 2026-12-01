package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// The share of the map's width that [reserve] covers from one side edge, as the map
// takes it (MapConfig.rightSafeFraction / leftSafeFraction). Not capped here: the map
// page bounds how far the marker moves (webmap/src/style.ts markerXFraction), and a
// cap of its own here (0.45, once) left the marker short of the middle of the exposed
// strip on a narrow screen with the dock on the cards' side.
internal fun sideSafeFraction(
    reserve: Dp,
    width: Dp,
): Float = if (width > 0.dp) (reserve / width).coerceIn(0f, 1f) else 0f

// How far above the overlay box's bottom edge the speed readout ends. In landscape one
// card gap, above the edge or the dock. In portrait the card band's extent and no more:
// the band pads its cards by the same gap at the top, so the readout sits one gap above
// the cards, like each card above its neighbour.
internal fun speedOverlayBottomInset(
    bottomCards: Boolean,
    cardGap: Dp,
    bottomCardExtent: Dp,
): Dp = if (bottomCards) bottomCardExtent else cardGap

// The horizontal inset for a dashboard overlay that sits on the card side of the
// screen — [horizontal] rides the end edge for the default RIGHT driver and flips to
// the start edge when [mirror] anchors the dashboard to a LEFT driver. [top] / [bottom]
// carry the unchanged vertical insets. Overlays opposite the cards (the map controls)
// invert the alignment themselves; this helper only builds the card-side reserve.
internal fun cardSideInset(
    mirror: Boolean,
    horizontal: Dp,
    top: Dp = 0.dp,
    bottom: Dp = 0.dp,
): PaddingValues =
    if (mirror) {
        PaddingValues(start = horizontal, top = top, bottom = bottom)
    } else {
        PaddingValues(end = horizontal, top = top, bottom = bottom)
    }

// Whether the date-only calendar card wraps its head instead of taking the
// weighted calendar + weather row. Only without the weather card: beside it the
// calendar keeps the row's height, as the agenda card does, so the pair still
// reads as one row with both heads on the shared hero line.
internal fun calendarWrapsHead(
    panels: PanelVisibility,
    calendarDateOnly: Boolean,
): Boolean = calendarDateOnly && panels.calendar && !panels.weather

// Below either breakpoint the dashboard switches to its compact spacing. The
// thresholds are deliberately coarse: they separate small / short head units from
// large in-dash panels without targeting any one resolution. The height threshold
// sits above the common ~512 dp 5:3 projection so those short landscapes take the
// tighter spacing, leaving more room for the floating cards.
internal val CompactHeightBreakpoint: Dp = 560.dp
internal val CompactWidthBreakpoint: Dp = 600.dp

// Compact outer spacing; the comfortable value is the FemtoDimens default used on
// large panels. The inter-card gap reuses this same value (cardGap = outerPad) so
// panel margins stay uniform.
internal val CompactScreenPadding: Dp = 12.dp

// Extra room kept above the speed overlay so the self-marker chevron (and most of
// its ripple) clears it; together with the panel gap (cardGap) it forms the bottom
// band the marker drop must avoid (MapConfig.bottomSafeFraction).
internal val MarkerOverlayClearance: Dp = 20.dp

// The landscape floating card column scales with the viewport so the side-by-side
// calendar + weather cards keep usable width, clamped at both ends. The fraction
// derives MapConfig.rightSafeFraction without a second layout pass; ~0.40 leaves
// the bulk of a 5:3 (853 dp) panel for the map, the min keeps a 16:9 unit's cards
// legible, and the max stops an ultra-wide panel from eating the map.
internal const val FLOATING_CARD_WIDTH_FRACTION = 0.40f
internal val FloatingCardWidthMin: Dp = 260.dp
internal val FloatingCardWidthMax: Dp = 350.dp

// Cap on the floating card cluster's height (right column and portrait band) so the
// cards keep their designed proportions on tall displays (1080 dp+) instead of
// stretching — the music card especially — into sparse glass; the freed height goes
// to the full-bleed map. Sits above the 720 dp head-unit column, which still fills.
internal val CardClusterMaxHeight: Dp = 680.dp

// The share of the height the portrait bottom card band takes (capped by
// CardClusterMaxHeight on tall panels).
internal const val PORTRAIT_CARD_HEIGHT_FRACTION = 0.52f
