package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import io.github.seijikohara.femto.data.calendar.DayCell
import io.github.seijikohara.femto.ui.locale.contentDirection
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FitText
import io.github.seijikohara.femto.ui.theme.eyebrow
import java.util.Locale

/**
 * Thin rounded vertical bar painted in a calendar's own color, used on the
 * calendar card and panel to mark which calendar an event belongs to.
 * `CircleShape` over the narrow box renders as a capsule with fully round
 * caps at any height.
 *
 * The bar owns only its [FemtoDimens.CalendarBarWidth]; the height comes from
 * the call site — the event rows size themselves with
 * `Modifier.height(IntrinsicSize.Min)` and pass `fillMaxHeight()`, so the
 * capsule spans exactly the title's rendered lines (both lines when a long
 * title wraps) instead of floating as a fixed-height stub beside them.
 *
 * The bar deliberately uses the raw provider color rather than a
 * `MaterialTheme` role: the whole point is to match the exact colors the user
 * assigned in their calendar app, so this is a sanctioned hardcoded-color case
 * (like the curated weather-glyph palette in `WeatherGlyphColors.kt`), not a
 * theme accent. [color] is an opaque ARGB int (the repository forces the alpha
 * byte; see `EventItem.color`).
 */
@Composable
internal fun CalendarColorBar(
    color: Int,
    modifier: Modifier = Modifier,
) = Box(
    modifier
        .width(FemtoDimens.CalendarBarWidth)
        .clip(CircleShape)
        .background(Color(color)),
)

/**
 * Indent an event's other lines (its time, its location) past the bar gutter when
 * the bar shows, so every line shares the title's left edge while the bar leads
 * the title row alone ([EventTitleRow]).
 */
internal fun Modifier.calendarBarIndent(show: Boolean): Modifier =
    if (show) padding(start = FemtoDimens.CalendarBarGutter) else this

/**
 * Render an event title, led by its calendar's [CalendarColorBar] when
 * [showColorBar] is on. IntrinsicSize.Min sizes the row to the title text, so the
 * bar's fillMaxHeight spans exactly the rendered line(s), one line for a short
 * title and every line when it wraps, instead of floating as a fixed-height stub
 * beside wrapped text. The card and the panel pass their own text style, colour
 * and line budget.
 */
@Composable
internal fun EventTitleRow(
    title: String,
    color: Int,
    showColorBar: Boolean,
    style: TextStyle,
    textColor: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) = Row(
    modifier = modifier.height(IntrinsicSize.Min),
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CalendarBarGap),
) {
    if (showColorBar) {
        CalendarColorBar(color = color, modifier = Modifier.fillMaxHeight())
    }
    Text(
        text = title,
        modifier = Modifier.weight(1f),
        style = style.contentDirection(),
        color = textColor,
        maxLines = maxLines,
        overflow = overflow,
    )
}

/**
 * Render a day gutter's weekday in the locale's full short form ("MON", "月"),
 * never a hand-truncated stem: [FitText] shrinks the rare longer form (e.g.
 * "LUN.") into the narrow gutter instead. Today takes the primary tint. The
 * capitals follow [locale], the one the weekday was written in
 * (`CalendarSnapshot.locale`).
 */
@Composable
internal fun DayGutterWeekday(
    day: DayCell,
    locale: Locale,
    isToday: Boolean,
    modifier: Modifier = Modifier,
) = FitText(
    text = day.weekdayLetter.uppercase(locale),
    style = MaterialTheme.typography.eyebrow(),
    modifier = modifier,
    color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    minFontSize = FemtoDimens.TextXs,
)
