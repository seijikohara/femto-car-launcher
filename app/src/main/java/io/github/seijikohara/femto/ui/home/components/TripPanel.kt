package io.github.seijikohara.femto.ui.home.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.RotateCcw
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.ui.common.MaximizePanel
import io.github.seijikohara.femto.ui.common.OncePerOpening
import io.github.seijikohara.femto.ui.common.dateTimeText
import io.github.seijikohara.femto.ui.locale.LtrLayout
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.altitudeLabel
import io.github.seijikohara.femto.ui.locale.altitudeValue
import io.github.seijikohara.femto.ui.locale.asReading
import io.github.seijikohara.femto.ui.locale.asciiPluralStringResource
import io.github.seijikohara.femto.ui.locale.asciiStringResource
import io.github.seijikohara.femto.ui.locale.distanceLabel
import io.github.seijikohara.femto.ui.locale.label
import io.github.seijikohara.femto.ui.locale.odometerText
import io.github.seijikohara.femto.ui.locale.speedValue
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.eyebrow
import io.github.seijikohara.femto.ui.theme.glanceCaption
import io.github.seijikohara.femto.ui.theme.panelMetric

private const val PLAY_SECONDS = 22f

/** Binds [TripPanel] to the trip ViewModel: obtains it, collects its state and sends the panel's actions. */
@Composable
internal fun TripPanelRoute(
    onClose: () -> Unit,
    speedUnit: SpeedUnit,
    settled: Boolean,
    modifier: Modifier = Modifier,
) {
    val viewModel: TripVizViewModel = viewModel(factory = TripVizViewModelFactory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onClose)

    // The view model outlives the panel: without this, a panel closed on an
    // older trip reopened on it instead of the current trip. Sent before the
    // refresh below, which picks the trip to show.
    OncePerOpening { viewModel.onAction(TripVizAction.ClearSelection) }

    // The VM is activity-scoped (obtained without a key), so refresh the trip
    // list every time the panel re-enters composition — otherwise reopening the
    // flyover after more driving would show the list from the first open.
    LaunchedEffect(Unit) { viewModel.onAction(TripVizAction.Refresh) }

    // The scene adapts to the rendered light/dark theme + accent; feed the
    // palette to the VM so the wireframe colours are rebuilt when it changes.
    val palette = rememberTripScenePalette()
    LaunchedEffect(palette) { viewModel.onAction(TripVizAction.SetPalette(palette)) }

    TripPanel(
        uiState = uiState,
        onAction = viewModel::onAction,
        onClose = onClose,
        palette = palette,
        speedUnit = speedUnit,
        settled = settled,
        modifier = modifier,
    )
}

/**
 * The maximized trip view: a full-bleed sci-fi wireframe flyover of the selected
 * trip (native Vulkan where available, 2D Compose fallback otherwise) with a
 * glass HUD layered on top — collapse control, a horizontal trip selector, the
 * trip's headline stats, and play / replay / scrub. Unlike the calendar and
 * weather maximize panels this is not the shared glass [MaximizePanel]: the
 * renderer *is* the background, so the HUD floats over it instead of inside a
 * blurred sheet.
 *
 * The draw-on playhead is driven here by a frame clock and handed to whichever
 * renderer is active, so both paths animate identically; the camera orbit is
 * self-driven inside each renderer.
 */
@Composable
internal fun TripPanel(
    uiState: TripVizUiState,
    onAction: (TripVizAction) -> Unit,
    onClose: () -> Unit,
    palette: TripScenePalette,
    speedUnit: SpeedUnit,
    settled: Boolean,
    modifier: Modifier = Modifier,
) {
    val backdrop = palette.backgroundColor()

    val selection = uiState.selection
    var playing by remember { mutableStateOf(true) }
    var progress by remember { mutableFloatStateOf(0f) }

    // Reset and auto-play whenever a new trip's geometry loads.
    LaunchedEffect(selection?.tripId) {
        progress = 0f
        playing = selection != null
    }
    // Frame-clock playhead; the renderers are a pure function of it. (The panel
    // recomposing each frame is a non-issue — strong skipping keeps the selector
    // and stats, whose inputs don't change, off the recomposition.)
    LaunchedEffect(playing, selection?.tripId) {
        if (!playing || selection == null) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (progress < 1f) {
            val now = withFrameNanos { it }
            progress = (progress + (now - last).coerceAtLeast(0L) / 1_000_000_000f / PLAY_SECONDS).coerceAtMost(1f)
            last = now
        }
        playing = false
    }

    // No opaque background on the panel itself: the native path is a media-overlay
    // SurfaceView composited *behind* the window, so the render only shows where
    // the Compose surface is transparent. Each state paints its own dark backdrop
    // (the SurfaceView clears itself; the fallback and messages fill it). The
    // transparent Surface draws nothing but blocks touch propagation, so body
    // taps stop here instead of falling through to the dashboard's outside-tap
    // catcher and closing the panel — the same contract as every other
    // maximize panel's Surface root.
    Surface(
        modifier = modifier.fillMaxSize(),
        shape = MaterialTheme.shapes.large,
        color = Color.Transparent,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                selection != null -> {
                    TripFlyoverHost(selection.wireframe, progress, palette, settled, Modifier.fillMaxSize())
                }

                !uiState.loading && uiState.trips.isEmpty() -> {
                    CenteredMessage(stringResource(R.string.trip_viz_empty), backdrop)
                }

                else -> {
                    CenteredMessage(stringResource(R.string.trip_viz_preparing), backdrop)
                }
            }

            HudScrim(backdrop, Modifier.align(Alignment.BottomCenter).fillMaxWidth())

            GlassCircleButton(
                icon = Lucide.ChevronDown,
                description = stringResource(R.string.panel_collapse),
                onClick = onClose,
                modifier = Modifier.align(Alignment.TopStart).padding(FemtoDimens.CardPadding),
            )

            Column(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = FemtoDimens.CardPadding, vertical = FemtoDimens.CardPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (uiState.trips.isNotEmpty()) {
                    TripSelectorRow(
                        trips = uiState.trips,
                        selectedTripId = uiState.selectedTripId,
                        onSelect = { onAction(TripVizAction.Select(it)) },
                    )
                }
                selection?.let { current ->
                    TripStatsRow(stats = current.stats, speedUnit = speedUnit)
                    PlaybackControls(
                        playing = playing,
                        progress = progress,
                        onTogglePlay = {
                            // Replay from the start when toggling play after it finished.
                            if (!playing && progress >= 1f) progress = 0f
                            playing = !playing
                        },
                        onReplay = {
                            progress = 0f
                            playing = true
                        },
                        onScrub = {
                            playing = false
                            progress = it.coerceIn(0f, 1f)
                        },
                    )
                }
            }
        }
    }
}

/**
 * Chooses the active renderer and keeps its lifecycle. The native Vulkan surface
 * runs only when Vulkan is usable AND the panel is fully [settled]: during the
 * panel's enter/exit the in-window 2D fallback is shown instead, so the whole
 * panel fades and scales as Compose content rather than the media-overlay surface
 * popping out at the end of the collapse. The two paths share the [palette],
 * [progress] playhead, and a continuous [elapsed] camera clock, so the swap at
 * transition edges is masked by a near-identical scene.
 */
@Composable
private fun TripFlyoverHost(
    wireframe: FloatArray,
    progress: Float,
    palette: TripScenePalette,
    settled: Boolean,
    modifier: Modifier = Modifier,
) {
    val controller = remember { TripFlyoverController() }
    // The controller outlives a transient surface swap; release it only when the
    // host leaves composition (the panel fully closed).
    DisposableEffect(controller) { onDispose { controller.release() } }
    // Probe Vulkan off the composition path (VkInstance + device creation is heavy
    // work): null = still probing, true = native, false = 2D fallback. The probe
    // resolves within the same window the trip geometry is loading in, so the
    // scene shows first either way.
    var useVulkan by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(controller) { useVulkan = controller.ensureCreated() }

    // Continuous orbit clock at the host so the fallback's camera stays in step
    // across every surface<->fallback swap (it reads a continuous elapsed instead
    // of restarting from zero on each mount).
    var elapsed by remember { mutableFloatStateOf(0f) }
    LaunchedFrameClock { dt -> elapsed += dt }

    // Push the active theme (clear colour + blend + head) to the native renderer.
    LaunchedEffect(palette) { controller.setTheme(palette) }

    val backdrop = palette.backgroundColor()
    when {
        useVulkan == true && settled -> {
            // Transparent: the native SurfaceView (media overlay) shows through
            // and clears itself to the render backdrop.
            TripFlyoverSurface(
                controller = controller,
                wireframe = wireframe,
                progress = progress,
                onUnavailable = { useVulkan = false },
                modifier = modifier,
            )
        }

        useVulkan == null -> {
            Box(modifier.fillMaxSize().background(backdrop))
        }

        else -> {
            // Vulkan-less, or native-but-mid-transition: the in-window fallback
            // paints its own backdrop and fades/scales with the panel.
            TripFlyoverFallback(
                wireframe = wireframe,
                progress = progress,
                elapsed = elapsed,
                palette = palette,
                modifier = modifier.background(backdrop),
            )
        }
    }
}

@Composable
private fun TripSelectorRow(
    trips: List<TripListItem>,
    selectedTripId: Long?,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) = LazyRow(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    items(trips, key = { it.tripId }) { trip ->
        TripChip(trip = trip, selected = trip.tripId == selectedTripId, onClick = { onSelect(trip.tripId) })
    }
}

@Composable
private fun TripChip(
    trip: TripListItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val label = remember(trip.startMs) { dateTimeText(context, trip.startMs) }
    // Translucent fills and no border or elevation: nothing opaque over the
    // flyover (issue #427).
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = label, style = MaterialTheme.typography.eyebrow(), maxLines = 1)
                Text(
                    text =
                        if (trip.isCurrent) {
                            stringResource(R.string.trip_viz_current)
                        } else {
                            asciiPluralStringResource(R.plurals.trip_viz_point_count, trip.pointCount, trip.pointCount)
                        },
                    style = MaterialTheme.typography.glanceCaption(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                )
            }
        },
        // Hold the automotive tap floor even though the chip's content is
        // shorter (AGENTS.md#automotive-overrides).
        modifier = modifier.heightIn(min = FemtoDimens.MinTouchTarget),
        shape = MaterialTheme.shapes.medium,
        colors =
            FilterChipDefaults.filterChipColors(
                containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = HUD_FILL_ALPHA),
                labelColor = MaterialTheme.colorScheme.onSurface,
                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                selectedLabelColor = MaterialTheme.colorScheme.primary,
            ),
        elevation = null,
        border = null,
    )
}

@Composable
private fun TripStatsRow(
    stats: TripStats,
    speedUnit: SpeedUnit,
    modifier: Modifier = Modifier,
) = Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(20.dp),
) {
    StatCell(
        label = stringResource(R.string.speed_metric_distance),
        value = speedUnit.odometerText(stats.distanceMeters),
        unit = speedUnit.distanceLabel(),
    )
    StatCell(
        label = stringResource(R.string.trip_viz_duration),
        value = formatDuration(stats.endMs - stats.startMs),
        unit = null,
    )
    StatCell(
        label = stringResource(R.string.trip_viz_max_speed),
        value = "${speedUnit.speedValue(stats.maxSpeedMps)}",
        unit = speedUnit.label(),
    )
    if (stats.hasAltitude) {
        // The altitude envelope ("12–348 m", or in feet for imperial): the trip's lowest and highest
        // points, which read directly off the rendered elevation curtain —
        // unlike the previous cumulative-climb sum, which had no visual anchor.
        StatCell(
            label = stringResource(R.string.trip_viz_altitude),
            value =
                asciiStringResource(
                    R.string.trip_viz_altitude_range,
                    speedUnit.altitudeValue(stats.minAltitudeM).asReading(),
                    speedUnit.altitudeValue(stats.maxAltitudeM).asReading(),
                ),
            unit = speedUnit.altitudeLabel(),
        )
    }
}

/** A trip's length split into whole hours, minutes and seconds, as the duration cell reads it. */
internal data class TripDuration(
    val hours: Int,
    val minutes: Int,
    val seconds: Int,
)

/** Split [millis] into a [TripDuration], dropping the leftover milliseconds; a negative length reads as zero. */
internal fun tripDurationOf(millis: Long): TripDuration {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    return TripDuration(
        hours = (totalSeconds / 3600).toInt(),
        minutes = ((totalSeconds % 3600) / 60).toInt(),
        seconds = (totalSeconds % 60).toInt(),
    )
}

// Locale-aware duration through string resources rather than baked-in "h/m/s".
@Composable
private fun formatDuration(millis: Long): String {
    val (hours, minutes, seconds) = tripDurationOf(millis)
    return when {
        hours > 0 -> asciiStringResource(R.string.trip_viz_duration_hm, hours, minutes)
        minutes > 0 -> asciiStringResource(R.string.trip_viz_duration_ms, minutes, seconds)
        else -> asciiStringResource(R.string.trip_viz_duration_s, seconds)
    }
}

@Composable
private fun StatCell(
    label: String,
    value: String,
    unit: String?,
    modifier: Modifier = Modifier,
) = Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
    DimKeyLabel(text = label, overflow = TextOverflow.Ellipsis)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = value,
            style = MaterialTheme.typography.panelMetric(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.alignByBaseline(),
        )
        if (unit != null) UnitSuffix(unit, modifier = Modifier.alignByBaseline())
    }
}

@Composable
private fun PlaybackControls(
    playing: Boolean,
    progress: Float,
    onTogglePlay: () -> Unit,
    onReplay: () -> Unit,
    onScrub: (Float) -> Unit,
    modifier: Modifier = Modifier,
) = Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
) {
    PlayPauseToggle(playing = playing, onToggle = onTogglePlay)
    GlassCircleButton(
        icon = Lucide.RotateCcw,
        description = stringResource(R.string.trip_viz_replay),
        onClick = onReplay,
    )
    FlyoverScrubBar(
        progress = progress,
        onScrub = onScrub,
        modifier = Modifier.weight(1f),
    )
}

/**
 * Draw-on scrubber: a thin track centred in a full [FemtoDimens.MinTouchTarget]
 * gesture surface so the automotive tap floor holds — the project's deliberate
 * choice over the shorter M3 Slider (see PlaybackSeekBar). A tap or drag reports
 * the fraction; while dragging, the local value leads so the bar tracks the
 * finger even though the panel's frame clock keeps advancing.
 */
@Composable
private fun FlyoverScrubBar(
    progress: Float,
    onScrub: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val shown = (drag ?: progress).coerceIn(0f, 1f)
    val scrubLabel = stringResource(R.string.trip_viz_scrub)
    // Left to right in every layout direction, like the music progress: the
    // flyover is a playback timeline, and the gestures count from the left edge
    // (fractionAt), so a mirrored fill would sit opposite the finger.
    LtrLayout {
        Box(
            modifier =
                modifier
                    .height(FemtoDimens.MinTouchTarget)
                    .progressSemantics(shown)
                    .semantics {
                        contentDescription = scrubLabel
                        setProgress(label = scrubLabel) { target ->
                            onScrub(target.coerceIn(0f, 1f))
                            true
                        }
                    }.pointerInput(Unit) {
                        detectTapGestures { offset -> onScrub(fractionAt(offset.x)) }
                    }.pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset -> drag = fractionAt(offset.x) },
                            onHorizontalDrag = { change, _ ->
                                val f = fractionAt(change.position.x)
                                drag = f
                                onScrub(f)
                                change.consume()
                            },
                            onDragEnd = { drag = null },
                            onDragCancel = { drag = null },
                        )
                    },
            contentAlignment = Alignment.CenterStart,
        ) {
            ThinProgressTrack(
                fraction = shown,
                height = ScrubTrackHeight,
                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                fillColor = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

private val ScrubTrackHeight = 4.dp

@Composable
private fun GlassCircleButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = Box(
    modifier =
        modifier
            .size(FemtoDimens.MinTouchTarget)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = HUD_FILL_ALPHA))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
) {
    FemtoIcon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(GlassCircleIconSize),
    )
}

private val GlassCircleIconSize = 26.dp
private const val HUD_FILL_ALPHA = 0.10f

/**
 * Flyover play / pause as an icon toggle: [GlassCircleButton]'s translucent
 * circle in both states (the icon, not the fill, carries the state), with the
 * Material press morph toward the icon button's default pressed shape. The
 * description keeps naming the action a tap performs, as before.
 */
@Composable
private fun PlayPauseToggle(
    playing: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(if (playing) R.string.trip_viz_pause else R.string.trip_viz_play)
    val fill = MaterialTheme.colorScheme.onSurface.copy(alpha = HUD_FILL_ALPHA)
    IconToggleButton(
        checked = playing,
        onCheckedChange = { onToggle() },
        shapes = IconButtonDefaults.toggleableShapes(shape = CircleShape, checkedShape = CircleShape),
        modifier =
            modifier
                .size(FemtoDimens.MinTouchTarget)
                .semantics { contentDescription = description },
        colors =
            IconButtonDefaults.iconToggleButtonColors(
                containerColor = fill,
                contentColor = MaterialTheme.colorScheme.onSurface,
                checkedContainerColor = fill,
                checkedContentColor = MaterialTheme.colorScheme.onSurface,
            ),
    ) {
        FemtoIcon(
            imageVector = if (playing) Lucide.Pause else Lucide.Play,
            contentDescription = null,
            modifier = Modifier.size(GlassCircleIconSize),
        )
    }
}

@Composable
private fun CenteredMessage(
    text: String,
    background: Color,
    modifier: Modifier = Modifier,
) = Box(modifier = modifier.fillMaxSize().background(background), contentAlignment = Alignment.Center) {
    Text(
        text = text,
        style = MaterialTheme.typography.eyebrow(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// A bottom-anchored gradient scrim so the HUD text stays legible over the bright
// wireframe without hiding the render. It fades toward the scene backdrop so it
// reads correctly on both the dark and light scenes.
@Composable
private fun HudScrim(
    background: Color,
    modifier: Modifier = Modifier,
) = Box(
    modifier =
        modifier
            .fillMaxWidth()
            .height(220.dp)
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to background.copy(alpha = 0.85f),
                ),
            ),
)

/** Runs [onFrame] with per-frame delta seconds while composed. */
@Composable
private fun LaunchedFrameClock(onFrame: (Float) -> Unit) {
    val current = rememberUpdatedState(onFrame)
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            current.value((now - last).coerceAtLeast(0L) / 1_000_000_000f)
            last = now
        }
    }
}
