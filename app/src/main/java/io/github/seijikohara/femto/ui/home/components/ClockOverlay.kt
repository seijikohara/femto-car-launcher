package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.glassChrome
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.Motion
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.theme.dashboardHeroNumber
import io.github.seijikohara.femto.ui.theme.singleLineBox
import io.github.seijikohara.femto.ui.theme.unitLabel
import kotlinx.coroutines.delay
import java.time.Clock
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// Fixed-width 24-hour patterns: a leading-zero hour plus tabular figures keep the
// overlay's width constant as the time changes. The NoSeconds form backs the
// "show seconds = off" setting. The 12-hour form takes the locale's own pattern
// instead (meridiemTime) and holds its width through MeridiemReserve.
private val ClockFormatter24 = DateTimeFormatter.ofPattern("HH:mm:ss")
private val ClockFormatter24NoSeconds = DateTimeFormatter.ofPattern("HH:mm")

/**
 * Glass time overlay; the dashboard places it (`DashboardOverlays`). Time
 * only — the date lives in [CalendarCard].
 *
 * The overlay self-times with a local [produceState] loop so the recomposition
 * is scoped to this `Text` alone. The shared minute-resolution `ClockTick`
 * deliberately stays out of this path: a per-second tick there would re-query
 * the calendar every second. When [showSeconds] is off the loop ticks once per
 * minute instead of once per second, so a minute-resolution clock costs nothing.
 *
 * The 12-hour form reads as every other time on the dashboard does, in the
 * locale's pattern with no leading zero ("1:17 PM", "午後1:17"), with the
 * meridiem word drawn as a dimmed [UnitSuffix] on the digits' baseline, before
 * or after them as the locale puts it. The digits keep the hero style and their
 * line box, so they stay on the hero row's line; the word is small enough to sit
 * inside that line. The digits and the word reserve the width of their widest
 * form ([MeridiemReserve]), so the card does not change width as the hour goes
 * from 9 to 10 or the word from AM to PM.
 */
@Composable
internal fun ClockOverlay(
    modifier: Modifier = Modifier,
    is24Hour: Boolean = true,
    showSeconds: Boolean = true,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
    clock: Clock = Clock.systemDefaultZone(),
) {
    val now by produceState(initialValue = LocalTime.now(clock), showSeconds) {
        while (true) {
            value = LocalTime.now(clock)
            val nowMs = clock.millis()
            // Align the next tick to the upcoming second boundary, or the upcoming
            // minute boundary when seconds are hidden (no needless 60x/min wake-ups).
            val delayMs = if (showSeconds) 1000L - nowMs % 1000 else 60_000L - nowMs % 60_000
            delay(delayMs)
        }
    }
    val locale = LocalLocale.current.platformLocale
    val reserve = remember(locale, showSeconds) { MeridiemReserve.of(showSeconds, locale) }
    // Key the fade on the DISPLAYED text, not the raw LocalTime: it changes once
    // per second (or per minute when seconds are hidden), so the glass frame stays
    // put while only the time text dissolves on each tick — never a per-frame thrash.
    val face =
        ClockFace(
            is24Hour = is24Hour,
            time =
                if (is24Hour) {
                    now
                        .format(if (showSeconds) ClockFormatter24 else ClockFormatter24NoSeconds)
                        .let { MeridiemTime(leading = "", digits = it, trailing = "") }
                } else {
                    meridiemTime(now, showSeconds, locale)
                },
            reserve = reserve,
        )
    Motion.ContentCrossfade(
        targetState = face,
        label = "clock",
        // Glass chrome + padding stay on the stable outer frame so only the time
        // text crossfades inside it, rather than dissolving the whole glass card.
        modifier =
            modifier
                .glassChrome(MaterialTheme.shapes.large, hazeState, glassConfig)
                .padding(
                    horizontal = FemtoDimens.OverlayPaddingHorizontal,
                    // The info cards' inner padding, not the speed overlay's:
                    // the clock tops the hero row beside the calendar / weather
                    // cards, and an equal inset keeps its numeral on their line.
                    vertical = FemtoDimens.CardPaddingCompact,
                ),
    ) { shown ->
        // The clock is ambient (not the safety glance), so it shares the info
        // cards' exact hero treatment — bigNumber at Text4Xl, Normal weight —
        // rather than the speed value's heavier strong-tier heroNumeral. The
        // singleLineBox clamp plus the CardPaddingCompact inset above keep its
        // ink on the same line as the calendar day and weather temperature
        // (the shared hero-row contract; see CalendarCard.Head / WeatherCard.Head).
        val style = MaterialTheme.typography.dashboardHeroNumber()
        if (shown.is24Hour) {
            Text(
                text = shown.time.digits,
                style = style,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.singleLineBox(style),
            )
        } else {
            MeridiemClockFace(face = shown.time, reserve = shown.reserve, style = style)
        }
    }
}

// The 12-hour face: the meridiem word beside the digits on their baseline, the
// value / unit gap apart. Each cell lays its text toward the other inside the
// width it reserves, so the word stays beside the digits and the spare room
// gathers at the card's edge.
@Composable
private fun MeridiemClockFace(
    face: MeridiemTime,
    reserve: MeridiemReserve,
    style: TextStyle,
    modifier: Modifier = Modifier,
) = Row(
    // One accessibility node, so a screen reader speaks the time as one phrase ("1:17 PM", "午後1:17") rather than
    // stopping on the word and the digits separately.
    modifier = modifier.semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(4.dp),
) {
    MeridiemWord(word = face.leading, samples = reserve.leading, contentAlignment = Alignment.CenterEnd)
    WidthReserve(
        sample = reserve.digits,
        style = style,
        modifier = Modifier.singleLineBox(style).alignByBaseline(),
        contentAlignment = if (reserve.leading.isEmpty()) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Text(text = face.digits, style = style, color = MaterialTheme.colorScheme.onSurface)
    }
    MeridiemWord(word = face.trailing, samples = reserve.trailing, contentAlignment = Alignment.CenterStart)
}

// One side's meridiem word, in the cell its [samples] reserve; nothing on the
// side the locale's pattern does not put the word.
@Composable
private fun RowScope.MeridiemWord(
    word: String,
    samples: List<String>,
    contentAlignment: Alignment,
) {
    if (samples.isNotEmpty()) {
        ReserveEach(
            samples = samples,
            style = MaterialTheme.typography.unitLabel(),
            contentAlignment = contentAlignment,
            modifier = Modifier.alignByBaseline(),
        ) {
            UnitSuffix(unit = word)
        }
    }
}

// Reserve the widest of [samples] by nesting one WidthReserve per sample: the
// AM and PM words differ in width on a proportional face, and only measuring
// both says which is wider.
@Composable
private fun ReserveEach(
    samples: List<String>,
    style: TextStyle,
    contentAlignment: Alignment,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (samples.isEmpty()) {
        content()
    } else {
        WidthReserve(
            sample = samples.first(),
            style = style,
            modifier = modifier,
            contentAlignment = contentAlignment,
        ) {
            ReserveEach(
                samples = samples.drop(1),
                style = style,
                contentAlignment = contentAlignment,
                content = content,
            )
        }
    }
}

// Everything one crossfade layer draws, so an outgoing layer keeps its own mode and
// reserve when the user switches 12/24-hour or the language mid-fade.
private data class ClockFace(
    val is24Hour: Boolean,
    val time: MeridiemTime,
    val reserve: MeridiemReserve,
)

/**
 * The widest 12-hour face in [Locale]'s pattern, as width samples: [digits] is a two-digit hour with every digit an
 * '8' (the safest widest digit, see [WidthReserve]), and [leading] / [trailing] hold the AM and the PM word on the
 * side the locale puts them, empty on the other side. Ten o'clock has a two-digit hour in every 12-hour pattern
 * (1-12 and 0-11 alike).
 */
private data class MeridiemReserve(
    val digits: String,
    val leading: List<String>,
    val trailing: List<String>,
) {
    companion object {
        fun of(
            showSeconds: Boolean,
            locale: Locale,
        ): MeridiemReserve {
            val am = meridiemTime(LocalTime.of(10, 0), showSeconds, locale)
            val pm = meridiemTime(LocalTime.of(22, 0), showSeconds, locale)
            return MeridiemReserve(
                digits = am.digits.map { if (it.isAsciiDigit()) '8' else it }.joinToString(""),
                leading = listOf(am.leading, pm.leading).filter(String::isNotEmpty),
                trailing = listOf(am.trailing, pm.trailing).filter(String::isNotEmpty),
            )
        }
    }
}

@PreviewLightDark
@Preview(name = "Clock overlay", widthDp = 240, heightDp = 80)
@Composable
private fun ClockOverlayPreview() {
    FemtoTheme {
        ClockOverlay()
    }
}

@PreviewLightDark
@Preview(name = "Clock overlay (12-hour)", widthDp = 240, heightDp = 80)
@Composable
private fun ClockOverlay12HourPreview() {
    FemtoTheme {
        ClockOverlay(is24Hour = false)
    }
}
