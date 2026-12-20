package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import dev.chrisbanes.haze.HazeState
import io.github.seijikohara.femto.data.display.InfoCardSlot
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.home.HomeUiState
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import kotlinx.coroutines.flow.StateFlow

// Which info cards the dashboard renders. Each defaults to visible; hiding one
// lets the remaining cards reflow, and hiding all leaves the bare full-screen map.
// Sourced from DisplaySettings and threaded down like MapConfig. The info card
// (InfoCard) defaults to hidden here, so every caller that does not ask for it lays
// out as before (DisplaySettings, too, has it off until the driver turns it on); it takes the [infoSlot] place of the
// calendar + weather pair, and [resolved] steps the card there aside.
internal data class PanelVisibility(
    val calendar: Boolean = true,
    val weather: Boolean = true,
    val music: Boolean = true,
    val info: Boolean = false,
    val infoSlot: InfoCardSlot = InfoCardSlot.TRAILING,
) {
    // True while at least one info card is shown. When false the floating card
    // overlay is dropped entirely so the map shows uncovered.
    val anyInfoPanel: Boolean get() = calendar || weather || music || info

    // The cards that show: the info card, while on, in place of the card in its slot.
    fun resolved(): PanelVisibility =
        when {
            !info -> this
            infoSlot == InfoCardSlot.LEADING -> copy(calendar = false)
            else -> copy(weather = false)
        }
}

// The floating info cards, hosted in the landscape right column or the portrait bottom
// band: the calendar+weather pair stacked over the music card, or, on a portrait band
// wide enough for them (infoCardsFitOneRow), all three in one row (InfoCardRow). Each
// card gets the shared glass treatment so the map shows through. The cards take their
// height from their content, up to what their host allows.
//
// The info card takes one place of the pair (PanelVisibility.infoSlot): the leading
// one, the calendar's, or the trailing one, the weather card's. It is measured in that
// place as the card it stands in for: leading beside the weather card, against the
// weather card's glance height; trailing beside the calendar, as a height sample of its
// own (InfoHeightSample) that the calendar takes as its minimum.
@Composable
internal fun FloatingCardColumn(
    uiState: HomeUiState,
    temperatureUnit: TemperatureUnit,
    speedUnit: SpeedUnit,
    panels: PanelVisibility,
    cardGap: Dp,
    calendarTrailing: Boolean,
    is24Hour: Boolean,
    hazeState: HazeState,
    glassConfig: GlassConfig,
    onAction: (HomeAction) -> Unit,
    onExpandNowPlaying: () -> Unit,
    onExpandCalendar: () -> Unit,
    onExpandWeather: () -> Unit,
    onExpandInfo: () -> Unit,
    modifier: Modifier = Modifier,
    spectrum: StateFlow<FloatArray?>? = null,
    calendarDateOnly: Boolean = false,
    musicShowAlbum: Boolean = true,
    musicShowArt: Boolean = true,
    // The music card's width in the one-row form, or null where the cards always
    // stack (the landscape column). The portrait band passes the landscape card width
    // (DashboardLayout.landscapeCardWidth), so the music card reads as it does there.
    rowMusicWidth: Dp? = null,
) {
    val calendar: @Composable (Modifier) -> Unit = { cardModifier ->
        CalendarCard(
            snapshot = uiState.calendar,
            is24Hour = is24Hour,
            onExpand = onExpandCalendar,
            hazeState = hazeState,
            glassConfig = glassConfig,
            modifier = cardModifier,
            dateOnly = calendarDateOnly,
        )
    }
    val weather: @Composable (Modifier) -> Unit = { cardModifier ->
        WeatherCard(
            snapshot = uiState.weather,
            temperatureUnit = temperatureUnit,
            speedUnit = speedUnit,
            is24Hour = is24Hour,
            onExpand = onExpandWeather,
            hazeState = hazeState,
            glassConfig = glassConfig,
            modifier = cardModifier,
        )
    }
    val music: @Composable (Modifier) -> Unit = { cardModifier ->
        MusicCard(
            state = uiState.musicState,
            onCommand = { command -> onAction(HomeAction.Music(command)) },
            onConnect = { onAction(HomeAction.ConnectMusicPlayer) },
            onLaunchSource = { packageName -> onAction(HomeAction.LaunchMusicSource(packageName)) },
            onExpand = onExpandNowPlaying,
            onPlay = { onAction(HomeAction.PlayDefaultMusic) },
            onResume = { packageName -> onAction(HomeAction.ResumeLastPlayed(packageName)) },
            hazeState = hazeState,
            glassConfig = glassConfig,
            modifier = cardModifier,
            spectrum = spectrum,
            showAlbum = musicShowAlbum,
            showArt = musicShowArt,
            // Parked, long title / artist / album lines may scroll to full
            // length; moving, they stay a static ellipsis to keep the ambient
            // card glanceable while driving.
            stationary = uiState.tripState.stationary,
        )
    }
    val info: @Composable (Modifier) -> Unit = { cardModifier ->
        InfoCard(
            snapshot = uiState.info,
            onExpand = onExpandInfo,
            hazeState = hazeState,
            glassConfig = glassConfig,
            modifier = cardModifier.testTag(INFO_CARD_TAG),
        )
    }
    val weatherSample: @Composable () -> Unit = {
        WeatherHeightSample(temperatureUnit = temperatureUnit, speedUnit = speedUnit, is24Hour = is24Hour)
    }
    val infoSample: @Composable () -> Unit = { InfoHeightSample(snapshot = uiState.info) }
    val shown = panels.resolved()
    val infoLeads = shown.info && shown.infoSlot == InfoCardSlot.LEADING
    val pairLeading =
        when {
            infoLeads -> info
            shown.calendar -> calendar
            else -> null
        }
    val pairTrailing =
        when {
            shown.info && !infoLeads -> info
            shown.weather -> weather
            else -> null
        }
    val pairSample =
        when {
            shown.weather -> weatherSample
            pairTrailing != null -> infoSample
            else -> null
        }
    val stacked: @Composable (Modifier) -> Unit = { columnModifier ->
        Column(modifier = columnModifier, verticalArrangement = Arrangement.spacedBy(cardGap)) {
            // Calendar + weather pair side by side so each keeps its designed height
            // instead of stacking three full cards into a column too short for them; a
            // single visible card takes the whole width. The pair is the only weighted
            // child, without fill: it takes its own height, and shrinks only where the
            // content-height music card below leaves it less. The one exception is a
            // lone date-only calendar: nothing in it needs the pair's height, so it
            // wraps its head.
            val pair: @Composable (Modifier) -> Unit = { pairModifier ->
                CalendarWeatherPair(
                    calendar = pairLeading,
                    weather = pairTrailing,
                    weatherSample = pairSample ?: {},
                    gap = cardGap,
                    calendarTrailing = calendarTrailing,
                    modifier = pairModifier,
                )
            }
            if (calendarWrapsHead(shown, calendarDateOnly)) {
                calendar(Modifier.fillMaxWidth())
            } else if (pairLeading != null || pairTrailing != null) {
                pair(Modifier.fillMaxWidth().weight(1f, fill = false))
            }
            // The music card sizes to its own content height (no weight), so it never
            // stretches past its content on a tall display.
            if (shown.music) music(Modifier.fillMaxWidth())
        }
    }
    // The row needs the music card and one card beside it; the band's real width,
    // known only at measure time, decides whether they fit.
    if (rowMusicWidth != null && shown.music && (pairLeading != null || pairTrailing != null)) {
        BoxWithConstraints(modifier = modifier) {
            val fitsOneRow =
                infoCardsFitOneRow(
                    bandWidth = constraints.maxWidth,
                    musicWidth = rowMusicWidth,
                    cardGap = cardGap,
                    density = LocalDensity.current,
                )
            if (fitsOneRow) {
                InfoCardRow(
                    calendar = pairLeading,
                    weather = pairTrailing,
                    music = music,
                    weatherSample = pairSample ?: {},
                    musicSample = { MusicHeightSample(showAlbum = musicShowAlbum) },
                    musicWidth = rowMusicWidth,
                    gap = cardGap,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                stacked(Modifier)
            }
        }
    } else {
        stacked(modifier)
    }
}

/**
 * The calendar and weather cards side by side, as tall as each other, sized in one measure pass. The info card takes
 * either place by the same rules (see FloatingCardColumn): as [calendar] it is measured against the weather card's
 * glance height, and as [weather] its [weatherSample] is the info card measured once more. [weatherSample] (a
 * [WeatherHeightSample], measured at the weather card's width and never placed) gives the height the weather card
 * takes at a glance; the calendar is measured with that height as its minimum, so it is as tall as the taller of
 * that and its own agenda, within the pair's maximum; the weather card then takes the calendar's height exactly. So
 * the pair's height never follows the weather card's state (loading, failed, stale), and a busy calendar shows more
 * of its agenda while the weather card shows more hours beside it. A lone weather card takes the glance height as its
 * minimum; a lone calendar sizes to its agenda.
 *
 * The pair reads calendar-first, but [calendarTrailing] (a mirrored, LEFT-driver landscape cluster) trails the
 * calendar instead so it rides the clock-facing inner edge: the clock pairs with the calendar on both driver sides.
 *
 * [InfoCardRow] extends this method to the music card on a wide portrait band.
 */
@Composable
private fun CalendarWeatherPair(
    calendar: (@Composable (Modifier) -> Unit)?,
    weather: (@Composable (Modifier) -> Unit)?,
    weatherSample: @Composable () -> Unit,
    gap: Dp,
    calendarTrailing: Boolean,
    modifier: Modifier = Modifier,
) = Layout(
    contents =
        listOf(
            { calendar?.invoke(Modifier) },
            { weather?.invoke(Modifier) },
            { if (weather != null) weatherSample() },
        ),
    modifier = modifier,
) { (calendarMeasurables, weatherMeasurables, sampleMeasurables), constraints ->
    val calendarCard = calendarMeasurables.singleOrNull()
    val weatherCard = weatherMeasurables.singleOrNull()
    val gapPx = gap.roundToPx()
    // Two cards split the width less the gap, the trailing one taking the odd
    // pixel; one card takes it all.
    val both = calendarCard != null && weatherCard != null
    val shared = if (both) constraints.maxWidth - gapPx else constraints.maxWidth
    val leadingWidth = if (both) shared / 2 else shared
    val trailingWidth = shared - leadingWidth
    val calendarWidth = if (calendarTrailing && both) trailingWidth else leadingWidth
    val weatherWidth = if (calendarTrailing || !both) leadingWidth else trailingWidth
    val glanceHeight =
        sampleMeasurables
            .singleOrNull()
            ?.measure(Constraints.fixedWidth(weatherWidth))
            ?.height
            ?.coerceAtMost(constraints.maxHeight)
            ?: 0
    val calendarPlaceable =
        calendarCard?.measure(
            Constraints(
                minWidth = calendarWidth,
                maxWidth = calendarWidth,
                minHeight = if (weatherCard != null) glanceHeight else 0,
                maxHeight = constraints.maxHeight,
            ),
        )
    val weatherPlaceable =
        weatherCard?.measure(
            calendarPlaceable?.let { Constraints.fixed(weatherWidth, it.height) }
                ?: Constraints(
                    minWidth = weatherWidth,
                    maxWidth = weatherWidth,
                    minHeight = glanceHeight,
                    maxHeight = constraints.maxHeight,
                ),
        )
    val placeables =
        listOfNotNull(calendarPlaceable, weatherPlaceable).let { pair ->
            if (calendarTrailing) pair.reversed() else pair
        }
    val height = (placeables.maxOfOrNull { it.height } ?: 0).coerceAtLeast(constraints.minHeight)
    layout(constraints.maxWidth, height) {
        placeables.firstOrNull()?.placeRelative(0, 0)
        placeables.getOrNull(1)?.placeRelative(placeables.first().width + gapPx, 0)
    }
}

/**
 * The calendar, weather and music cards in one row on a wide portrait band, in that order and as tall as each other,
 * sized in one measure pass that extends [CalendarWeatherPair]'s method. The music card keeps [musicWidth]; the
 * calendar and weather cards share the rest, the trailing one taking the odd pixel, and a lone one takes it all.
 *
 * Two samples, each measured at its card's width and never placed, give the heights the row starts from:
 * [weatherSample] (a [WeatherHeightSample], only with the weather card) the weather card's glance height, and
 * [musicSample] (a [MusicHeightSample]) the music card's height, which is the same in every music state. The music
 * card needs a sample of its own because a measurable is measured once per pass: the card itself cannot be measured
 * loose and then again at the row's height. The calendar is measured with the taller of the two as its minimum, so
 * it is as tall as that or its own agenda, within the row's maximum; the weather and music cards then take the
 * calendar's height exactly. Without the calendar, the weather card takes that minimum and the music card its
 * height. A date-only calendar takes the row's height, as it does beside the weather card.
 *
 * Placed relative to the layout direction, so a right-to-left layout mirrors the row.
 */
@Composable
private fun InfoCardRow(
    calendar: (@Composable (Modifier) -> Unit)?,
    weather: (@Composable (Modifier) -> Unit)?,
    music: @Composable (Modifier) -> Unit,
    weatherSample: @Composable () -> Unit,
    musicSample: @Composable () -> Unit,
    musicWidth: Dp,
    gap: Dp,
    modifier: Modifier = Modifier,
) = Layout(
    contents =
        listOf(
            { calendar?.invoke(Modifier) },
            { weather?.invoke(Modifier) },
            { music(Modifier) },
            { if (weather != null) weatherSample() },
            { musicSample() },
        ),
    modifier = modifier,
) {
    (calendarMeasurables, weatherMeasurables, musicMeasurables, weatherSampleMeasurables, musicSampleMeasurables),
    constraints,
    ->
    val calendarCard = calendarMeasurables.singleOrNull()
    val weatherCard = weatherMeasurables.singleOrNull()
    val gapPx = gap.roundToPx()
    val musicWidthPx = musicWidth.roundToPx()
    val both = calendarCard != null && weatherCard != null
    // What the music card and the gaps leave the calendar and weather cards.
    val shared = (constraints.maxWidth - musicWidthPx - gapPx - if (both) gapPx else 0).coerceAtLeast(0)
    val calendarWidth = if (both) shared / 2 else shared
    val weatherWidth = shared - if (both) calendarWidth else 0
    val floor =
        maxOf(
            weatherSampleMeasurables.singleOrNull()?.measure(Constraints.fixedWidth(weatherWidth))?.height ?: 0,
            musicSampleMeasurables.single().measure(Constraints.fixedWidth(musicWidthPx)).height,
        ).coerceAtMost(constraints.maxHeight)
    // The card that sets the row's height: the calendar, or the weather card without it.
    val leadPlaceable =
        (calendarCard ?: weatherCard)?.measure(
            Constraints(
                minWidth = if (calendarCard != null) calendarWidth else weatherWidth,
                maxWidth = if (calendarCard != null) calendarWidth else weatherWidth,
                minHeight = floor,
                maxHeight = constraints.maxHeight,
            ),
        )
    val height = leadPlaceable?.height ?: floor
    val weatherPlaceable =
        if (calendarCard != null) weatherCard?.measure(Constraints.fixed(weatherWidth, height)) else leadPlaceable
    val musicPlaceable = musicMeasurables.single().measure(Constraints.fixed(musicWidthPx, height))
    val placeables = listOfNotNull(leadPlaceable.takeIf { calendarCard != null }, weatherPlaceable, musicPlaceable)
    layout(constraints.maxWidth, height.coerceAtLeast(constraints.minHeight)) {
        placeables
            .zip(placeables.runningFold(0) { x, placeable -> x + placeable.width + gapPx })
            .forEach { (placeable, x) -> placeable.placeRelative(x, 0) }
    }
}
