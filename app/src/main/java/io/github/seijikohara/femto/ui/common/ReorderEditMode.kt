package io.github.seijikohara.femto.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.X
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.cardCta

// The shared edit-mode primitives for reorderable icon collections — the drawer's
// pinned dock and the dashboard dock's nav row. One long-press enters edit mode,
// drag reorders, a × badge removes (unpin / hide), and a Done pill exits, so the
// two surfaces read as one interaction rather than two divergent gestures.

// A deliberate sub-floor tap target (< FemtoDimens.MinTouchTarget), sanctioned
// like the map controls' 48 dp exception (AGENTS.md#automotive-overrides). The
// badge is a corner affordance on a tile whose BODY is the >= 64 dp drag
// handle; sizing the × to the floor would blanket the tile and make an
// accidental unpin/hide during a drag-to-arrange more likely, not less. Edit
// mode is a deliberate, stationary action, not a glance-and-tap.
private val RemoveBadgeSize = 28.dp

/**
 * The slots a reorderable collection lays out in, in px: [perLine] slots fill a row before the next row starts, or,
 * where [byColumn], a column before the next column starts; [stepX] from one column to the next and [stepY] from one
 * row to the next. A step of zero holds the item on that axis: a single row of slots steps along x only, a single
 * column along y only.
 */
internal data class ReorderGrid(
    val perLine: Int,
    val stepX: Float,
    val stepY: Float,
    val byColumn: Boolean = false,
) {
    /** [delta] with the axes this grid holds the item on zeroed, so the held item follows the finger only where it moves. */
    fun along(delta: Offset): Offset = Offset(if (stepX > 0f) delta.x else 0f, if (stepY > 0f) delta.y else 0f)
}

/**
 * Advance a drag-reorder by one gesture frame: while the accumulated [dragDelta] has crossed more than half a slot of
 * [grid] along an axis, the dragged item at [fromIndex] moves one slot that way, and the delta is rebased on the new
 * slot. A slot past the last item, at the end of a short last row (or column), is the last item's. Returns the (possibly)
 * reordered list and the residual delta. Pure, so the move math is JVM-unit-testable and shared by both docks whatever
 * the shape of their slots.
 */
internal fun <T> reorderByDrag(
    items: List<T>,
    fromIndex: Int,
    dragDelta: Offset,
    grid: ReorderGrid,
): Pair<List<T>, Offset> {
    if (grid.byColumn) {
        // A column-filled grid is a row-filled grid with its axes swapped.
        val (reordered, residual) =
            reorderByDrag(
                items,
                fromIndex,
                Offset(dragDelta.y, dragDelta.x),
                ReorderGrid(perLine = grid.perLine, stepX = grid.stepY, stepY = grid.stepX),
            )
        return reordered to Offset(residual.y, residual.x)
    }
    if (fromIndex !in items.indices || grid.perLine < 1) return items to dragDelta
    val lastRow = items.lastIndex / grid.perLine
    var column = fromIndex % grid.perLine
    var row = fromIndex / grid.perLine
    var dx = dragDelta.x
    var dy = dragDelta.y
    if (grid.stepX > 0f) {
        while (dx > grid.stepX / 2 && column < grid.perLine - 1) {
            column++
            dx -= grid.stepX
        }
        while (dx < -grid.stepX / 2 && column > 0) {
            column--
            dx += grid.stepX
        }
    }
    if (grid.stepY > 0f) {
        while (dy > grid.stepY / 2 && row < lastRow) {
            row++
            dy -= grid.stepY
        }
        while (dy < -grid.stepY / 2 && row > 0) {
            row--
            dy += grid.stepY
        }
    }
    val target = minOf(row * grid.perLine + column, items.lastIndex)
    // The residual stays measured from the slot the item lands in, so the held item stays under the finger.
    dx += (column - target % grid.perLine) * grid.stepX
    val reordered = if (target == fromIndex) items else items.toMutableList().apply { add(target, removeAt(fromIndex)) }
    return reordered to Offset(dx, dy)
}

/**
 * The in-flight drag of one reorderable row or grid: the held item's
 * [draggingKey], its [dragOffset] from its slot since its last move (on the
 * screen's axes, as a graphics layer translates the item), and whether
 * the finger has passed the touch slop (only then does a drop commit or a
 * cancel revert). Callers remember it without keys: a drag that reorders changes
 * the row's source list, and a holder keyed on that list would reset the drag
 * mid-gesture.
 */
internal class ReorderDragState<K> {
    var draggingKey by mutableStateOf<K?>(null)
        private set
    var dragOffset by mutableStateOf(Offset.Zero)
        private set
    private var travelled by mutableStateOf(false)

    fun start(key: K) {
        draggingKey = key
        dragOffset = Offset.Zero
        travelled = false
    }

    /**
     * Add one frame's [delta], on the screen's axes, and move the [key] item
     * through [order] for every half slot of [grid] it crosses ([reorderByDrag]).
     * The slots run in [layoutDirection], right to left in a right-to-left
     * layout, so the move counts them on x mirrored there while the offset stays
     * on the screen's axes.
     */
    fun <T> dragBy(
        key: K,
        delta: Offset,
        touchSlop: Float,
        order: SnapshotStateList<T>,
        keyOf: (T) -> K,
        grid: ReorderGrid,
        layoutDirection: LayoutDirection,
    ) {
        dragOffset += delta
        if (dragOffset.getDistance() > touchSlop) travelled = true
        val index = order.indexOfFirst { keyOf(it) == key }
        val (reordered, residual) =
            reorderByDrag(order.toList(), index, dragOffset.inLayoutOrder(layoutDirection), grid)
        if (reordered.size == order.size && reordered != order.toList()) {
            order.clear()
            order.addAll(reordered)
        }
        // Mirroring is its own inverse: the residual returns to the screen's axes.
        dragOffset = residual.inLayoutOrder(layoutDirection)
    }

    /** Commit [order]'s keys through [onCommit] if the drag travelled, then drop the held item. */
    fun <T> end(
        order: List<T>,
        keyOf: (T) -> K,
        onCommit: (List<K>) -> Unit,
    ) {
        if (travelled) onCommit(order.map(keyOf))
        draggingKey = null
        dragOffset = Offset.Zero
    }

    /** Restore [order] to [revertTo] if the drag travelled, then drop the held item. */
    fun <T> cancel(
        order: SnapshotStateList<T>,
        revertTo: List<T>,
    ) {
        if (travelled) {
            order.clear()
            order.addAll(revertTo)
        }
        draggingKey = null
        dragOffset = Offset.Zero
    }
}

/**
 * The inputs of one reorderable row that its tiles' drag detectors read at each pointer event: the working [order],
 * the [keyOf] that names an item, the [revertTo] list a cancel restores, and [onCommit], which receives the new key
 * order on lift. A committed drop re-seeds the caller's working order as a new list while the dropped tile's detector
 * keeps running, so a detector that kept the inputs it saw at launch would swap a list no longer drawn on its next drag.
 */
internal class ReorderInputs<T, K>(
    val order: SnapshotStateList<T>,
    val keyOf: (T) -> K,
    val revertTo: List<T>,
    val onCommit: (List<K>) -> Unit,
)

/** Remember the row's [ReorderInputs], updated to this composition's arguments, for [reorderDrag] to read. */
@Composable
internal fun <T, K> rememberReorderInputs(
    order: SnapshotStateList<T>,
    keyOf: (T) -> K,
    revertTo: List<T>,
    onCommit: (List<K>) -> Unit,
): State<ReorderInputs<T, K>> = rememberUpdatedState(ReorderInputs(order, keyOf, revertTo, onCommit))

// [this] with x counted in [layoutDirection]: mirrored in a right-to-left layout,
// where the slots run right to left on the screen.
private fun Offset.inLayoutOrder(layoutDirection: LayoutDirection): Offset =
    if (layoutDirection == LayoutDirection.Rtl) Offset(-x, y) else this

/**
 * Reorder the row of [inputs] by an immediate press-drag on the tile of [key]: the tile's item moves as it crosses
 * the slots of [grid], laid out in [layoutDirection], the row's commit callback receives the new key order on lift,
 * and a cancelled drag restores the row's revert list. A pointer moves on the screen's axes whatever the layout
 * direction, so the caller passes the direction its slots are placed in (LocalLayoutDirection where it composes the
 * row). [key], [grid] and [layoutDirection] are the detector's restart keys. The detector reads [inputs] at each event
 * rather than capturing them at launch, so a drop that re-seeds the row neither restarts the detector nor leaves the
 * next drag of the same tile working on the old list.
 */
internal fun <T, K> Modifier.reorderDrag(
    state: ReorderDragState<K>,
    key: K,
    inputs: State<ReorderInputs<T, K>>,
    grid: ReorderGrid,
    layoutDirection: LayoutDirection,
): Modifier =
    pointerInput(key, grid, layoutDirection) {
        detectDragGestures(
            onDragStart = { state.start(key) },
            onDrag = { change, amount ->
                change.consume()
                inputs.value.let { row ->
                    state.dragBy(
                        key = key,
                        delta = grid.along(amount),
                        touchSlop = viewConfiguration.touchSlop,
                        order = row.order,
                        keyOf = row.keyOf,
                        grid = grid,
                        layoutDirection = layoutDirection,
                    )
                }
            },
            onDragEnd = { inputs.value.let { row -> state.end(row.order, row.keyOf, row.onCommit) } },
            onDragCancel = { inputs.value.let { row -> state.cancel(row.order, row.revertTo) } },
        )
    }

/**
 * The edit-mode remove (×) badge: an error-tinted circle tapped to drop the
 * item (unpin in the drawer, hide on the dashboard dock). Shown only in edit
 * mode, so it never competes with a launch tap in normal use. [label] is the
 * content description (surface-specific: "Remove from dock" vs "Hide").
 */
@Composable
internal fun RemoveBadge(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = Box(
    modifier =
        modifier
            .size(RemoveBadgeSize)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.errorContainer)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
) {
    FemtoIcon(
        imageVector = Lucide.X,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.size(16.dp),
    )
}

/**
 * "Done" pill that leaves edit mode. A filled tonal chip so it reads as the
 * primary way out; sized to the automotive touch floor. [label] is passed so
 * the string stays each surface's own (both currently share
 * [R.string.edit_done]); [labelShown] as in [EditChip].
 */
@Composable
internal fun EditDoneButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.edit_done),
    labelShown: Boolean = true,
) = EditChip(
    icon = Lucide.Check,
    label = label,
    container = MaterialTheme.colorScheme.secondaryContainer,
    content = MaterialTheme.colorScheme.onSecondaryContainer,
    onClick = onClick,
    modifier = modifier,
    labelShown = labelShown,
)

// The chip's inner geometry, which [EditChip] lays out and [rememberEditChipWidth] adds up.
private val EditChipPadding = 16.dp
private val EditChipIconSize = 18.dp
private val EditChipIconGap = 6.dp

/** The height an [EditChip] takes: the tap-target floor. */
internal val EditChipHeight: Dp = FemtoDimens.MinTouchTarget

/** The width an [EditChip] takes with its label hidden: the tap-target square its icon centres in. */
internal val EditIconChipWidth: Dp = maxOf(FemtoDimens.MinTouchTarget, EditChipPadding * 2 + EditChipIconSize)

/**
 * An edit-mode action chip: icon + label on a tinted rounded container, sized
 * to the automotive touch floor. [EditDoneButton] and the dashboard dock's
 * edit actions (Reset, Done) are its instances, so every edit-mode control
 * shares one recipe. Without [labelShown] the chip is the icon alone, centred
 * in the tap-target square, with [label] as its content description: the form a
 * caller picks where the labelled chip does not fit ([rememberEditChipWidth]).
 */
@Composable
internal fun EditChip(
    icon: ImageVector,
    label: String,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    labelShown: Boolean = true,
) = Row(
    modifier =
        modifier
            .defaultMinSize(minWidth = FemtoDimens.MinTouchTarget, minHeight = EditChipHeight)
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .clickable(onClick = onClick)
            .padding(horizontal = EditChipPadding),
    horizontalArrangement = Arrangement.spacedBy(EditChipIconGap, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
) {
    FemtoIcon(
        imageVector = icon,
        contentDescription = label.takeUnless { labelShown },
        tint = content,
        modifier = Modifier.size(EditChipIconSize),
    )
    if (labelShown) Text(text = label, style = MaterialTheme.typography.cardCta(), color = content)
}

/**
 * Return the width an [EditChip] takes with [label] shown: the label set in the
 * chip's style at the current density and font scale, with the chip's padding,
 * icon and gap around it. A caller compares it with the room it has to pick the
 * labelled or the icon-only form ([EditIconChipWidth]) before composing either.
 */
@Composable
internal fun rememberEditChipWidth(label: String): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.cardCta()
    val density = LocalDensity.current
    val labelWidth =
        remember(measurer, label, style, density) {
            with(density) {
                measurer
                    .measure(label, style, maxLines = 1)
                    .size.width
                    .toDp()
            }
        }
    return maxOf(FemtoDimens.MinTouchTarget, labelWidth + EditChipPadding * 2 + EditChipIconSize + EditChipIconGap)
}
