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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.X
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.cardCta
import kotlin.math.abs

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
 * Advance a horizontal/vertical drag-reorder by one gesture frame: while the
 * accumulated [dragDelta] has crossed more than half a slot ([stepPx]) the
 * dragged item at [fromIndex] swaps one position in that direction and the
 * delta is rebased on the new slot. Returns the (possibly) reordered list and
 * the residual delta. Pure, so the swap math is JVM-unit-testable and shared by
 * both docks regardless of axis (the caller feeds the along-axis delta).
 */
internal fun <T> reorderByDrag(
    items: List<T>,
    fromIndex: Int,
    dragDelta: Float,
    stepPx: Float,
): Pair<List<T>, Float> {
    if (fromIndex !in items.indices || stepPx <= 0f) return items to dragDelta
    val reordered = items.toMutableList()
    var index = fromIndex
    var delta = dragDelta
    while (delta > stepPx / 2 && index < reordered.lastIndex) {
        reordered.add(index + 1, reordered.removeAt(index))
        index++
        delta -= stepPx
    }
    while (delta < -stepPx / 2 && index > 0) {
        reordered.add(index - 1, reordered.removeAt(index))
        index--
        delta += stepPx
    }
    return reordered to delta
}

/**
 * The in-flight drag of one reorderable row: the held item's [draggingKey],
 * its along-axis [dragDelta] since its last swap, and whether the finger has
 * passed the touch slop (only then does a drop commit or a cancel revert).
 * Callers remember it without keys: a drag that reorders changes the row's
 * source list, and a holder keyed on that list would reset the drag mid-gesture.
 */
internal class ReorderDragState<K> {
    var draggingKey by mutableStateOf<K?>(null)
        private set
    var dragDelta by mutableFloatStateOf(0f)
        private set
    private var travelled by mutableStateOf(false)

    fun start(key: K) {
        draggingKey = key
        dragDelta = 0f
        travelled = false
    }

    /**
     * Add one frame's along-axis [delta] and swap the [key] item through [order]
     * for every half slot ([stepPx]) it crosses ([reorderByDrag]).
     */
    fun <T> dragBy(
        key: K,
        delta: Float,
        touchSlop: Float,
        order: SnapshotStateList<T>,
        keyOf: (T) -> K,
        stepPx: Float,
    ) {
        dragDelta += delta
        if (abs(dragDelta) > touchSlop) travelled = true
        val index = order.indexOfFirst { keyOf(it) == key }
        val (reordered, residual) = reorderByDrag(order.toList(), index, dragDelta, stepPx)
        if (reordered.size == order.size && reordered != order.toList()) {
            order.clear()
            order.addAll(reordered)
        }
        dragDelta = residual
    }

    /** Commit [order]'s keys through [onCommit] if the drag travelled, then drop the held item. */
    fun <T> end(
        order: List<T>,
        keyOf: (T) -> K,
        onCommit: (List<K>) -> Unit,
    ) {
        if (travelled) onCommit(order.map(keyOf))
        draggingKey = null
        dragDelta = 0f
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
        dragDelta = 0f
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

/**
 * Reorder the row of [inputs] by an immediate press-drag on the tile of [key]: the tile's item swaps as it crosses
 * neighbours along the [vertical] or horizontal axis, the row's commit callback receives the new key order on lift,
 * and a cancelled drag restores the row's revert list. [key], [stepPx] and [vertical] are the detector's restart keys.
 * The detector reads [inputs] at each event rather than capturing them at launch, so a drop that re-seeds the row
 * neither restarts the detector nor leaves the next drag of the same tile working on the old list.
 */
internal fun <T, K> Modifier.reorderDrag(
    state: ReorderDragState<K>,
    key: K,
    inputs: State<ReorderInputs<T, K>>,
    stepPx: Float,
    vertical: Boolean,
): Modifier =
    pointerInput(key, stepPx, vertical) {
        detectDragGestures(
            onDragStart = { state.start(key) },
            onDrag = { change, amount ->
                change.consume()
                inputs.value.let { row ->
                    state.dragBy(
                        key = key,
                        delta = if (vertical) amount.y else amount.x,
                        touchSlop = viewConfiguration.touchSlop,
                        order = row.order,
                        keyOf = row.keyOf,
                        stepPx = stepPx,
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
 * [R.string.edit_done]).
 */
@Composable
internal fun EditDoneButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.edit_done),
) = EditChip(
    icon = Lucide.Check,
    label = label,
    container = MaterialTheme.colorScheme.secondaryContainer,
    content = MaterialTheme.colorScheme.onSecondaryContainer,
    onClick = onClick,
    modifier = modifier,
)

/**
 * An edit-mode action chip: icon + label on a tinted rounded container, sized
 * to the automotive touch floor. [EditDoneButton] and the dashboard dock's
 * edit toolbar (Reset, Done) are its instances, so every edit-mode control
 * shares one recipe.
 */
@Composable
internal fun EditChip(
    icon: ImageVector,
    label: String,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = Row(
    modifier =
        modifier
            .defaultMinSize(minHeight = FemtoDimens.MinTouchTarget)
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    FemtoIcon(imageVector = icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
    Text(text = label, style = MaterialTheme.typography.cardCta(), color = content)
}
