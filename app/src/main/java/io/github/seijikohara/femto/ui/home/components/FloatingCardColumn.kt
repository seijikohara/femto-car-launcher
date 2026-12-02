package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import dev.chrisbanes.haze.HazeState
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.home.HomeUiState
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import kotlinx.coroutines.flow.StateFlow

// Which info cards the dashboard renders. Each defaults to visible; hiding one
// lets the remaining cards reflow, and hiding all leaves the bare full-screen map.
// Sourced from DisplaySettings and threaded down like MapConfig.
internal data class PanelVisibility(
    val calendar: Boolean = true,
    val weather: Boolean = true,
    val music: Boolean = true,
) {
    // True while at least one info card is shown. When false the floating card
    // overlay is dropped entirely so the map shows uncovered.
    val anyInfoPanel: Boolean get() = calendar || weather || music
}

// The floating info cards: the calendar+weather row stacked over the music card,
// hosted in the landscape right column or the portrait bottom band. Each card gets
// the shared glass treatment so the map shows through.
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
    modifier: Modifier = Modifier,
    spectrum: StateFlow<FloatArray?>? = null,
    calendarDateOnly: Boolean = false,
    musicShowAlbum: Boolean = true,
    musicShowArt: Boolean = true,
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
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(cardGap)) {
        // Calendar + weather pair in a row so each keeps its designed height instead
        // of stacking three full cards into a column too short for them; a single
        // visible card takes the whole row. The row is the only weighted child, so it
        // grows to fill whatever height the content-height music card below leaves.
        // The one exception is a lone date-only calendar: nothing in it needs the
        // row's height, so it wraps its head and the map takes the rest.
        if (calendarWrapsHead(panels, calendarDateOnly)) {
            calendar(Modifier.fillMaxWidth())
        } else if (panels.calendar || panels.weather) {
            Row(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(cardGap),
            ) {
                // The pair reads calendar-first, but a mirrored (LEFT-driver)
                // landscape cluster trails the calendar instead so it rides the
                // clock-facing inner edge — the clock pairs with the calendar
                // on both driver sides.
                listOfNotNull(
                    calendar.takeIf { panels.calendar },
                    weather.takeIf { panels.weather },
                ).let { pair -> if (calendarTrailing) pair.reversed() else pair }
                    .forEach { card -> card(Modifier.weight(1f).fillMaxHeight()) }
            }
        }
        // The music card sizes to its own content height (no weight): the row above
        // takes all the remaining column height, so no space is left as an empty band
        // and the card never stretches past its content on a tall display.
        if (panels.music) music(Modifier.fillMaxWidth())
    }
}
