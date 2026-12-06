package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * The top row beside the clock and the line below it, on the side opposite the cards, in the overlay box's frame: the
 * one description both the video window and the route cards are placed in, so the turn card and the window are decided
 * ([turnCardAndWindow]) against the same row. [start] clears the compass and control column, [topRowRoom] is the top
 * row's width beside the clock before an element's own cap, and [belowClockRoom] is the map area's width past [start].
 */
internal data class MapCornerRow(
    val start: Dp,
    val topRowRoom: Dp,
    val topRowTop: Dp,
    val belowClockTop: Dp,
    val belowClockRoom: Dp,
    val mapAreaWidth: Dp,
)

// Each expression keeps its operand order: Dp arithmetic is floating point, and
// a reordered sum can round differently and flip a `<=` decision by a pixel.
internal fun mapCornerRow(
    overlayWidth: Dp,
    mapAreaWidth: Dp,
    outerPad: Dp,
    gap: Dp,
    clockInset: Dp,
    clockSize: DpSize,
): MapCornerRow {
    val start = mapControlsClearance(outerPad, gap)
    return MapCornerRow(
        start = start,
        topRowRoom = overlayWidth - clockInset - clockSize.width - gap - start,
        topRowTop = outerPad,
        belowClockTop = outerPad + maxOf(clockSize.height, MapCompassSize) + gap,
        belowClockRoom = mapAreaWidth - start - outerPad,
        mapAreaWidth = mapAreaWidth,
    )
}

/** Return the top corner on the side opposite the cards, where the compass, the video window and the route cards sit. */
internal fun oppositeTopCorner(mirror: Boolean): Alignment = if (mirror) Alignment.TopEnd else Alignment.TopStart

/** Return [start] and [top] as insets from [oppositeTopCorner]. */
internal fun cornerInsets(
    mirror: Boolean,
    start: Dp,
    top: Dp,
): PaddingValues = if (mirror) PaddingValues(end = start, top = top) else PaddingValues(start = start, top = top)

// Where the video window sits, as insets from the top corner on the side
// opposite the cards, and how wide it is.
internal data class VideoWindowPlacement(
    val start: Dp,
    val top: Dp,
    val width: Dp,
) {
    fun insets(mirror: Boolean): PaddingValues = cornerInsets(mirror, start, top)
}

// The window clears the outer column the compass and the map control column
// share, so neither is covered whatever the height. It is about a third of the
// map area's width (16:9 sets the height), between a floor that keeps its
// 16 sp line and 64 dp button legible and a ceiling that keeps it small on a
// wide panel, and never wider than the map area leaves beside that column. It
// sits in the top row when that row has room beside the clock, which sits in
// the top corner on the card side; otherwise it drops below the clock, which
// keeps it in the upper part of the map, clear of the speed readout at the
// bottom and of the self-marker, which the map places below centre or, where
// the bottom overlays pass the middle, just above the readout
// (VideoWindowLayoutTest checks it on every geometry).
internal fun videoWindowPlacement(row: MapCornerRow): VideoWindowPlacement {
    val width =
        (row.mapAreaWidth * VIDEO_WINDOW_WIDTH_FRACTION)
            .coerceIn(VideoWindowMinWidth, VideoWindowMaxWidth)
            .coerceAtMost(row.belowClockRoom)
    val top = if (width <= row.topRowRoom) row.topRowTop else row.belowClockTop
    return VideoWindowPlacement(start = row.start, top = top, width = width)
}

// The video window's width as a share of the map area, and its bounds.
private const val VIDEO_WINDOW_WIDTH_FRACTION = 1f / 3f
private val VideoWindowMinWidth: Dp = 240.dp
private val VideoWindowMaxWidth: Dp = 480.dp

// The inset from the edge opposite the cards that clears the column the
// compass and the map control column share, plus a gap: where the video window
// and the route choice card start.
private fun mapControlsClearance(
    outerPad: Dp,
    gap: Dp,
): Dp = outerPad + maxOf(MapCompassSize, MapControlsStripWidth) + gap

// Where a route card (the route choice card, the turn card) sits, as insets
// from the top corner on the side opposite the cards, how wide it is, and how
// tall it may grow.
internal data class RouteCardPlacement(
    val start: Dp,
    val top: Dp,
    val width: Dp,
    val maxHeight: Dp,
) {
    fun insets(mirror: Boolean): PaddingValues = cornerInsets(mirror, start, top)
}

// The two places a route card may take, both starting past the compass and
// control column, as the video window does: the top row beside the clock,
// where it has the most height, and below the clock, where it takes the map
// area's width. [topRowRoom] is the top row's width before the card's cap.
// Either way the compass, the control column, the clock and the cards stay
// uncovered, and [RouteCardPlacement.maxHeight] keeps the card above the speed
// readout's top edge and above the highest the vehicle's chevron can come (the
// caller's speedTop); RouteChoiceLayoutTest and TurnCardLayoutTest check both on
// every geometry.
internal data class RouteCardSlots(
    val topRow: RouteCardPlacement,
    val belowClock: RouteCardPlacement,
    val topRowRoom: Dp,
) {
    // The route choice card's place: the top row where it leaves room for
    // [cardMinWidth] (its three tiles), as on a phone in landscape, else
    // below the clock. Its tiles scroll inside it only where the speed
    // readout leaves less room than its own height.
    fun placement(cardMinWidth: Dp): RouteCardPlacement = if (topRowRoom >= cardMinWidth) topRow else belowClock
}

// [speedTop] is the speed readout's top edge, from the top of the overlay box;
// each slot is [cardMaxWidth] wide at most.
internal fun routeCardSlots(
    row: MapCornerRow,
    speedTop: Dp,
    gap: Dp,
    cardMaxWidth: Dp,
): RouteCardSlots {
    fun slot(
        top: Dp,
        room: Dp,
    ) = RouteCardPlacement(
        start = row.start,
        top = top,
        width = room.coerceIn(0.dp, cardMaxWidth),
        maxHeight = (speedTop - gap - top).coerceAtLeast(0.dp),
    )
    return RouteCardSlots(
        topRow = slot(top = row.topRowTop, room = row.topRowRoom),
        belowClock = slot(top = row.belowClockTop, room = row.belowClockRoom),
        topRowRoom = row.topRowRoom,
    )
}

/** Where the turn card goes, and in which form: decided once, and drawn as decided. */
internal data class TurnCardPlace(
    val placement: RouteCardPlacement,
    val form: TurnCardForm,
)

/** What the dashboard draws of the turn card and the video window in a frame. */
internal data class TurnCardAndWindow(
    val card: TurnCardPlace?,
    /** Whether the video window, where it is on, may show. */
    val windowShown: Boolean,
)

/**
 * Return what the dashboard draws of the turn card and the video window: the one place that decides both. [sizes] is
 * null where the route has no turn card, [slots] null until the clock and the speed readout have been measured, and
 * [window] null where the video window is off, else its top and bottom edges.
 *
 * Where the card and the window fit side by side, both show. Where they do not, the card takes its place as if the
 * window were not there and the window does not show; where no card fits even then, the window shows as ever. While a
 * turn card waits for the first measure, the window waits with it, so it never shows for one frame and goes.
 */
internal fun turnCardAndWindow(
    sizes: TurnCardSizes?,
    slots: RouteCardSlots?,
    window: Pair<Dp, Dp>?,
    gap: Dp,
): TurnCardAndWindow =
    when {
        sizes == null -> {
            TurnCardAndWindow(card = null, windowShown = true)
        }

        slots == null -> {
            TurnCardAndWindow(card = null, windowShown = false)
        }

        else -> {
            turnCardPlaceOrNull(sizes, slots, window, gap)?.let { TurnCardAndWindow(it, windowShown = true) }
                ?: turnCardPlaceOrNull(sizes, slots, window = null, gap = gap)?.let {
                    TurnCardAndWindow(it, windowShown = window == null)
                }
                ?: TurnCardAndWindow(card = null, windowShown = true)
        }
    }

/**
 * Return where the turn card goes, or null for no card: the first of the full card in the top row, the full card
 * below the clock, the compact card below the clock and the compact card in the top row that [sizes] say fits. The
 * video [window], its top and bottom edges where it shows, starts where the card does, so a slot it reaches into, or
 * reaches within [gap] of, is not available, and a slot above it ends [gap] above it.
 */
private fun turnCardPlaceOrNull(
    sizes: TurnCardSizes,
    slots: RouteCardSlots,
    window: Pair<Dp, Dp>?,
    gap: Dp,
): TurnCardPlace? {
    val topRow = slots.topRow.clearOf(window, gap)
    val belowClock = slots.belowClock.clearOf(window, gap)
    return listOf(topRow to true, belowClock to true, belowClock to false, topRow to false)
        .firstNotNullOfOrNull { (slot, full) ->
            slot?.let { place ->
                sizes
                    .formOrNull(place.width, place.maxHeight)
                    ?.takeIf { form -> (form == TurnCardForm.FULL) == full }
                    ?.let { form -> TurnCardPlace(place, form) }
            }
        }
}

// This slot as it stays clear of the [video] window's top and bottom edges: unchanged where the window ended above
// it, ending [gap] above a window below it, and not available where the window reaches into it.
private fun RouteCardPlacement.clearOf(
    video: Pair<Dp, Dp>?,
    gap: Dp,
): RouteCardPlacement? =
    when {
        video == null -> this
        video.first > top -> copy(maxHeight = minOf(maxHeight, (video.first - gap - top).coerceAtLeast(0.dp)))
        top < video.second + gap -> null
        else -> this
    }
