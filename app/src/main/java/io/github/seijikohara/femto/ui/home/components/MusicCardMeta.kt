package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Music
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.music.NowPlaying
import io.github.seijikohara.femto.data.music.trackKey
import io.github.seijikohara.femto.ui.common.expandOnClick
import io.github.seijikohara.femto.ui.locale.contentDirection
import io.github.seijikohara.femto.ui.locale.uppercaseInResourceLanguage
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.Motion
import io.github.seijikohara.femto.ui.theme.ScrollingText
import io.github.seijikohara.femto.ui.theme.cardMeta
import io.github.seijikohara.femto.ui.theme.cardTitle
import io.github.seijikohara.femto.ui.theme.eyebrow
import io.github.seijikohara.femto.ui.theme.progressCaption
import io.github.seijikohara.femto.ui.theme.singleLineBox
import kotlinx.coroutines.delay

// Grace period to keep the last album art visible while a new track's
// METADATA_KEY_ALBUM_ART is still in flight, before conceding the placeholder.
// Long enough to bridge a typical staged metadata update, short enough that a
// genuinely art-less track shows the placeholder without a noticeable lag.
private const val ART_GRACE_WINDOW_MS = 600L

@Composable
internal fun AlbumArt(
    nowPlaying: NowPlaying,
    modifier: Modifier = Modifier,
    onTap: (() -> Unit)? = null,
) {
    // Optional tap: on the dashboard card the art is the expand-to-panel
    // affordance; in the panel itself the art is inert, so no tap modifier
    // and no misleading action semantics.
    val tapModifier =
        onTap?.let { tap ->
            Modifier.expandOnClick(stringResource(R.string.music_expand_player), tap)
        } ?: Modifier
    Box(
        modifier =
            modifier
                .clip(MaterialTheme.shapes.medium)
                .then(tapModifier)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        // Media apps deliver a new track's metadata in stages: the title usually
        // lands before METADATA_KEY_ALBUM_ART. Dropping to the placeholder the
        // instant the bitmap is momentarily absent flashes the "no art" gradient on
        // every track change. Hold the last shown art across that gap and concede
        // the placeholder only once the art stays absent past a short grace window
        // (covering a track that genuinely carries none).
        //
        // The hold keys on track identity, not the ImageBitmap instance, because
        // METADATA_KEY_ALBUM_ART re-wraps a fresh bitmap on every emission — keying
        // on the instance would re-fire the dissolve on each play/pause tick.
        val trackKey = nowPlaying.trackKey
        val hasArt = nowPlaying.albumArt != null
        var shownArt by remember { mutableStateOf(nowPlaying.albumArt) }
        LaunchedEffect(trackKey, hasArt) {
            if (hasArt) {
                shownArt = nowPlaying.albumArt
            } else {
                delay(ART_GRACE_WINDOW_MS)
                shownArt = null
            }
        }
        // The dissolve targets the held art, so it fires only on a real artwork
        // change (track switch, or art conceded after the grace window) — never on
        // the per-emission re-wrap or a transient gap mid-track-change.
        Motion.ContentCrossfade(targetState = shownArt, label = "albumArt") { art ->
            if (art != null) {
                Image(
                    bitmap = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                AlbumArtPlaceholder(modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * Draw the tile that stands in for album art: the accent gradient with a music note. The Playing card shows it for a
 * track without art, and the last played card shows it in the art slot, since no artwork is kept for that track.
 */
@Composable
internal fun AlbumArtPlaceholder(modifier: Modifier = Modifier) =
    Box(
        modifier =
            modifier.background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary,
                        MaterialTheme.colorScheme.tertiary,
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        FemtoIcon(
            imageVector = Lucide.Music,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(48.dp),
        )
    }

// Slot indices into MusicMetaAndProgress's Layout children — see the fit
// algorithm in musicMetaSlotsThatFit.
internal const val EYEBROW_SLOT = 0
internal const val TITLE_SLOT = 1
internal const val ARTIST_SLOT = 2
internal const val ALBUM_SLOT = 3
internal const val PROGRESS_SLOT = 4

// Gap between the source eyebrow / title / artist / album lines — a little air
// between the lines so the metadata block reads cleanly rather than cramped.
private val MetaLineGap: Dp = 4.dp

// The source icon's size, and the height of the slot its fallback glyph is centred in,
// so the eyebrow row does not change height with whether the icon resolved.
private val SourceIconSize: Dp = 14.dp
private val SourceGlyphSize: Dp = 12.dp

// A slot measured at its real size but drawn blank and cleared from
// semantics, so the space reads as empty to the eye and to accessibility
// alike (no em dash, no 0:00).
private val BlankSlot = Modifier.clearAndSetSemantics {}.drawWithContent {}

/**
 * Title, artist, album, source eyebrow, and the playback progress row, laid
 * out to fit whatever height the music card's row allocates. The title and
 * the progress row are mandatory; the artist, source eyebrow, and album lines
 * stay only as far as the height allows, by the rule in
 * [musicMetaSlotsThatFit].
 *
 * With [captionInsteadOfProgress] set, the block keeps the same slots and
 * heights but shows that caption where the progress row would be and leaves
 * the album line blank: the last played card's layout, which matches the
 * Playing card's line for line.
 *
 * This replaces a fixed-height [Column] (`Arrangement.spacedBy(_, CenterVertically)`
 * over lines clamped to their nominal `lineHeight`): squeezed by an ancestor
 * shorter than the block's natural content — the LARGE display-scale, smallest
 * head-unit combination — that fixed height still let each line's *unbounded*
 * text render at full size while its *box* shrank, so neighbouring lines'
 * glyphs spilled into each other instead of one of them stepping aside. This
 * layout measures every line at its natural (unbounded) height first, then
 * greedily keeps only what actually fits — never a squeeze, never an overlap.
 *
 * The block always reports the *natural* height of whatever it kept — even
 * when the incoming constraints are bounded — rather than stretching to fill
 * a taller allocation. The caller ([MusicCardLayout]) pins its row to the row's
 * min intrinsic height — which this natural height alone defines, the album
 * art sitting out the vote — and sizes the art to match, while the card wraps
 * its content; a block that stretched to a taller bound would both reopen the
 * dead band the content-wrapping card removes and drag the art along with it.
 */
@Composable
internal fun MusicMetaAndProgress(
    source: String,
    sourceIcon: ImageBitmap?,
    title: String,
    artist: String?,
    album: String?,
    timeline: PlaybackTimeline,
    modifier: Modifier = Modifier,
    showAlbum: Boolean = true,
    // When non-null, the source eyebrow row becomes a tap-to-expand affordance —
    // the card's entry to the full-screen player, kept reachable even when the
    // album art (the other expand affordance) is hidden. The calendar / weather
    // cards apply the same tap-to-expand idiom to their whole card instead of a
    // single row, since (unlike this one) they have no other clickable children.
    onExpand: (() -> Unit)? = null,
    // Scroll long title / artist / album lines to their full length while the
    // vehicle is stationary; static ellipsis while moving. See [MetaLine].
    stationary: Boolean = false,
    // When non-null, a one-line caption takes the progress row's place: the
    // row's space holds the caption, left-aligned and vertically centred, and
    // the album line keeps its space blank. The last played card passes "Last
    // played": it has no album or progress to show, and holding their space
    // puts its eyebrow, title and artist where the Playing card has them, with
    // the same line dropping on a short card.
    captionInsteadOfProgress: String? = null,
) {
    val albumModifier = if (captionInsteadOfProgress != null) BlankSlot else Modifier
    // Title, artist and album styles derive from the M3 type roles once and are
    // remembered so a track-change recomposition doesn't reallocate them.
    val typography = MaterialTheme.typography
    val titleStyle = remember(typography) { typography.cardTitle() }
    val secondaryStyle = remember(typography) { typography.cardMeta() }
    val density = LocalDensity.current
    val lineGapPx = with(density) { MetaLineGap.roundToPx() }
    val progressGapPx = with(density) { FemtoDimens.CardSectionGapCompact.roundToPx() }
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            EyebrowLine(source = source, sourceIcon = sourceIcon, onExpand = onExpand)
            MetaLine(
                text = title,
                style = titleStyle,
                color = MaterialTheme.colorScheme.onSurface,
                marquee = stationary,
            )
            MetaLine(
                // Radio / stream tracks often carry no artist; show an em dash so the
                // line height stays stable rather than the title jumping down.
                text = artist.orMissing(),
                style = secondaryStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                marquee = stationary,
            )
            // Composed only when showAlbum is on: the setting hides the album line
            // unconditionally, so its text must never exist in the tree (not merely
            // go unplaced) — a zero-size Spacer keeps ALBUM_SLOT's index stable for
            // the measurables below either way.
            if (showAlbum) {
                MetaLine(
                    // Album is absent for many radio / stream sessions; show an em
                    // dash rather than substituting another field, matching artist.
                    text = album.orMissing(),
                    style = secondaryStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    marquee = stationary,
                    modifier = albumModifier,
                )
            } else {
                Spacer(modifier = Modifier.size(0.dp))
            }
            val progress = @Composable { progressModifier: Modifier ->
                Progress(
                    timeline = timeline,
                    modifier = progressModifier,
                )
            }
            if (captionInsteadOfProgress != null) {
                // The blank progress row sizes the slot, so the caption never
                // changes the block's height; the caption is drawn over it.
                Box {
                    progress(BlankSlot)
                    Text(
                        text = captionInsteadOfProgress,
                        style = MaterialTheme.typography.progressCaption(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            Modifier
                                .matchParentSize()
                                .wrapContentHeight(align = Alignment.CenterVertically, unbounded = true),
                    )
                }
            } else {
                progress(Modifier)
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val placeables = measurables.map { it.measure(loose) }
        val heights = IntArray(placeables.size) { placeables[it].height }
        val budget = if (constraints.hasBoundedHeight) constraints.maxHeight else Int.MAX_VALUE
        val orderedIncluded = musicMetaSlotsThatFit(heights, lineGapPx, progressGapPx, budget, showAlbum)
        val naturalHeight = musicMetaHeightOf(orderedIncluded, heights, lineGapPx, progressGapPx)
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else placeables.maxOf { it.width }
        layout(width, naturalHeight) {
            var y = 0
            orderedIncluded.forEachIndexed { position, slot ->
                if (position > 0) y += musicMetaGapBefore(slot, lineGapPx, progressGapPx)
                placeables[slot].placeRelative(0, y)
                y += placeables[slot].height
            }
        }
    }
}

/**
 * Return the meta block's slots that fit [budgetPx], sorted top to bottom. The title and the progress row always stay,
 * even past the budget. The artist, the source eyebrow and (with [showAlbum]) the album are then tried in that order,
 * and each stays when the block with it still fits. A line that does not fit is skipped and the next one is still
 * tried, so on a short card the eyebrow, shorter than the artist line, can stay where the artist no longer fits. The
 * artist is tried first as the most protected line; the eyebrow is tried before the album because it also carries the
 * tap-to-expand affordance, so dropping it would cost the card its full-screen-player entry when the album art is
 * hidden.
 *
 * [heights] holds each slot's natural height by slot index; [progressGapPx] sits above the progress row and
 * [lineGapPx] between the other lines.
 */
internal fun musicMetaSlotsThatFit(
    heights: IntArray,
    lineGapPx: Int,
    progressGapPx: Int,
    budgetPx: Int,
    showAlbum: Boolean,
): List<Int> {
    val included = mutableListOf(TITLE_SLOT, PROGRESS_SLOT)
    val optionalPriority =
        buildList {
            add(ARTIST_SLOT)
            add(EYEBROW_SLOT)
            if (showAlbum) add(ALBUM_SLOT)
        }
    for (candidate in optionalPriority) {
        if (musicMetaHeightOf(included + candidate, heights, lineGapPx, progressGapPx) <= budgetPx) {
            included += candidate
        }
    }
    return included.sorted()
}

private fun musicMetaGapBefore(
    slot: Int,
    lineGapPx: Int,
    progressGapPx: Int,
) = if (slot == PROGRESS_SLOT) progressGapPx else lineGapPx

private fun musicMetaHeightOf(
    slots: List<Int>,
    heights: IntArray,
    lineGapPx: Int,
    progressGapPx: Int,
): Int {
    val sorted = slots.sorted()
    var total = 0
    sorted.forEachIndexed { position, slot ->
        if (position > 0) total += musicMetaGapBefore(slot, lineGapPx, progressGapPx)
        total += heights[slot]
    }
    return total
}

// The source eyebrow row: the source app's own icon precedes its name; falls
// back to a generic music glyph when the icon could not be resolved (rare).
// The tap-to-expand affordance stays scoped to this row alone — never widened
// to the whole meta block — so it stays distinct from the card-wide
// "open the source app" tap the title / artist / album lines fall through to.
@Composable
private fun EyebrowLine(
    source: String,
    sourceIcon: ImageBitmap?,
    onExpand: (() -> Unit)?,
) {
    val eyebrowTap =
        onExpand?.let { tap ->
            Modifier
                .fillMaxWidth()
                .expandOnClick(stringResource(R.string.music_expand_player_header), tap)
        } ?: Modifier
    val eyebrowStyle = MaterialTheme.typography.eyebrow()
    Row(
        modifier = eyebrowTap,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SourceIcon(sourceIcon)
        // Clamped to the style's line box, so a CJK app name (fallback line spacing,
        // see singleLineBox) does not make this row taller than MusicHeightSample's,
        // whose eyebrow is empty: the row's music card is measured at a fixed height.
        Text(
            text = source.uppercaseInResourceLanguage(),
            style = eyebrowStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.singleLineBox(eyebrowStyle),
        )
    }
}

/**
 * Return the name the eyebrow gives the app this track plays in: its installed name, or "Now playing" when that is
 * unknown. Shared by the card and the full-screen player.
 */
@Composable
internal fun NowPlaying.sourceName(): String = appLabel ?: stringResource(R.string.music_now_playing)

/**
 * Return the label of the action that opens the app this track plays in: "Open" and the app's installed name, or a
 * generic wording when the name is unknown, which never reads "Open Now playing". Shared by the card and the
 * full-screen player.
 */
@Composable
internal fun NowPlaying.openSourceLabel(): String =
    appLabel?.let { stringResource(R.string.music_open_source, it) } ?: stringResource(R.string.music_open_music_app)

/**
 * The source app's own icon ahead of its name, in the card's eyebrow and the
 * Now playing panel's top bar; a generic music glyph stands in when the icon
 * could not be resolved (rare).
 */
@Composable
internal fun SourceIcon(
    icon: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    if (icon != null) {
        Image(
            bitmap = icon,
            contentDescription = null,
            modifier = modifier.size(SourceIconSize).clip(MaterialTheme.shapes.extraSmall),
        )
    } else {
        // The glyph draws smaller than an icon but takes the icon's height, so the
        // eyebrow row is as tall with either: MusicHeightSample always shows the glyph.
        Box(modifier = modifier.height(SourceIconSize), contentAlignment = Alignment.Center) {
            FemtoIcon(
                imageVector = Lucide.Music,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(SourceGlyphSize),
            )
        }
    }
}

// One metadata line, flush-left with no leading glyph: the eyebrow above the
// block already carries the source icon, and per-line kind glyphs beside it
// read as decoration rather than information. The text is clamped to its
// style's lineHeight so a CJK line and a Latin line measure identically —
// without this a line's row height shifts a few px on script changes between
// tracks (fallback line spacing; see singleLineBox). MusicMetaAndProgress
// always measures this against an unbounded height, so the clamp never gets
// squeezed smaller than its nominal size the way it could inside the old
// fixed-height meta column. The text dissolves on a track change
// (Motion.ContentCrossfade keyed on its own value, which only changes on a
// real track switch) rather than popping, matching the album art beside it
// and the full-screen panel's metadata.
@Composable
private fun MetaLine(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    // When set, an overflowing line scrolls end-to-end instead of ellipsizing, so
    // the full text is legible. Gated by the caller on the vehicle being
    // stationary — a perpetual scroll on the always-visible card is a
    // driving-distraction profile (AGENTS.md#driving-lockout), so it only runs
    // when parked and stays a static ellipsis while moving.
    marquee: Boolean = false,
) = Motion.ContentCrossfade(
    targetState = text,
    label = "musicMetaLine",
    modifier = modifier,
) { lineText ->
    ScrollingText(
        text = lineText,
        style = style.contentDirection(),
        color = color,
        scrolling = marquee,
        modifier = Modifier.singleLineBox(style),
    )
}
