package io.github.seijikohara.femto.ui.theme

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * The two directly-carried Bold Minimal weight tiers — [normal] (body / label /
 * caption) and [strong] (title / headline / display) — resolved from the user's
 * weight-step setting. [Default] is the design baseline (Normal 400 / SemiBold
 * 600); each step shifts both by 100, clamped to the valid [100, 900] FontWeight
 * range so an extreme step saturates rather than wraps. The airy hero tier the
 * large numerals use is derived from [normal] (200 below it), not stored here, so
 * it tracks the same setting; see [lightWeight].
 */
internal data class FemtoWeights(
    val normal: FontWeight,
    val strong: FontWeight,
) {
    companion object {
        val Default = FemtoWeights(FontWeight.Normal, FontWeight.SemiBold)

        fun of(step: Int): FemtoWeights {
            val delta = step * 100

            fun tier(base: Int) = FontWeight((base + delta).coerceIn(100, 900))
            return FemtoWeights(normal = tier(400), strong = tier(600))
        }
    }
}

/**
 * Bold Minimal typography on top of M3 roles. Every role's size comes from the
 * rem-style modular scale rooted at [FemtoDimens.BaseTextSize] (16sp). Every
 * weight collapses to one of the three [weights] tiers — the normal tier for
 * body / label / caption, the strong tier for title / headline / display, and
 * the light hero tier, used only by the large-numeral extensions ([bigNumber]
 * and the clock [heroNumeral]), never by a role here. [weights] carries the normal
 * and strong tiers and defaults to [FemtoWeights.Default] (Normal 400 / SemiBold
 * 600); the light hero tier derives from the normal tier (see [lightWeight]), and
 * the user's weight-step setting shifts all three.
 *
 * The copies set fontFamily / fontWeight / fontSize and apply [letterSpacingEm]
 * as every role's tracking — 0 (the default) keeps Bold Minimal untracked,
 * overriding the M3 per-role tracking, while a non-zero user setting tracks
 * every role. lineHeight stays at the M3 default each role inherits, so
 * re-basing the scale never disturbs a role's vertical rhythm. See
 * `.claude/rules/design-system.md`.
 *
 * [family] is the resolved font family — the system default, or the user's
 * downloaded Google Fonts pair (Latin + CJK fallback). See [buildFontFamily].
 *
 * The 15 emphasized roles derive from the built base roles; see [withEmphasized].
 */
internal fun femtoTypography(
    family: FontFamily,
    weights: FemtoWeights = FemtoWeights.Default,
    letterSpacingEm: Float = 0f,
): Typography =
    Typography().run {
        val tracking = letterSpacingEm.em
        copy(
            displayLarge = displayLarge.copy(
                fontFamily = family,
                fontWeight = weights.strong,
                fontSize = FemtoDimens.Text8Xl,
                letterSpacing = tracking,
            ),
            displayMedium = displayMedium.copy(
                fontFamily = family,
                fontWeight = weights.strong,
                fontSize = FemtoDimens.Text7Xl,
                letterSpacing = tracking,
            ),
            displaySmall = displaySmall.copy(
                fontFamily = family,
                fontWeight = weights.strong,
                fontSize = FemtoDimens.Text6Xl,
                letterSpacing = tracking,
            ),
            headlineLarge = headlineLarge.copy(
                fontFamily = family,
                fontWeight = weights.strong,
                fontSize = FemtoDimens.Text4Xl,
                letterSpacing = tracking,
            ),
            headlineMedium = headlineMedium.copy(
                fontFamily = family,
                fontWeight = weights.strong,
                fontSize = FemtoDimens.Text3Xl,
                letterSpacing = tracking,
            ),
            headlineSmall = headlineSmall.copy(
                fontFamily = family,
                fontWeight = weights.strong,
                fontSize = FemtoDimens.Text2Xl,
                letterSpacing = tracking,
            ),
            titleLarge = titleLarge.copy(
                fontFamily = family,
                fontWeight = weights.strong,
                fontSize = FemtoDimens.TextXl,
                letterSpacing = tracking,
            ),
            titleMedium = titleMedium.copy(
                fontFamily = family,
                fontWeight = weights.strong,
                fontSize = FemtoDimens.TextLg,
                letterSpacing = tracking,
            ),
            titleSmall = titleSmall.copy(
                fontFamily = family,
                fontWeight = weights.strong,
                fontSize = FemtoDimens.TextMd,
                letterSpacing = tracking,
            ),
            bodyLarge = bodyLarge.copy(
                fontFamily = family,
                fontWeight = weights.normal,
                fontSize = FemtoDimens.TextLg,
                letterSpacing = tracking,
            ),
            bodyMedium = bodyMedium.copy(
                fontFamily = family,
                fontWeight = weights.normal,
                fontSize = FemtoDimens.TextMd,
                letterSpacing = tracking,
            ),
            bodySmall = bodySmall.copy(
                fontFamily = family,
                fontWeight = weights.normal,
                fontSize = FemtoDimens.TextSm,
                letterSpacing = tracking,
            ),
            labelLarge = labelLarge.copy(
                fontFamily = family,
                fontWeight = weights.normal,
                fontSize = FemtoDimens.TextMd,
                letterSpacing = tracking,
            ),
            labelMedium = labelMedium.copy(
                fontFamily = family,
                fontWeight = weights.normal,
                fontSize = FemtoDimens.TextSm,
                letterSpacing = tracking,
            ),
            labelSmall = labelSmall.copy(
                fontFamily = family,
                fontWeight = weights.normal,
                fontSize = FemtoDimens.TextSm,
                letterSpacing = tracking,
            ),
        ).withEmphasized(weights.strong)
    }

/**
 * Return this typography with every emphasized role filled from its base role
 * at the [strong] weight tier. Left unset, the emphasized roles keep the M3
 * token styles — the default font at M3 sizes — so an Expressive component
 * would drop the user's typeface and the rem scale. Emphasis is a weight change
 * only: family, size, line height and tracking stay the base role's. The
 * title / headline / display roles already run at the strong tier, so their
 * emphasized roles equal the base roles; the three-weight system has no heavier
 * tier to raise them to.
 */
private fun Typography.withEmphasized(strong: FontWeight): Typography =
    Typography(
        displayLarge = displayLarge,
        displayMedium = displayMedium,
        displaySmall = displaySmall,
        headlineLarge = headlineLarge,
        headlineMedium = headlineMedium,
        headlineSmall = headlineSmall,
        titleLarge = titleLarge,
        titleMedium = titleMedium,
        titleSmall = titleSmall,
        bodyLarge = bodyLarge,
        bodyMedium = bodyMedium,
        bodySmall = bodySmall,
        labelLarge = labelLarge,
        labelMedium = labelMedium,
        labelSmall = labelSmall,
        displayLargeEmphasized = displayLarge.copy(fontWeight = strong),
        displayMediumEmphasized = displayMedium.copy(fontWeight = strong),
        displaySmallEmphasized = displaySmall.copy(fontWeight = strong),
        headlineLargeEmphasized = headlineLarge.copy(fontWeight = strong),
        headlineMediumEmphasized = headlineMedium.copy(fontWeight = strong),
        headlineSmallEmphasized = headlineSmall.copy(fontWeight = strong),
        titleLargeEmphasized = titleLarge.copy(fontWeight = strong),
        titleMediumEmphasized = titleMedium.copy(fontWeight = strong),
        titleSmallEmphasized = titleSmall.copy(fontWeight = strong),
        bodyLargeEmphasized = bodyLarge.copy(fontWeight = strong),
        bodyMediumEmphasized = bodyMedium.copy(fontWeight = strong),
        bodySmallEmphasized = bodySmall.copy(fontWeight = strong),
        labelLargeEmphasized = labelLarge.copy(fontWeight = strong),
        labelMediumEmphasized = labelMedium.copy(fontWeight = strong),
        labelSmallEmphasized = labelSmall.copy(fontWeight = strong),
    )

// The resolved weight tiers, read back from the roles femtoTypography already
// built, so the named styles below — and the dashboard's pinned large numerals,
// which read these tiers rather than a literal FontWeight — shift with the user's
// weight setting. strong/normal mirror a role of that tier; light derives from
// normal (no M3 role uses the airy hero tier, only the large numerals).
internal val Typography.strongWeight: FontWeight get() = titleMedium.fontWeight ?: FontWeight.SemiBold
internal val Typography.normalWeight: FontWeight get() = bodyMedium.fontWeight ?: FontWeight.Normal
internal val Typography.lightWeight: FontWeight get() = FontWeight((normalWeight.weight - 200).coerceIn(100, 900))

/**
 * OpenType `tnum` feature tag. Tabular figures give every digit the same
 * advance width so changing numbers (clock, speed, temperature, day) do not
 * shift surrounding layout as their glyphs change.
 *
 * A plain `val`, not `const val`: ktlint mandates SCREAMING_SNAKE_CASE for
 * compile-time constants, and this keeps its PascalCase SSOT name across
 * callers.
 */
internal val TabularFigures = "tnum"

/**
 * Return the shared big-number display style used for the calendar big-day and
 * the weather big-temperature anchors. Derived from [Typography.displayLarge]
 * plus tabular figures so the large numeral never reflows the row beside it.
 * [weight] defaults to the resolved light tier ([lightWeight]) —
 * ExtraLight-equivalent (200) at the default weight step, and shifting with the
 * user's weight setting. That airy hero weight is what premium automotive
 * dashboards run their large numerals at (Rivian / Polestar / CarPlay), the
 * lightest of the three weight tiers; AAOS guidance likewise advises against Bold
 * at this size. The maximize panel keeps this default; the compact dashboard cards
 * use [dashboardHeroNumber]. [size] defaults to the [FemtoDimens.BigNumberFontSize]
 * anchor (the Text6Xl scale step, 56sp) and drives the same 0.92 leading ratio.
 */
internal fun Typography.bigNumber(
    size: TextUnit = FemtoDimens.BigNumberFontSize,
    weight: FontWeight = lightWeight,
): TextStyle =
    displayLarge.copy(
        fontSize = size,
        fontWeight = weight,
        lineHeight = (size.value * 0.92f).sp,
        fontFeatureSettings = TabularFigures,
    )

/**
 * Return the dashboard's shared hero numeral style — the calendar day, the weather
 * temperature and the clock overlay, which share one hero band (#320). [bigNumber]
 * at [FemtoDimens.Text4Xl] with the normal tier ([normalWeight]) for a heavier, more
 * legible glance than the panel's light default; one definition so a size change
 * moves all three together.
 */
internal fun Typography.dashboardHeroNumber(): TextStyle = bigNumber(size = FemtoDimens.Text4Xl, weight = normalWeight)

/**
 * Return the glass-overlay hero numeral style (the clock readout, the speed
 * value). [FemtoDimens.Text4Xl] (40sp) tabular digits on a fixed 40sp line;
 * callers pass the [weight] their role warrants — the ambient clock runs at
 * Normal (sharing the dashboard's unified 40sp / Normal numerals) while the
 * safety-critical speed value stays a more emphatic SemiBold.
 */
internal fun Typography.heroNumeral(weight: FontWeight = strongWeight): TextStyle =
    displayMedium.copy(
        fontSize = FemtoDimens.Text4Xl,
        fontWeight = weight,
        lineHeight = FemtoDimens.Text4Xl,
        fontFeatureSettings = TabularFigures,
    )

/**
 * Return the glance metric-value style (speed-overlay trip metrics, the calendar
 * day-gutter numeral), sized at [FemtoDimens.GlanceMetricSize] (16sp — the TextMd
 * scale step, which sits on the [FemtoDimens.MinBodyTextSize] body floor) with
 * tabular figures so ticking values keep a fixed digit advance. [lineHeight]
 * defaults to [Typography.titleSmall]'s own; a row that shares its leading with
 * a neighbour (the calendar gutter numeral beside the first event time) passes
 * that leading.
 */
internal fun Typography.glanceMetric(lineHeight: TextUnit = titleSmall.lineHeight): TextStyle =
    titleSmall.copy(
        fontSize = FemtoDimens.GlanceMetricSize,
        fontWeight = strongWeight,
        lineHeight = lineHeight,
        fontFeatureSettings = TabularFigures,
    )

/**
 * Return the style of the exit number set inside the turn card's roundabout glyph, at [size]. The number is part of
 * the drawn glyph, so the caller passes a size worked out from the glyph's own size rather than a scale step: it grows
 * and shrinks with the arrow, not with the user's text size. The strong tier with tabular figures and no font padding,
 * on a line as tall as the size, so the caller can centre the digits' ink in the ring.
 */
internal fun Typography.turnExitNumber(size: TextUnit): TextStyle =
    titleLarge.copy(
        fontSize = size,
        fontWeight = strongWeight,
        lineHeight = size,
        fontFeatureSettings = TabularFigures,
        platformStyle = NoFontPadding,
    )

/**
 * Return the shared unit-glyph style for the dashboard's measured values — the
 * worded units (km/h, mph, km, mi, m, m/s) and the hero temperature scale
 * (°C / °F). [Typography.labelSmall] held at SemiBold: 12sp, untracked, no
 * tabular figures. The caller dims it (the shared `UnitSuffix` composable) so
 * the unit reads a step below the value it trails. Supersedes the speed
 * overlay's old per-unit `sectionLabel` unit and the temperature's `unitAffix`.
 */
internal fun Typography.unitLabel(): TextStyle = labelSmall.copy(fontWeight = strongWeight)

/**
 * Return the maximize panel's hero metric-value style — the 24sp titleLarge tier
 * held at SemiBold so a panel's headline figure reads heavier than the body
 * around it (the explicit weight keeps it at the title tier regardless of
 * titleLarge's own weight). Named here rather than copied inline at the call
 * site (design rule: no ad-hoc TextStyle literals in components).
 */
internal fun Typography.panelMetric(): TextStyle = titleLarge.copy(fontWeight = strongWeight)

/**
 * Return body text relaxed to the [FemtoDimens.GlanceTextSize] glance floor for
 * dense card metadata — the calendar "no events" / event-title lines and the
 * music "nothing playing" hint, per AGENTS.md#automotive-overrides.
 */
internal fun Typography.glanceBody(): TextStyle =
    bodyMedium.copy(
        fontSize = FemtoDimens.GlanceTextSize,
        lineHeight = GlanceLineHeight,
    )

// Caption leading for the 12sp GlanceTextSize: a ~1.33 ratio keeps the dense
// metadata line readable.
private val GlanceLineHeight = 16.sp

/**
 * Return the shared [FemtoDimens.GlanceTextSize] glance-caption style for the
 * dashboard's dense numeric/metadata text: the dock status readouts, the
 * calendar event time, the weather metric value and forecast temperature, and
 * the speed overlay's address line (AGENTS.md#automotive-overrides). These
 * sites split across two M3 lineages with different line-box metrics — the
 * label lineage ([Typography.labelLarge], the default) and the body lineage
 * ([Typography.bodyMedium] / [cardMeta], the latter carrying a fixed line box
 * and zero font padding) — so [base] lets a caller keep the lineage its
 * surrounding text already uses instead of silently overriding it. [lineHeight]
 * defaults to [base]'s own
 * (untouched) since most callers are happy with their base role's natural
 * line box; a card with a tighter row passes its own. [fontFeatureSettings]
 * defaults to [TabularFigures] for a value that ticks; pass null for prose
 * (the address line has no digits to keep steady).
 */
internal fun Typography.glanceCaption(
    base: TextStyle = labelLarge,
    fontWeight: FontWeight = strongWeight,
    lineHeight: TextUnit = base.lineHeight,
    fontFeatureSettings: String? = TabularFigures,
): TextStyle =
    base.copy(
        fontSize = FemtoDimens.GlanceTextSize,
        fontWeight = fontWeight,
        lineHeight = lineHeight,
        fontFeatureSettings = fontFeatureSettings,
    )

/**
 * Return the music transport's position / duration caption style. Sized at
 * the [FemtoDimens.GlanceTextSize] glance floor — the progress-caption
 * relaxation AGENTS.md#automotive-overrides routes through that token — with
 * tabular figures so the ticking position never reflows the progress row.
 */
internal fun Typography.progressCaption(): TextStyle =
    labelMedium.copy(
        fontSize = FemtoDimens.GlanceTextSize,
        fontWeight = strongWeight,
        fontFeatureSettings = TabularFigures,
    )

/**
 * Return the dense monospace reference-text style for legal / log content shown
 * in sub-sheets (the open-source licenses body and the diagnostics log tail).
 * Relaxed to the [FemtoDimens.GlanceTextSize] glance floor per
 * AGENTS.md#automotive-overrides.
 */
internal fun Typography.monoReference(): TextStyle =
    bodySmall.copy(
        fontSize = FemtoDimens.GlanceTextSize,
        fontFamily = FontFamily.Monospace,
    )

/**
 * Return the uppercase eyebrow / section-label base derived from
 * [Typography.labelSmall], at [size] — the [FemtoDimens.TextSm] scale step, so a
 * re-based type scale moves the labels with it. Carries tabular figures so labels
 * that embed a number (e.g. the "09h" forecast hour) keep a fixed digit advance;
 * the feature is a no-op on letter-only labels. Private: callers use [eyebrow] or
 * [eyebrowTight].
 */
private fun Typography.sectionLabel(
    size: TextUnit = FemtoDimens.TextSm,
    fontWeight: FontWeight = strongWeight,
    // Defaults to the inherited labelSmall leading; a caller packing a label into a
    // fixed band passes the font size to drop the extra leading (see [eyebrowTight]).
    lineHeight: TextUnit = labelSmall.lineHeight,
): TextStyle =
    labelSmall.copy(
        fontSize = size,
        fontWeight = fontWeight,
        fontFeatureSettings = TabularFigures,
        lineHeight = lineHeight,
    )

// Uppercase section eyebrow (e.g. the music source, the calendar month, the
// dashboard's metric keys) at one shared size, so every eyebrow reads
// identically. Built on [sectionLabel] so it inherits the labelSmall + tabular
// base; [fontWeight] defaults to the strong tier.
internal fun Typography.eyebrow(fontWeight: FontWeight = strongWeight): TextStyle =
    sectionLabel(fontWeight = fontWeight)

/**
 * Return the [eyebrow] with its leading tightened to its own font size, for a
 * label packed into a fixed band — the calendar head's month, which sits under
 * the hero day numeral and must stay inside the digit band. Defined beside
 * [eyebrow] so the size / leading equality lives in one place rather than being
 * reassembled from two tokens at the call site.
 */
internal fun Typography.eyebrowTight(): TextStyle = sectionLabel(lineHeight = FemtoDimens.TextSm)

// The calendar head's weekday name: titleLarge tightened a notch for the head
// unit. Rendered through [FitText] so a long localized weekday ("Wednesday",
// "Mittwoch") shrinks to fit the narrow head column instead of truncating.
// [size] defaults to the panel's [FemtoDimens.TextLg]; the dashboard card head
// passes a smaller step so the weekday + month block fits the hero digit band
// (the height of the big day numeral) rather than overshooting it. lineHeight
// tracks the size so the box carries no extra leading.
internal fun Typography.calendarWeekday(size: TextUnit = FemtoDimens.TextLg): TextStyle =
    titleLarge.copy(
        fontSize = size,
        fontWeight = strongWeight,
        lineHeight = size,
    )

// Shared line-box policy for the styles whose rows aim at a stable height:
// centred, untrimmed, Fixed mode. NOTE measured on-device: this alone does
// NOT pin a line that renders through a FALLBACK face — Android applies
// fallback line spacing after the line-height machinery, so a CJK line still
// grows to the fallback's taller metrics. Single-line slots that must be
// script-independent additionally clamp their layout height with
// [singleLineBox]; this style keeps the primary-face behaviour consistent.
private val FixedLineBox =
    LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.None,
        mode = LineHeightStyle.Mode.Fixed,
    )
private val NoFontPadding = PlatformTextStyle(includeFontPadding = false)

/**
 * Return the dashboard-card primary line style (e.g. the now-playing track
 * title). Derived from [Typography.titleLarge] with the tighter 20sp/23sp
 * metrics the cards inherit from the retired dashboard-v2 mockup — the
 * [FemtoDimens.TextLg] scale step, one below titleLarge's own 24sp. SemiBold:
 * the title weight tier of the three-weight system, sitting a clear step over
 * the Normal 12sp [cardMeta] metadata through both weight and size. The fixed
 * line box ([FixedLineBox]) keeps the primary-face metrics stable; it does NOT
 * survive a fallback face on its own (see the [FixedLineBox] note) — a
 * single-line slot that must hold its height across Latin↔CJK track switches
 * additionally clamps with [singleLineBox].
 */
internal fun Typography.cardTitle(): TextStyle =
    titleLarge.copy(
        fontSize = FemtoDimens.TextLg,
        fontWeight = strongWeight,
        lineHeight = 23.sp,
        lineHeightStyle = FixedLineBox,
        platformStyle = NoFontPadding,
    )

/**
 * Return the dashboard-card secondary metadata line style (artist / album
 * rows): [glanceBody] — 12sp glance metadata at [FemtoDimens.GlanceTextSize], one
 * of the sanctioned card relaxations of the [FemtoDimens.MinBodyTextSize] body
 * floor (AGENTS.md#automotive-overrides) — on a fixed line box. Normal weight so
 * it sits a clear step below the SemiBold [cardTitle] above it (premium media
 * cards subordinate the artist / album through weight + dimmer colour, not just
 * size). Fixed line box as in [cardTitle], with the same caveat: height
 * stability across font fallbacks comes from the caller's [singleLineBox] clamp,
 * not from the style alone.
 */
internal fun Typography.cardMeta(): TextStyle =
    glanceBody().copy(
        fontWeight = normalWeight,
        lineHeightStyle = FixedLineBox,
        platformStyle = NoFontPadding,
    )

/**
 * Return the card call-to-action / empty-state headline style. Sized at the
 * 16sp automotive body floor ([FemtoDimens.MinBodyTextSize]) because the user
 * must be able to read it at a glance to unlock or interpret the card.
 */
internal fun Typography.cardCta(): TextStyle =
    titleMedium.copy(
        fontSize = FemtoDimens.MinBodyTextSize,
        fontWeight = strongWeight,
    )

/**
 * Return the card call-to-action hint body style. The ~4/3 leading (1.33)
 * keeps the two-line hint readable at the 16sp body floor
 * ([FemtoDimens.MinBodyTextSize]); the leading tracks the floor token so it
 * re-derives if the scale is re-based.
 */
internal fun Typography.cardCtaHint(): TextStyle =
    bodyMedium.copy(
        fontSize = FemtoDimens.MinBodyTextSize,
        lineHeight = FemtoDimens.MinBodyTextSize * 1.33f,
    )

/**
 * Return the app-tile label style: a single line with a deterministic line-box
 * height. Different scripts resolve to different faces (the CJK fallback
 * carries taller metrics than the Latin face), so an untrimmed one-line label
 * measures taller for some apps than others and breaks the drawer grid's
 * lattice. The fixed, centred, untrimmed-at-both-edges line height makes every
 * label — and therefore every tile — measure identically regardless of which
 * font renders it.
 */
internal fun Typography.tileLabel(): TextStyle =
    labelLarge.copy(
        fontSize = FemtoDimens.MinBodyTextSize,
        fontWeight = strongWeight,
        lineHeight = 26.sp,
        lineHeightStyle = FixedLineBox,
        platformStyle = NoFontPadding,
    )

/**
 * Return [Typography.bodyLarge] pinned to the [FemtoDimens.MinBodyTextSize]
 * automotive floor. bodyLarge's own resting size (20sp) already clears the
 * floor, but the app drawer's search field, row labels, and empty/error
 * states pin it down to exactly the floor rather than inheriting the larger
 * default.
 */
internal fun Typography.drawerBody(): TextStyle = bodyLarge.copy(fontSize = FemtoDimens.MinBodyTextSize)

/**
 * Return the map attribution credit's style. Legal copyright text, not
 * glance content — OSM ODbL / OpenMapTiles CC-BY require it and it is not
 * read on the move — so it is exempt from the 16sp body floor
 * (AGENTS.md#automotive-overrides) and sized at the smallest scale step,
 * [FemtoDimens.TextXs] (8sp), for this static, arm's-length legal credit.
 */
internal fun Typography.attributionCredit(): TextStyle =
    labelSmall.copy(fontSize = FemtoDimens.TextXs, lineHeight = FemtoDimens.TextXs)

/**
 * Constrain content to exactly [style]'s `lineHeight`, regardless of which font
 * face renders it. Used for a single-line
 * [androidx.compose.material3.Text] (the clock, the calendar day, the weather
 * temperature) and for a small block that must occupy the same band as one of
 * those hero numerals (the calendar head's weekday + month column).
 *
 * Why a layout clamp and not a text style: Android applies *fallback line
 * spacing* after the line-height machinery, so a line whose glyphs resolve
 * through a fallback face (e.g. CJK over a Latin primary) grows to the
 * fallback's taller metrics even under [LineHeightStyle.Mode.Fixed] —
 * measured on-device. The fixed-height slot pins the row's measured height;
 * `wrapContentHeight(unbounded)` lets the taller content measure freely and
 * centres it in the slot, and since CJK ink stays within the em box the
 * overflow is metric air, not visible clipping.
 */
@Composable
internal fun Modifier.singleLineBox(style: TextStyle): Modifier =
    height(lineBoxHeight(style))
        .wrapContentHeight(align = Alignment.CenterVertically, unbounded = true)

/**
 * Return [style]'s nominal single-line box height in dp — the conversion behind
 * [singleLineBox], shared with callers that need the same band as a plain layout
 * dimension (the weather head's condition glyph, sized to the temperature's
 * line box so it tracks the user's font-size setting).
 */
@Composable
internal fun lineBoxHeight(style: TextStyle): Dp = lineBoxHeight(style, LocalDensity.current)

/**
 * Return [style]'s nominal single-line box height in dp under [density]: the
 * conversion of the composable [lineBoxHeight], for code that measures outside
 * composition (the turn card's form sizes).
 */
internal fun lineBoxHeight(
    style: TextStyle,
    density: Density,
): Dp {
    // toDp() would throw a unitless IllegalStateException for em/unspecified;
    // fail fast with the actual contract instead.
    require(style.lineHeight.isSp) {
        "lineBoxHeight needs a style with an sp lineHeight, got ${style.lineHeight}"
    }
    return with(density) { style.lineHeight.toDp() }
}
