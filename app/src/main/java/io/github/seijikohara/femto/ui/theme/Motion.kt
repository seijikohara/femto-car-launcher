package io.github.seijikohara.femto.ui.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.seijikohara.femto.data.display.MotionTier

/**
 * One home for dashboard motion so every surface animates identically and the
 * user's MotionTier applies everywhere, Material components included (through
 * [scheme]). STANDARD = fade + subtle scale; REDUCED = fade, no scale; OFF =
 * instant. The maximize panels time their transitions from the theme's motion
 * scheme; the content cross-fades keep their own tween durations.
 */
internal object Motion {
    private const val STANDARD_IN_MS = 220
    private const val REDUCED_MS = 120
    private const val ENTER_SCALE = 0.92f

    // Held as vals so [tier] can recognise a scheme by identity: the two Material
    // schemes are not guaranteed to be singletons across releases.
    private val ExpressiveScheme = MotionScheme.expressive()
    private val StandardScheme = MotionScheme.standard()

    /**
     * Return the Material motion scheme [FemtoTheme] installs for [tier], so the
     * Material components follow the same setting as the dashboard. REDUCED takes
     * the standard scheme because the expressive springs overshoot and settle
     * noticeably slower, which is what REDUCED exists to avoid on a 30 Hz
     * head-unit panel; OFF takes a scheme that never animates.
     */
    fun scheme(tier: MotionTier): MotionScheme =
        when (tier) {
            MotionTier.STANDARD -> ExpressiveScheme
            MotionTier.REDUCED -> StandardScheme
            MotionTier.OFF -> NoMotionScheme
        }

    /**
     * Return the tier whose [scheme] [FemtoTheme] installed, the inverse of [scheme].
     * Lets a shared component follow the user's setting from `MaterialTheme.motionScheme`
     * instead of a parameter threaded through every screen. Outside [FemtoTheme] a plain
     * `MaterialTheme` carries Material's own default, the standard scheme, which reads as
     * REDUCED; a scheme this object never handed out reads as STANDARD, the default tier.
     */
    fun tier(scheme: MotionScheme): MotionTier =
        when {
            scheme === StandardScheme -> MotionTier.REDUCED
            scheme === NoMotionScheme -> MotionTier.OFF
            else -> MotionTier.STANDARD
        }

    /**
     * Return the maximize-panel enter transition for [tier], timed by [scheme]
     * (the theme's `MaterialTheme.motionScheme`). The scale rides the spatial
     * spec so the panel grows into place with the scheme's spring. OFF ignores
     * [scheme] and snaps, so the no-motion guarantee never depends on the caller
     * passing the matching scheme.
     */
    fun panelEnter(
        tier: MotionTier,
        scheme: MotionScheme,
    ): EnterTransition =
        when (tier) {
            MotionTier.STANDARD -> fadeIn(scheme.defaultEffectsSpec()) +
                scaleIn(scheme.defaultSpatialSpec(), initialScale = ENTER_SCALE)

            MotionTier.REDUCED -> fadeIn(scheme.defaultEffectsSpec())

            MotionTier.OFF -> fadeIn(snap())
        }

    /**
     * Return the maximize-panel exit transition for [tier], timed by [scheme].
     * Both the fade and the scale ride the effects spec: the expressive spatial
     * spring overshoots, and a closing panel that bounces past its target scale
     * reads as a glitch rather than a dismissal.
     */
    fun panelExit(
        tier: MotionTier,
        scheme: MotionScheme,
    ): ExitTransition =
        when (tier) {
            MotionTier.STANDARD -> fadeOut(scheme.defaultEffectsSpec()) +
                scaleOut(scheme.defaultEffectsSpec(), targetScale = ENTER_SCALE)

            MotionTier.REDUCED -> fadeOut(scheme.defaultEffectsSpec())

            MotionTier.OFF -> fadeOut(snap())
        }

    /**
     * Show [content] while [visible], and fade it in and out as [visible] turns: the one way anything on the dashboard
     * comes and goes, timed like the maximize panels ([panelEnter], [panelExit]). [tier] defaults to the user's
     * setting as the theme carries it, so a call site needs no tier threaded down to it.
     *
     * Nothing animates on first composition: an element that is [visible] when it is first composed is simply there,
     * which keeps every settled frame, and so every screenshot, as it was without the wrapper.
     *
     * [modifier] goes on the animated node, so it must give that node the element's own bounds (its alignment,
     * padding and size): the STANDARD tier's scale grows from the node's centre. A leaving element whose state empties
     * in the same frame its exit starts draws what [rememberLastNonNull] kept.
     *
     * [fadeOnly] drops the STANDARD tier's scale and keeps its fade, so the element only fades at every tier that
     * animates: for a part of a card, as the speed readout's parts are (the route rows in `SpeedOverlay` say why). No
     * tier animates a size: an arriving element takes its room at once and a leaving one keeps it until it has faded.
     */
    @Composable
    fun Presence(
        visible: Boolean,
        modifier: Modifier = Modifier,
        tier: MotionTier = Motion.tier(MaterialTheme.motionScheme),
        fadeOnly: Boolean = false,
        content: @Composable AnimatedVisibilityScope.() -> Unit,
    ) = (if (fadeOnly && tier == MotionTier.STANDARD) MotionTier.REDUCED else tier).let { shownTier ->
        AnimatedVisibility(
            visible = visible,
            modifier = modifier,
            enter = panelEnter(shownTier, MaterialTheme.motionScheme),
            exit = panelExit(shownTier, MaterialTheme.motionScheme),
            content = content,
        )
    }

    /**
     * Show [content] while [value] is non-null, through [Presence], and pass it the value to draw: the live value while
     * it shows, and while it leaves the last non-null one ([rememberLastNonNull]), so an element whose state empties in
     * the frame its exit starts never draws empty on its way out. The form for every dashboard element drawn from a
     * value; an element whose content must follow a live value through its exit (a maximize panel) pairs
     * [rememberLastNonNull] with [Presence] itself.
     *
     * [placement] gives the animated node the element's own bounds from the kept value, after [modifier]; its
     * `leaving` is true from the frame [value] empties, for a part that must change as the element goes (a report to
     * the route overview that a leaving element must not make). [Presence] is composed from the first composition on,
     * before [value] has ever been non-null too: composed only once a value exists, it would start visible, which
     * [Presence] shows without an enter, and the element would appear at once instead of fading in.
     */
    @Composable
    fun <T : Any> PresenceOf(
        value: T?,
        modifier: Modifier = Modifier,
        placement: (kept: T, leaving: Boolean) -> Modifier = { _, _ -> Modifier },
        tier: MotionTier = Motion.tier(MaterialTheme.motionScheme),
        fadeOnly: Boolean = false,
        content: @Composable AnimatedVisibilityScope.(kept: T) -> Unit,
    ) = rememberLastNonNull(value).let { kept ->
        Presence(
            visible = value != null,
            modifier = modifier.then(kept?.let { placement(it, value == null) } ?: Modifier),
            tier = tier,
            fadeOnly = fadeOnly,
        ) {
            kept?.let { content(it) }
        }
    }

    /**
     * Return [value], or while it is null the last non-null value it had, and null until it has had one: what an
     * element that [Presence] fades out draws, as its state empties in the same frame its exit starts. The value is
     * kept during composition rather than in an effect, so the frame that changes [value] already returns the new one.
     */
    @Composable
    fun <T : Any> rememberLastNonNull(value: T?): T? =
        remember { LastNonNull<T>() }.let { last ->
            value?.let { last.value = it }
            last.value
        }

    /**
     * Tier-aware fade spec for a discrete content swap — every card-level
     * dissolve (album art, track metadata, a weather/calendar refresh).
     * STANDARD/REDUCED fade over their duration; OFF snaps instantly, so a
     * MotionTier.OFF user never sees any of these dissolve. [targetState] at
     * the call site must be a discrete identity
     * (a track key, a fetch timestamp, a snapshot) — never a per-frame value
     * (a progress fraction, a clock tick) — or the fade thrashes every frame
     * instead of firing once per real content change.
     */
    private fun contentFadeSpec(tier: MotionTier): FiniteAnimationSpec<Float> =
        when (tier) {
            MotionTier.STANDARD -> tween(STANDARD_IN_MS)
            MotionTier.REDUCED -> tween(REDUCED_MS)
            MotionTier.OFF -> snap()
        }

    /**
     * Thin [CrossDissolve] wrapper that always routes through
     * [contentFadeSpec], so every content-swap fade in the dashboard honors
     * [tier] the same way instead of each call site re-deriving (or
     * forgetting) the tier-aware spec. It dissolves through [CrossDissolve]
     * rather than the stock `Crossfade`, whose two-layer alpha dips combined
     * coverage mid-transition and let the live map bleed through the glass as
     * a visible flick. [tier] defaults to the user's setting as the theme
     * carries it, as [Presence]'s does.
     *
     * [contentKey] dissolves on a key derived from [targetState] rather than on the state itself, for content whose
     * kind should dissolve while its data changes in place (a card between its empty and its playing state, the
     * playing state's own track changes left to its inner dissolves): the layer showing receives every new state of its
     * key, and a leaving layer draws the last state its key had. The key, not the state, must then be the discrete
     * identity the [contentFadeSpec] contract asks for.
     *
     * A dissolve must not be keyed so that a scrolling region it wraps is recreated when the region's data refreshes:
     * every new key composes a new layer, and the region's scroll position does not carry over to it. Keyed on the kind
     * of content (a card's kind of state), the layer holding the region lives across refreshes and the region keeps its
     * position; a dissolve keyed on the data itself (a head that fades on a refresh) stops above the region instead.
     *
     * [propagateMinConstraints] hands the caller's minimum size on to the content (see [CrossDissolve]): the info
     * cards pass it, so a card the dashboard sizes to its neighbour's height fills that height in every state.
     */
    @Composable
    fun <T> ContentCrossfade(
        targetState: T,
        label: String,
        modifier: Modifier = Modifier,
        tier: MotionTier = Motion.tier(MaterialTheme.motionScheme),
        contentAlignment: Alignment = Alignment.TopStart,
        contentKey: (T) -> Any? = { it },
        propagateMinConstraints: Boolean = false,
        content: @Composable (T) -> Unit,
    ) = CrossDissolve(
        targetState = targetState,
        animationSpec = contentFadeSpec(tier),
        label = label,
        modifier = modifier,
        contentAlignment = contentAlignment,
        contentKey = contentKey,
        propagateMinConstraints = propagateMinConstraints,
        content = content,
    )
}

// The holder behind Motion.rememberLastNonNull. Not snapshot state: it is written while composing, and only the
// composition that writes it reads it, so no other scope needs to observe the write.
private class LastNonNull<T : Any> {
    var value: T? = null
}

/**
 * The MotionTier.OFF scheme: every spec snaps, so Material components that read
 * the theme's motion scheme jump straight to their end state. Neither built-in
 * scheme can express "no motion" — both are springs.
 */
private object NoMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}
