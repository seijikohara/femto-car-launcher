package io.github.seijikohara.femto.ui.theme

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.takeOrElse
import kotlin.math.floor

/**
 * Fit-to-width glance text — the SSOT for a single-line label that must stay
 * readable as its content length changes across locales and screen widths (the
 * weekday name, a track title, a metric value). The font shrinks within
 * `[minFontSize] .. style.fontSize` to fit [maxLines] in the available width,
 * then ellipsizes if even [minFontSize] overflows — so the automotive minimum is
 * never breached silently by auto-shrinking past it.
 *
 * Wraps the stable foundation auto-size path (`BasicText` +
 * `TextAutoSize.StepBased`, Stable in the pinned Compose foundation — verified
 * via javap; the material3 `Text(autoSize = …)` overload ships from an alpha
 * artifact). `BasicText` is theme-unaware, so this is the one place that injects
 * the Material content colour and a [Type.kt] style; callers pass a named
 * `Typography` extension / M3 role and never construct a `TextStyle` or touch
 * `BasicText` directly (see `.claude/rules/design-system.md`).
 *
 * The font only ever shrinks from the style's design size — `maxFontSize` is
 * pinned to `style.fontSize`, so auto-size is a fit-to-width safety valve, not a
 * free resizer that would break the Bold-Minimal scale.
 */
@Composable
internal fun FitText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    minFontSize: TextUnit = FemtoDimens.MinBodyTextSize,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    textAlign: TextAlign? = null,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val resolved = color.takeOrElse { LocalContentColor.current }
    BasicText(
        text = text,
        modifier = modifier,
        style = style.aligned(textAlign),
        color = { resolved },
        onTextLayout = onTextLayout,
        overflow = overflow,
        maxLines = maxLines,
        autoSize = autoSizeWithin(style, minFontSize),
    )
}

/**
 * [FitText] over a styled string, for a value that carries its own inline spans —
 * a measured value with its trailing unit, say. Spans must express size
 * relatively (`em`) or not at all: auto-size scales the *base* style, so a span
 * pinning an absolute `sp` would keep its size while the rest of the line shrank
 * around it.
 *
 * The pair-in-one-string shape is the point. A value and its unit laid out as two
 * siblings in a `Row` are measured in order, so the value takes the width it wants
 * and the unit is clipped out of whatever is left — which silently rendered "mm"
 * as "m". One string shrinks the whole reading together instead.
 */
@Composable
internal fun FitText(
    text: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    minFontSize: TextUnit = FemtoDimens.MinBodyTextSize,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    textAlign: TextAlign? = null,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val resolved = color.takeOrElse { LocalContentColor.current }
    BasicText(
        text = text,
        modifier = modifier,
        style = style.aligned(textAlign),
        color = { resolved },
        onTextLayout = onTextLayout,
        overflow = overflow,
        maxLines = maxLines,
        autoSize = autoSizeWithin(style, minFontSize),
    )
}

private fun TextStyle.aligned(textAlign: TextAlign?): TextStyle =
    if (textAlign != null) copy(textAlign = textAlign) else this

/**
 * Return [style] at the one size at which every label of [texts] fits a single
 * line of [maxWidthPx]: the largest [FitText] step within
 * `[minFontSize] .. style.fontSize`, or [minFontSize] when even the floor is too
 * wide.
 *
 * Use this for sibling labels that sit side by side in equal slots, such as the
 * weather card's forecast hours. Each [FitText] sizes its own text alone, so a
 * wider label settles a step smaller than its neighbours, and the tiles read at
 * mixed sizes. Sizing the whole set here gives every label the size of the widest
 * one.
 *
 * Render each label with [FitText] given the result as its style and the
 * result's own `fontSize` as `minFontSize`. Auto-size steps in pixels and can
 * land one step below a size handed to it as the maximum (8.75 sp renders as
 * 8.5 sp at a density of 1.2), which would pull the labels off the shared size
 * unevenly; with the floor equal to the size, it renders exactly that size. A
 * label still too wide there ellipsizes, as it would alone.
 */
@Composable
internal fun rememberSharedFitStyle(
    texts: List<String>,
    style: TextStyle,
    maxWidthPx: Int,
    minFontSize: TextUnit = FemtoDimens.MinBodyTextSize,
): TextStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(texts, style, maxWidthPx, minFontSize, measurer, density) {
        fun widthAt(
            text: String,
            fontSize: TextUnit,
        ) = measurer.singleLineWidth(text, style, fontSize, density)
        val ceiling = style.fontSize.takeOrElse { minFontSize }
        // Each label is measured once: the sort key is computed per comparison
        // otherwise, which costs a text layout each time. Widest first, so the
        // check at each step usually stops at its first label.
        val widestFirst =
            texts
                .distinct()
                .map { it to widthAt(it, ceiling) }
                .sortedByDescending { (_, width) -> width }
                .map { (text, _) -> text }
        // The steps of StepBased: whole steps up from the floor, never past the ceiling.
        val steps = floor((ceiling.value - minFontSize.value) / FitStep.value).toInt().coerceAtLeast(0)
        val fitted =
            (steps downTo 0)
                .map { (minFontSize.value + it * FitStep.value).sp }
                .firstOrNull { size -> widestFirst.all { widthAt(it, size) <= maxWidthPx } }
                ?: minFontSize
        style.copy(fontSize = fitted)
    }
}

/**
 * Return the first of [texts] that fits one line of [maxWidthPx] at [minFontSize], or the last one when none does, so
 * a caller lists its forms longest first and ends on the one that must always show.
 *
 * A form counts as fitting at the floor, not at the style's design size, because [FitText] shrinks a form down to that
 * floor before it ellipsizes: a longer form that fits once shrunk is preferred over a shorter one at full size. Render
 * the result with [FitText] given the same style and floor.
 *
 * Use this for a label with shorter spellings, such as a month and year that gives way to an abbreviation in a narrow
 * column. Measure once per width, as [rememberSharedFitStyle] does, so a recomposition does not lay the text out again.
 */
@Composable
internal fun rememberFirstFittingText(
    texts: List<String>,
    style: TextStyle,
    maxWidthPx: Int,
    minFontSize: TextUnit = FemtoDimens.MinBodyTextSize,
): String {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(texts, style, maxWidthPx, minFontSize, measurer, density) {
        firstThatFits(texts) { text -> measurer.singleLineWidth(text, style, minFontSize, density) <= maxWidthPx }
    }
}

/** Return the first of [candidates] for which [fits] holds, or the last one when none does. */
internal fun <T> firstThatFits(
    candidates: List<T>,
    fits: (T) -> Boolean,
): T = candidates.firstOrNull(fits) ?: candidates.last()

// One line, no wrap: the width a label needs at [fontSize], as FitText's auto-size would lay it out.
private fun TextMeasurer.singleLineWidth(
    text: String,
    style: TextStyle,
    fontSize: TextUnit,
    density: Density,
): Int = measure(text, style.copy(fontSize = fontSize), softWrap = false, maxLines = 1, density = density).size.width

// The auto-size step: the StepBased default, named so the shared sizing above
// lands on the same sizes as FitText's own.
internal val FitStep = 0.25.sp

// The style's own size is the ceiling; fall back to the floor when a caller
// passes a size-less style so StepBased always gets max >= min.
private fun autoSizeWithin(
    style: TextStyle,
    minFontSize: TextUnit,
): TextAutoSize =
    TextAutoSize.StepBased(
        minFontSize = minFontSize,
        maxFontSize = style.fontSize.takeOrElse {
            minFontSize
        },
        stepSize = FitStep,
    )
