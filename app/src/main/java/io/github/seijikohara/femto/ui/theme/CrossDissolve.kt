package io.github.seijikohara.femto.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize

/**
 * Cross-dissolve between discrete content states without the mid-transition
 * opacity dip of the stock `Crossfade`.
 *
 * `Crossfade` composites the outgoing and incoming layers as two independent
 * source-over passes, so at the midpoint (both at alpha 0.5) combined coverage
 * drops to `1 − 0.5 × 0.5 = 0.75` — the backdrop bleeds through even where the
 * content is opaque in BOTH frames. On this launcher every fading surface sits
 * on translucent glass over the live map, so that dip reads as a visible flick.
 *
 * This primitive instead dissolves additively in premultiplied alpha: while
 * states mix, the container rasterizes to an offscreen buffer
 * ([CompositingStrategy.Offscreen], which confines the blend to this content)
 * and every child draws with [BlendMode.Plus]. The first child adds into an
 * empty (transparent) buffer, where Plus equals source-over, so one uniform
 * rule covers every child. Because all children share one [animationSpec] and
 * retarget on the same frame, their alphas always sum to exactly 1 — total
 * coverage is conserved through any interruption chain, shared-opaque pixels
 * stay fully opaque for every t (color simply lerps old → new), and unchanged
 * antialiased edges are preserved exactly. When settled, the single remaining
 * child falls back to plain source-over with no offscreen pass, so the resting
 * frame is pixel-identical to composing [content] directly (screenshot goldens
 * are unaffected).
 *
 * State bookkeeping mirrors `androidx.compose.animation.Crossfade`: keep every
 * key whose layer is still fading, prune to the target's once the transition
 * settles. The layers and the transition key on [contentKey] of each state,
 * the state itself by default, so a new state under the key already showing
 * starts no dissolve: that layer recomposes with the new state in place, as
 * `Crossfade`'s `contentKey` replaces it, while a leaving layer keeps the last
 * state its key had. A new key composes a new layer, so state remembered
 * inside the old one (a scroll position) does not carry over; which keys a
 * scrolling region tolerates is [Motion.ContentCrossfade]'s contract.
 *
 * While states mix, the layers may differ in height; [contentAlignment] places
 * each in the container as its content aligns itself, so content a layer
 * centres vertically stays at one height in both layers instead of the shorter
 * layer riding at the top.
 *
 * [propagateMinConstraints] hands the incoming minimum size on to every layer's
 * content, as `Box` does with the same flag: content that sizes itself from its
 * constraints (a card that fills a height its caller fixed, a hint that centres
 * in it) then sees the minimum its caller set, which the layers drop otherwise.
 *
 * A leaving layer takes no pointer input: it consumes every tap within its
 * bounds, and every tap on a control of its own whose target overhangs them, so
 * a tap where the arriving layer has no control does nothing rather than act on
 * the content that is going. A layer that arrives with a new key is
 * composed after the others, so it lies above them and its own controls take
 * taps through the dissolve. A key that comes back while its old layer is still
 * fading keeps that layer's place: where a leaving layer lies above it, a tap is
 * swallowed until the dissolve ends.
 *
 * [Motion.ContentCrossfade] is the only intended entry point; call sites keep
 * routing through it for the tier-aware spec.
 */
@Composable
internal fun <T> CrossDissolve(
    targetState: T,
    animationSpec: FiniteAnimationSpec<Float>,
    label: String,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    contentKey: (T) -> Any? = { it },
    propagateMinConstraints: Boolean = false,
    content: @Composable (T) -> Unit,
) {
    val targetKey = contentKey(targetState)
    val transition = updateTransition(targetKey, label)
    val currentlyVisible = remember { mutableStateListOf(targetKey) }
    // The last state each composed key had. Not snapshot state: it is written
    // while composing, and only this composition reads it, in the same pass.
    val lastStates = remember { mutableMapOf<Any?, T>() }
    lastStates[targetKey] = targetState
    if (targetKey !in currentlyVisible) {
        currentlyVisible.add(targetKey)
    }
    if (transition.currentState == transition.targetState &&
        (currentlyVisible.size > 1 || currentlyVisible.firstOrNull() != transition.targetState)
    ) {
        currentlyVisible.removeAll { it != transition.targetState }
        lastStates.keys.retainAll { it == transition.targetState }
    }
    Box(
        modifier.graphicsLayer {
            // Offscreen only while mixing: it exists to keep Plus inside this
            // content; a settled single layer composites directly, avoiding the
            // buffer round-trip on every quiet frame.
            compositingStrategy =
                if (currentlyVisible.size > 1) CompositingStrategy.Offscreen else CompositingStrategy.Auto
        },
        contentAlignment = contentAlignment,
        propagateMinConstraints = propagateMinConstraints,
    ) {
        for (layerKey in currentlyVisible) {
            key(layerKey) {
                val alpha by transition.animateFloat(
                    transitionSpec = { animationSpec },
                    label = "alpha",
                ) { if (it == layerKey) 1f else 0f }
                Box(
                    Modifier
                        .then(if (layerKey == targetKey) Modifier else Modifier.consumePointerInput())
                        .graphicsLayer {
                            this.alpha = alpha
                            // Plus only while mixing — a settled child must composite
                            // source-over, or it would add into the live backdrop.
                            blendMode = if (currentlyVisible.size > 1) BlendMode.Plus else BlendMode.SrcOver
                        },
                    propagateMinConstraints = propagateMinConstraints,
                ) {
                    content(lastStates.getValue(layerKey))
                }
            }
        }
    }
}

// A leaving layer's guard: it consumes every pointer change in the initial pass,
// before the layer's own controls see it, so a tap on content that is going does
// nothing rather than act on it. That holds beyond the layer's bounds too: a
// control's tap target may overhang the layer that holds it (the speed readout's
// row buttons), and the guard takes those taps as well. Semantics stay, so the
// layer is still found by tests and read by accessibility services until it is
// pruned. Of the elements [Motion.Presence] fades out, only the speed readout's
// route group takes the same guard, so its clear button cannot clear again; the
// others' controls still act on a tap until their exit ends.
internal fun Modifier.consumePointerInput(): Modifier = this then ConsumePointerInputElement

private data object ConsumePointerInputElement : ModifierNodeElement<ConsumePointerInputNode>() {
    override fun create() = ConsumePointerInputNode()

    override fun update(node: ConsumePointerInputNode) = Unit

    override fun InspectorInfo.inspectableProperties() {
        name = "consumePointerInput"
    }
}

// A node of its own rather than `Modifier.pointerInput`: hit testing leaves an
// ancestor out of a tap that lands on a child beyond the ancestor's bounds unless
// the ancestor's node answers [interceptOutOfBoundsChildEvents] with true, and
// the node behind `pointerInput` always answers false, whatever its block sets
// on the scope's property of the same name (Compose UI 1.13.0).
private class ConsumePointerInputNode :
    Modifier.Node(),
    PointerInputModifierNode {
    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        if (pass == PointerEventPass.Initial) pointerEvent.changes.forEach { it.consume() }
    }

    override fun onCancelPointerInput() = Unit

    override fun interceptOutOfBoundsChildEvents() = true
}
