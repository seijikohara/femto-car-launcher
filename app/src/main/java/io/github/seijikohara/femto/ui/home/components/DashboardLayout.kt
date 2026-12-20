package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DriverSide
import io.github.seijikohara.femto.ui.home.DashboardSettings
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import kotlin.math.ceil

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
// calendar + weather pair's place, from the cards that show (PanelVisibility.resolved).
// Only without a card beside it (the weather or the info card): beside one the calendar takes the pair's height, as the agenda
// card does, so the pair still reads as one row with both heads on the shared hero
// line. The stacked cards only: in the wide portrait row the music card stands
// beside it (InfoCardRow).
internal fun calendarWrapsHead(
    panels: PanelVisibility,
    calendarDateOnly: Boolean,
): Boolean = calendarDateOnly && panels.calendar && !panels.weather && !panels.info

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

// The narrowest a calendar or weather card may be beside the music card in the wide
// portrait row (infoCardsFitOneRow). The landscape pair cards run from about 106 dp
// (a 260 dp column at the 24 dp margin) to about 163 dp (a 350 dp column at the 12 dp
// margin), and the 853 × 512 dp reference head unit gives each about 158 dp: a row
// card is never narrower than the pair the cards are designed around.
internal val RowPairCardMinWidth: Dp = 160.dp

// Whether the portrait band's info cards fit in one row: the music card at its
// landscape width ([musicWidth], DashboardLayout.landscapeCardWidth) and two pair cards
// of at least RowPairCardMinWidth, with a gap between each. Two pair cards even when
// one is hidden, so hiding a card never turns the band over between its two forms.
// Judged in pixels, with the rounding InfoCardRow splits the band by: summing dp and
// rounding once could let a pair card come out a pixel under RowPairCardMinWidth. The
// minimum rounds up for the same reason, so no pair card is ever under it.
internal fun infoCardsFitOneRow(
    bandWidth: Int,
    musicWidth: Dp,
    cardGap: Dp,
    density: Density,
): Boolean =
    with(density) {
        bandWidth >=
            musicWidth.roundToPx() + ceil(RowPairCardMinWidth.toPx()).toInt() * 2 + cardGap.roundToPx() * 2
    }

// Ceiling on the floating card cluster's height (right column and portrait band).
// The cluster takes its height from its cards (FloatingCardColumn); the ceiling only
// keeps a busy calendar from taking more than this much of a tall display (1080 dp+)
// from the full-bleed map.
internal val CardClusterMaxHeight: Dp = 680.dp

// The most of the height the portrait bottom card band may take (and at most
// CardClusterMaxHeight on tall panels); the band wraps its cards below it.
internal const val PORTRAIT_CARD_HEIGHT_FRACTION = 0.52f

// Where the dashboard puts its cards, its dock and the marker, decided from the
// viewport and the settings alone (dashboardLayout). DashboardScaffold builds it from
// its constraints on every pass; the measured sizes (the speed readout, the wrapping
// portrait band, the clock) stay with the composables that measure them.
internal data class DashboardLayout(
    val outerPad: Dp,
    val landscapeCards: Boolean,
    val bottomCards: Boolean,
    val floatingCardWidth: Dp,
    val dockExtent: Dp,
    val attributionBottomInset: Dp,
    val leftSafeFraction: Float,
    val rightSafeFraction: Float,
    val bottomCardBand: Dp,
    val markerMiddle: Dp,
) {
    // One spacing unit: the inter-card gap equals the outer margin, so every floating
    // panel carries uniform margins on all four sides (gap-to-neighbour == edge-margin).
    val cardGap: Dp get() = outerPad

    val hasCards: Boolean get() = landscapeCards || bottomCards

    // What the landscape card column covers from its side edge: the marker's side
    // reserve and the speed readout's inset, so the two share one centre line.
    val cardFootprint: Dp get() = cardColumnFootprint(landscapeCards, floatingCardWidth, cardGap)

    // The landscape cards' own width: the column less the one outer margin it holds on
    // its card side. The wide portrait row gives the music card this width too.
    val landscapeCardWidth: Dp get() = floatingCardWidth - outerPad

    // How far the clock and the map corner keep from the card side: the column's
    // footprint in landscape, the outer margin otherwise.
    val clockInset: Dp get() = if (landscapeCards) cardFootprint else outerPad
}

// The card column's outer margin lives inside floatingCardWidth (its width is fixed
// before the padding applies), so the column's on-screen footprint is
// floatingCardWidth alone — adding outerPad on top double-counted the margin and
// doubled the clock <-> cards gap relative to every other panel gap. One gap beyond it
// is where the next overlay starts.
private fun cardColumnFootprint(
    landscapeCards: Boolean,
    floatingCardWidth: Dp,
    cardGap: Dp,
): Dp = if (landscapeCards) floatingCardWidth + cardGap else 0.dp

internal fun dashboardLayout(
    viewport: DpSize,
    settings: DashboardSettings,
): DashboardLayout {
    val compact = viewport.height < CompactHeightBreakpoint || viewport.width < CompactWidthBreakpoint
    val portrait = viewport.height > viewport.width
    val outerPad = if (compact) CompactScreenPadding else FemtoDimens.ScreenPadding
    val hasCards = settings.panels.anyInfoPanel
    // Landscape floats the cards as a right-hand column over the map; portrait drops
    // them to a bottom band. The column compresses to the available height on a short
    // landscape (a phone) and caps on a tall one, so the map keeps the left either way.
    val landscapeCards = hasCards && !portrait
    val bottomCards = hasCards && portrait

    // The landscape card column scales with the viewport (wider panels give the
    // side-by-side calendar + weather room) but is clamped so it neither shrinks
    // those cards to nothing on a 16:9 unit nor eats the map on an ultra-wide one.
    val floatingCardWidth = (viewport.width * FLOATING_CARD_WIDTH_FRACTION).coerceIn(
        FloatingCardWidthMin,
        FloatingCardWidthMax,
    )

    // The dock floats over the map as a rounded panel, inset from its edge by
    // outerPad like the cards; the overlays inset by that whole footprint (the
    // margin + the thickness) so none sit under it.
    val dockExtent = FemtoDimens.DockThickness + outerPad

    val attributionBottomInset =
        if (mapCreditClearsDock(
                dockPosition = settings.dockPosition,
                dockWidth = settings.dockWidth,
                viewportWidth = viewport.width,
                dockMargin = outerPad,
                navCount = settings.dock.visibleNav.size,
                statusCount = settings.dock.visibleStatus.size,
            )
        ) {
            dockExtent
        } else {
            0.dp
        }

    // What covers the map from each side edge: the landscape card column on the
    // driver's side, and a dock on the left or the right edge. The marker sits at the
    // middle of what is left between the two, which is also where the speed overlay
    // is centred, so the two share one centre line in every arrangement. The bottom
    // (portrait) cards and the bottom dock extend the bottom safe band instead.
    val mirror = settings.driverSide == DriverSide.LEFT
    val cardReserve = cardColumnFootprint(landscapeCards, floatingCardWidth, cardGap = outerPad)
    val rightReserve =
        (if (mirror) 0.dp else cardReserve) + (if (settings.dockPosition == DockPosition.RIGHT) dockExtent else 0.dp)
    val leftReserve =
        (if (mirror) cardReserve else 0.dp) + (if (settings.dockPosition == DockPosition.LEFT) dockExtent else 0.dp)
    // The ceiling on the band's height: a fraction of the overlay box (the viewport
    // already inset by the dock), capped on tall portrait panels so a busy calendar
    // never takes the map's share. The band wraps its cards below it, and stands in
    // for the band's height until the band has been measured (bottomCardExtent).
    val bottomCardBand =
        if (bottomCards) {
            ((viewport.height - dockExtent) * PORTRAIT_CARD_HEIGHT_FRACTION).coerceAtMost(CardClusterMaxHeight)
        } else {
            0.dp
        }
    return DashboardLayout(
        outerPad = outerPad,
        landscapeCards = landscapeCards,
        bottomCards = bottomCards,
        floatingCardWidth = floatingCardWidth,
        dockExtent = dockExtent,
        attributionBottomInset = attributionBottomInset,
        leftSafeFraction = sideSafeFraction(leftReserve, viewport.width),
        rightSafeFraction = sideSafeFraction(rightReserve, viewport.width),
        bottomCardBand = bottomCardBand,
        // The middle of the map in the overlay box's own frame, which a top dock insets: the
        // highest the Marker position setting can put the marker (see DashboardOverlays).
        markerMiddle =
            viewport.height / 2 - (if (settings.dockPosition == DockPosition.TOP) dockExtent else 0.dp),
    )
}

// The height the portrait band actually takes: the band wraps its cards below
// the ceiling bottomCardBand and reports its measured [wrappedBandHeight], so
// the speed overlay, the marker reserve and the map controls follow the band's
// top edge. Until the first measure (and after the mode turns over, which resets
// it) the ceiling stands in: an unmeasured [wrappedBandHeight] is zero.
internal fun DashboardLayout.bottomCardExtent(wrappedBandHeight: Dp): Dp =
    if (bottomCards && wrappedBandHeight > 0.dp) wrappedBandHeight else bottomCardBand

// The share of the viewport's height the map keeps the marker above: the speed
// readout, its clearance, a bottom dock and what lies below the readout. In px, as
// the map takes it: the height rounds to whole pixels, the insets do not. Not capped
// at the middle: where the bottom overlays reach past it, the map raises the marker
// to their top edge, and the map page bounds how far it rises (webmap/src/style.ts
// markerDrop), as it bounds the side shifts.
internal fun Density.bottomSafeFraction(
    viewportHeight: Dp,
    speedHeightPx: Int,
    dockPosition: DockPosition,
    layout: DashboardLayout,
    bottomCardExtent: Dp,
): Float =
    viewportHeight.roundToPx().let { heightPx ->
        if (heightPx > 0) {
            val dockBottom = if (dockPosition == DockPosition.BOTTOM) layout.dockExtent else 0.dp
            val overlay = speedHeightPx + (MarkerOverlayClearance + dockBottom).toPx()
            val below = speedOverlayBottomInset(layout.bottomCards, layout.cardGap, bottomCardExtent).toPx()
            ((overlay + below) / heightPx).coerceIn(0f, 1f)
        } else {
            0f
        }
    }

// The speed readout's top edge, in the overlay box's frame: it ends [speedBottomInset]
// above the box's bottom edge (speedOverlayBottomInset) and is [speedHeight] tall.
internal fun speedReadoutTop(
    overlayHeight: Dp,
    speedBottomInset: Dp,
    speedHeight: Dp,
): Dp = overlayHeight - speedBottomInset - speedHeight

// The lowest line a route card may end at, in the overlay box's frame, from the speed
// readout's top edge (speedReadoutTop). The chevron's
// centre never sits above the higher of two lines: the bottom overlays' top edge,
// where the map raises the marker once they pass the middle, and the middle, below
// which Marker position drops it. So the cards end a gap above the readout, or at the
// highest the chevron's top can come where that is higher, whatever the setting: the
// chevron gets no gap of its own. Past the page's rise cap the marker stops lower,
// under the overlays, so there the bound is a little generous.
internal fun routeCardSpeedTop(
    speedTop: Dp,
    markerMiddle: Dp,
    chevronReach: Dp,
    gap: Dp,
): Dp =
    (minOf(speedTop - MarkerOverlayClearance, markerMiddle) - chevronReach).let { chevronTop ->
        minOf(speedTop, chevronTop + gap)
    }

// The stretch of the overlay box's height, from its top, that the map control column
// centres in. Over portrait's bottom card band, the full height would centre the column
// under the cards, so the stretch runs from a gap below the compass, which shares the
// column's edge, to a gap above the speed readout's top edge ([speedTop]), which rides
// the band. Elsewhere the column has the whole height, where nothing covers its middle.
// The stretch can come out shorter than the column, or even empty, on a short portrait
// screen; the column then starts at its top (DashboardOverlays).
internal fun mapControlsStretch(
    overlayHeight: Dp,
    layout: DashboardLayout,
    speedTop: Dp,
): ClosedRange<Dp> =
    if (layout.bottomCards) {
        layout.outerPad + MapCompassSize + layout.cardGap..speedTop - layout.cardGap
    } else {
        0.dp..overlayHeight
    }
