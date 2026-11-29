package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Music
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.data.music.LastPlayedTrack
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.music.MusicCommand
import io.github.seijikohara.femto.data.music.NowPlaying
import io.github.seijikohara.femto.data.music.sourceLabel
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.Motion
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.theme.PreviewTextStress
import kotlinx.coroutines.flow.StateFlow

// Gap between the album art and the meta column in the playing-state row.
private val RowContentGap = 16.dp

// Test tags for the art / meta pair. The card's contract is that the square art
// matches the meta column's height, so the padding reads evenly on all four
// sides; MusicCardArtHeightTest asserts it rather than leaving it to the eye.
internal const val MUSIC_ART_TAG = "music-card-art"
internal const val MUSIC_META_TAG = "music-card-meta"

// The whole card, whatever its state: the layout tests compare its bounds as
// the state changes on the dashboard.
internal const val MUSIC_CARD_TAG = "music-card"

/**
 * Music card. Vertical layout inherited from the `.music-card` rules of the
 * retired dashboard-v2 design mockup:
 *
 *  1. Album art, a square matching the meta column's height (14 dp corner),
 *     capped at 140 dp — and narrower on a narrow card so the meta column
 *     beside it keeps a fair share of the width
 *     ([FemtoDimens.MusicMetaMinWidth]).
 *  2. Meta — uppercase source eyebrow (12sp), 20sp title, 12sp artist
 *     / album, plus the progress bar. Title and progress always show; the
 *     album drops first, then the eyebrow, then the artist when the row is too
 *     short for all of them ([MusicMetaAndProgress]).
 *  3. Transport row — 64 dp prev / next + 72 dp primary play / pause
 *
 * The idle variants render in the same outer dimensions, reserved by measuring
 * an unplaced sample of the Playing layout (see `PlayingHeightReserve` in
 * `MusicCardStates.kt`): `NeedsPermission` is
 * the connect CTA; `NoActiveSession` is a "nothing is playing" Play
 * affordance (tap resumes the last session via a media key, falling back to
 * launching the user's music app — see [MusicEmptyState]). `LastPlayed` is the
 * track that played last, laid out by the Playing card's own layout
 * ([MusicCardLayout]) with a play button that resumes it in its app
 * ([onResume] with the app's package — see [MusicLastPlayedState]).
 */
@Composable
internal fun MusicCard(
    state: MusicCardState,
    onCommand: (MusicCommand) -> Unit,
    onConnect: () -> Unit,
    onLaunchSource: (String) -> Unit,
    onExpand: () -> Unit,
    onPlay: () -> Unit,
    onResume: (String) -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
    // Spectrum band levels for the transport strip's background, or null when
    // the visualization is absent (setting off, previews, tests).
    spectrum: StateFlow<FloatArray?>? = null,
    // Whether to render the album line / album art; both default true. Off yields
    // a metadata-only, minimal card (album line dropped, art block dropped).
    showAlbum: Boolean = true,
    showArt: Boolean = true,
    motionTier: MotionTier = MotionTier.STANDARD,
    // Scroll long title / artist / album to full length while the vehicle is
    // stationary; static ellipsis while moving (see MusicCardMeta.MetaLine).
    stationary: Boolean = false,
) = Surface(
    modifier = modifier.testTag(MUSIC_CARD_TAG).glassChrome(MaterialTheme.shapes.large, hazeState, glassConfig),
    shape = MaterialTheme.shapes.large,
    color = Color.Transparent,
    contentColor = MaterialTheme.colorScheme.onSurface,
) {
    // The card dissolves when the kind of its state changes, and only then: a
    // new track or a play / pause stays in the Playing layer, whose art and
    // metadata dissolve on their own.
    Motion.ContentCrossfade(
        targetState = state,
        tier = motionTier,
        label = "musicCardState",
        contentKey = { it::class },
    ) { shown ->
        when (shown) {
            MusicCardState.NeedsPermission -> {
                MusicConnectState(onConnect = onConnect, showAlbum = showAlbum)
            }

            MusicCardState.NoActiveSession -> {
                MusicEmptyState(onPlay = onPlay, showAlbum = showAlbum)
            }

            is MusicCardState.LastPlayed -> {
                MusicLastPlayedState(
                    state = shown,
                    onResume = onResume,
                    onLaunchSource = onLaunchSource,
                    showAlbum = showAlbum,
                    showArt = showArt,
                    motionTier = motionTier,
                    stationary = stationary,
                )
            }

            is MusicCardState.Playing -> {
                PlayingState(
                    shown.nowPlaying,
                    onCommand,
                    onLaunchSource,
                    onExpand,
                    spectrum,
                    showAlbum,
                    showArt,
                    motionTier,
                    stationary,
                )
            }
        }
    }
}

@Composable
private fun PlayingState(
    nowPlaying: NowPlaying,
    onCommand: (MusicCommand) -> Unit,
    onLaunchSource: (String) -> Unit,
    onExpand: () -> Unit,
    spectrum: StateFlow<FloatArray?>?,
    showAlbum: Boolean,
    showArt: Boolean,
    motionTier: MotionTier,
    stationary: Boolean,
) = MusicCardLayout(
    openLabel = stringResource(R.string.music_open_source, sourceLabel(nowPlaying.packageName)),
    onOpen = { onLaunchSource(nowPlaying.packageName) },
    art =
        if (showArt) {
            { artModifier ->
                AlbumArt(
                    nowPlaying = nowPlaying,
                    onTap = onExpand,
                    modifier = artModifier,
                    motionTier = motionTier,
                )
            }
        } else {
            null
        },
    meta = { metaModifier ->
        MusicMetaAndProgress(
            source = sourceLabel(nowPlaying.packageName),
            sourceIcon = nowPlaying.sourceIcon,
            title = nowPlaying.title,
            artist = nowPlaying.artist,
            album = nowPlaying.album,
            positionMs = nowPlaying.positionMs,
            durationMs = nowPlaying.durationMs,
            positionUpdateTimeMs = nowPlaying.positionUpdateTimeMs,
            isPlaying = nowPlaying.isPlaying,
            playbackSpeed = nowPlaying.playbackSpeed,
            showAlbum = showAlbum,
            onExpand = onExpand,
            motionTier = motionTier,
            stationary = stationary,
            modifier = metaModifier,
        )
    },
) {
    // The spectrum paints behind the transport strip only: matchParentSize
    // keeps the Box sized by the controls, and the buttons (drawn on top)
    // keep their own tap handling — the canvas never consumes input.
    Box(modifier = Modifier.fillMaxWidth()) {
        spectrum?.let {
            SpectrumBackground(spectrum = it, modifier = Modifier.matchParentSize())
        }
        TransportRow(
            isPlaying = nowPlaying.isPlaying,
            onCommand = onCommand,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Lay out the music card's content: the art slot and the meta column side by side, the controls below, all inside the
 * shared card inset. The Playing card and the last played card both use this layout, so the art, the meta block and
 * the play button sit in the same place on both. [art] is null when the art is hidden, and the meta column then takes
 * the full width. [meta] and [art] receive the modifier that sizes and tags them. The whole card except the controls
 * opens the app ([onOpen], announced as [openLabel]): the controls are clickable children, so they consume their own
 * presses before this parent clickable fires.
 */
@Composable
internal fun MusicCardLayout(
    openLabel: String,
    onOpen: () -> Unit,
    art: (@Composable (Modifier) -> Unit)?,
    meta: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    controls: @Composable () -> Unit,
) = BoxWithConstraints(
    modifier =
        modifier
            .fillMaxWidth()
            .clickable(onClickLabel = openLabel, onClick = onOpen)
            // The shared card inset, so the album art and metadata breathe from
            // the card edge and match the calendar / weather cards beside it.
            .padding(FemtoDimens.CardPaddingCompact),
) {
    // The art's WIDTH budget: whatever the row can spare after reserving
    // FemtoDimens.MusicMetaMinWidth for the text column (so a narrow card
    // can't starve it), capped at FemtoDimens.MusicArtSize. The art's actual
    // size is height-first — a square matching the meta column beside it
    // (see the row below) — with this budget as the narrow-card ceiling.
    val artMaxWidth =
        if (art != null) {
            minOf(
                maxWidth - FemtoDimens.MusicMetaMinWidth - RowContentGap,
                FemtoDimens.MusicArtSize,
            ).coerceAtLeast(0.dp)
        } else {
            0.dp
        }
    Column(
        // Fill the width but wrap the height: the card is a content-height child
        // of the floating column, so it reports its natural height and the
        // calendar / weather row above it claims the freed space — the card no
        // longer stretches to an outer allocation and centres the pair within a
        // dead band. No vertical arrangement bias is needed once there is no
        // leftover height to distribute.
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGapCompact),
    ) {
        // Album art + track info share the top region; the transport row spans the
        // full card width below. On a narrow info-pane card a square album beside the
        // three >= 64 dp controls leaves no room for them, so the controls drop to a
        // full-width strip where they always fit.
        Row(
            // Pinned to the row's min intrinsic height, which the art sits out
            // (see ZeroIntrinsicHeight): the meta column's natural height alone
            // sets the row, and the art grows a square to match it — capped by
            // artMaxWidth, so a narrow card still protects the text column. The
            // pin keeps the content height well-defined, so the card wraps its
            // content (below) rather than being stretched to an outer allocation
            // and opening empty top / bottom bands on a tall display.
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(RowContentGap),
            // When the width budget caps the art below the meta column's height,
            // the smaller square sits balanced beside the text instead of hugging
            // the row's top edge. A full-height art makes this a no-op.
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Absent entirely when the art is hidden, so the meta column takes
            // the full width.
            art?.let { slot ->
                ZeroIntrinsicHeight {
                    // Height-first square: match the meta column's height,
                    // falling back to the width budget when the card is too
                    // narrow for a square that tall.
                    slot(
                        Modifier
                            .testTag(MUSIC_ART_TAG)
                            .sizeIn(maxWidth = artMaxWidth, maxHeight = FemtoDimens.MusicArtSize)
                            .aspectRatio(1f, matchHeightConstraintsFirst = true),
                    )
                }
            }
            // No height cap: the card wraps its content, so the meta block
            // keeps every line (the album included) and reports its natural
            // height for the row to wrap to.
            meta(Modifier.weight(1f).testTag(MUSIC_META_TAG))
        }
        controls()
    }
}

@PreviewLightDark
@PreviewTextStress
@Preview(name = "Music card · playing", widthDp = 360, heightDp = 200)
@Composable
private fun MusicCardPlayingPreview() {
    FemtoTheme {
        MusicCard(
            state =
                MusicCardState.Playing(
                    nowPlaying =
                        NowPlaying(
                            title = "Midnight Drive",
                            artist = "The Wayfinders",
                            album = "Night Routes",
                            albumArt = null,
                            isPlaying = true,
                            positionMs = 98_000,
                            durationMs = 168_000,
                            packageName = "com.example.music",
                        ),
                ),
            onCommand = {},
            onConnect = {},
            onLaunchSource = {},
            onExpand = {},
            onPlay = {},
            onResume = {},
        )
    }
}

@PreviewLightDark
@PreviewTextStress
@Preview(name = "Music card · empty", widthDp = 360, heightDp = 360)
@Composable
private fun MusicCardEmptyPreview() {
    FemtoTheme {
        MusicCard(
            state = MusicCardState.NoActiveSession,
            onCommand = {},
            onConnect = {},
            onLaunchSource = {},
            onExpand = {},
            onPlay = {},
            onResume = {},
        )
    }
}

@PreviewLightDark
@PreviewTextStress
@Preview(name = "Music card · last played", widthDp = 360, heightDp = 360)
@Composable
private fun MusicCardLastPlayedPreview() {
    FemtoTheme {
        MusicCard(
            state =
                MusicCardState.LastPlayed(
                    track =
                        LastPlayedTrack(
                            packageName = "com.example.music",
                            title = "Midnight Drive",
                            artist = "The Wayfinders",
                        ),
                    appName = "Example Music",
                ),
            onCommand = {},
            onConnect = {},
            onLaunchSource = {},
            onExpand = {},
            onPlay = {},
            onResume = {},
        )
    }
}
