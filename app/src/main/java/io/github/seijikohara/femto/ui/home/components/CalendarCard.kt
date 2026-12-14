package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.calendar.CalendarSnapshot
import io.github.seijikohara.femto.data.calendar.DayCell
import io.github.seijikohara.femto.data.calendar.EventItem
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.GlassSurface
import io.github.seijikohara.femto.ui.common.expandOnClick
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.FitText
import io.github.seijikohara.femto.ui.theme.Motion
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.theme.PreviewTextStress
import io.github.seijikohara.femto.ui.theme.calendarWeekday
import io.github.seijikohara.femto.ui.theme.dashboardHeroNumber
import io.github.seijikohara.femto.ui.theme.eyebrowTight
import io.github.seijikohara.femto.ui.theme.glanceBody
import io.github.seijikohara.femto.ui.theme.glanceCaption
import io.github.seijikohara.femto.ui.theme.glanceMetric
import io.github.seijikohara.femto.ui.theme.lineBoxHeight
import io.github.seijikohara.femto.ui.theme.rememberFirstFittingText
import io.github.seijikohara.femto.ui.theme.singleLineBox
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

// The card's surface, whatever its state: the layout tests measure what the
// state dissolve's layer hands the content against it.
internal const val CALENDAR_CARD_TAG = "calendar-card"

// The head's month label, whichever form of it the slot has room for.
internal const val CALENDAR_MONTH_TAG = "calendar-month"

/**
 * Calendar card:
 *
 *  1. Head — big day number (neutral onSurface) + weekday + month label, always
 *     today. Fixed at the top of the card.
 *  2. Agenda — the coming days (today first), one row per event, in a
 *     vertically scrollable region beneath the fixed head that ends on a whole
 *     row ([WholeRowScrollColumn]). A day's date gutter leads its first row
 *     only. Every event renders; overflow scrolls rather than being dropped, so
 *     the agenda never hides an entry behind the card's height. Days with no
 *     events are omitted so the agenda spends every row on real entries; only
 *     today stays when free, carrying an explicit no-events line.
 *
 * With [dateOnly] on (Settings → Panels → Date only) the card renders the head
 * alone, at the same top-of-card position, and wraps it unless the caller sizes
 * the card (see DateOnlyContent).
 *
 * Typography and spacing originated in the retired dashboard-v2 design mockup;
 * the dashboard's body-size floor ([FemtoDimens.MinBodyTextSize]) is intentionally
 * relaxed here so the agenda fits the short head-unit info-pane card.
 */
@Composable
internal fun CalendarCard(
    snapshot: CalendarSnapshot?,
    is24Hour: Boolean,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
    dateOnly: Boolean = false,
) = GlassSurface(
    hazeState = hazeState,
    glassConfig = glassConfig,
    modifier = modifier.testTag(CALENDAR_CARD_TAG),
) {
    if (dateOnly) {
        DateOnlyContent(snapshot, onExpand)
    } else {
        // The card dissolves when the kind of its content changes, and only then:
        // a refresh stays in the agenda layer, whose head dissolves on its own
        // and whose agenda keeps its scroll state.
        // The caller's minimum reaches every state, so a card the dashboard sizes
        // to the weather card's height fills it whatever it shows.
        Motion.ContentCrossfade(
            targetState = calendarCardContent(snapshot),
            label = "calendarCardState",
            contentKey = { it::class },
            propagateMinConstraints = true,
        ) { content ->
            when (content) {
                CalendarCardContent.Loading -> LoadingFrame()
                CalendarCardContent.Denied -> CenteredHint(stringResource(R.string.calendar_permission_denied))
                CalendarCardContent.Failed -> CenteredHint(stringResource(R.string.calendar_query_failed))
                is CalendarCardContent.Agenda -> CalendarContent(content.snapshot, is24Hour, onExpand)
            }
        }
    }
}

// What the full card shows; the card dissolves between these kinds.
private sealed interface CalendarCardContent {
    data object Loading : CalendarCardContent

    data object Denied : CalendarCardContent

    data object Failed : CalendarCardContent

    data class Agenda(
        val snapshot: CalendarSnapshot,
    ) : CalendarCardContent
}

private fun calendarCardContent(snapshot: CalendarSnapshot?): CalendarCardContent =
    when {
        // null is the loading frame: a blank head (LoadingFrame) rather than a
        // denial the user has not earned yet.
        snapshot == null -> CalendarCardContent.Loading

        // A non-null snapshot with access denied carries no real data, so show the
        // denial message instead of a hollow agenda.
        !snapshot.hasCalendarAccess -> CalendarCardContent.Denied

        // Access is granted but the provider query faulted: the empty agenda is
        // a read failure, not a free month, so say so rather than fake it.
        snapshot.queryFailed -> CalendarCardContent.Failed

        else -> CalendarCardContent.Agenda(snapshot)
    }

// The loading frame: the card's inset around a blank band the head's height
// (Head is the day numeral's line box tall), so a card the dashboard leaves to
// size itself keeps the head's frame at cold start rather than collapsing to
// nothing, and the cards and the marker that follow its height do not jump; the
// loaded card only grows by its agenda below the head. Blank rather than the
// date, as the date arrives with the snapshot.
@Composable
private fun LoadingFrame() =
    Spacer(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(FemtoDimens.CardPaddingCompact)
                .height(lineBoxHeight(MaterialTheme.typography.dashboardHeroNumber())),
    )

// The date-only card: the head and nothing else. The head needs no calendar
// access (the repository fills today / weekday / month from the clock alone), so
// a denied grant or a failed query shows the date with no hint. fillMaxWidth, not
// fillMaxSize: the card wraps the head when the caller leaves its height open,
// and the Surface's propagated minimum still stretches this column over a
// caller-sized card (beside the weather card), keeping the head at the top.
@Composable
private fun DateOnlyContent(
    snapshot: CalendarSnapshot?,
    onExpand: () -> Unit,
) {
    val calendarExpandLabel = stringResource(R.string.calendar_expand)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                // The head plus the card padding already clears the tap-target
                // floor at the default text size; the floor holds it there when
                // the user shrinks the text, and keeps the loading frame the
                // size of the card it becomes.
                .heightIn(min = FemtoDimens.MinTouchTarget)
                .then(
                    if (snapshot?.hasAgenda == true) {
                        Modifier.expandOnClick(calendarExpandLabel, onExpand)
                    } else {
                        // No panel to open, so no click action rather than a tap
                        // that does nothing. The merge still reads the day, weekday
                        // and month as one item, as the clickable card's merge does.
                        Modifier.semantics(mergeDescendants = true) {}
                    },
                ).padding(FemtoDimens.CardPaddingCompact),
    ) {
        snapshot?.let { FadingHead(it) }
    }
}

@Composable
private fun CalendarContent(
    snapshot: CalendarSnapshot,
    is24Hour: Boolean,
    onExpand: () -> Unit,
) = ExpandableCardBody(
    expandLabel = stringResource(R.string.calendar_expand),
    onExpand = onExpand,
    head = {
        // The head's fade is keyed on the head's data, so it stops above the
        // scrollable agenda: wrapping the agenda in it would recreate the agenda,
        // and reset the user's scroll, on every refresh (see
        // Motion.ContentCrossfade). The card's dissolve around this content may
        // wrap it, because its key, the kind, holds still through a refresh.
        FadingHead(snapshot)
    },
    // Each row carries the gap above it (AgendaRow), as the gap differs
    // between days and between the events of one day.
    rowGap = 0.dp,
) {
    // Free days are dropped rather than rendered as placeholder rows: the glance
    // question is "what is coming up". Today is the one exception — it stays
    // visible even when free.
    val visibleDays = remember(snapshot) { snapshot.visibleDays }
    val titleDescentPx = rememberFontDescentPx(MaterialTheme.typography.glanceBody())
    // One row per event, not per day, so the card can end on any event rather
    // than only below a whole day; a free today is one row of its own.
    visibleDays.forEachIndexed { dayIndex, day ->
        day.events.ifEmpty { listOf(null) }.forEachIndexed { eventIndex, event ->
            AgendaRow(
                day = day,
                event = event,
                firstOfDay = eventIndex == 0,
                topGap =
                    when {
                        eventIndex > 0 -> AgendaEventGap
                        dayIndex > 0 -> FemtoDimens.CardSectionGapCompact
                        else -> 0.dp
                    },
                locale = snapshot.locale,
                isToday = day.date == snapshot.today,
                is24Hour = is24Hour,
                showColorBars = snapshot.multipleCalendarsVisible,
                titleDescentPx = titleDescentPx,
            )
        }
    }
}

// The head's displayed identity: the big day number, weekday, and the month label's
// forms — the fields [Head] renders. Carries all of them (rather than the bare date)
// so the crossfade's outgoing frame renders a fully-consistent old head while the
// incoming one renders the new; equality on this drives the head fade.
private data class CalendarHead(
    val day: Int,
    val weekday: String,
    // Longest first: the full month and year, the abbreviated month and year, the
    // abbreviated month alone. The head shows the first one its slot has room for.
    val monthForms: List<String>,
    // The full month and year as written, which a screen reader speaks whatever form
    // the slot shows.
    val monthSpoken: String,
)

// Fades only the head on a date change, keyed on its own displayed identity so
// an agenda-only refresh (same day number / weekday / month) never re-fires it.
@Composable
private fun FadingHead(snapshot: CalendarSnapshot) {
    // The forms come from the snapshot, built with one locale, and take that locale's capitals, so a label never
    // mixes languages.
    val monthForms =
        remember(snapshot.monthLabels, snapshot.locale) { snapshot.monthLabels.map { it.uppercase(snapshot.locale) } }
    Motion.ContentCrossfade(
        targetState = CalendarHead(snapshot.today.dayOfMonth, snapshot.weekday, monthForms, snapshot.monthLabel),
        label = "calendarHead",
    ) { head ->
        Head(head)
    }
}

@Composable
private fun Head(head: CalendarHead) =
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Clamped like the weather temperature: platform font padding otherwise
        // inflates the measured box well past the nominal line box and drops the
        // ink below the shared hero line.
        val dayStyle = MaterialTheme.typography.dashboardHeroNumber()
        Text(
            text = "${head.day}",
            style = dayStyle,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.singleLineBox(dayStyle),
        )
        Column(
            // The weekday + month block shares the day numeral's line-box slot, so it
            // spans the same band as the big number — one hero band across the clock,
            // the calendar day and the weather temperature — instead of floating above
            // it (top-aligned) or riding the numeral's baseline below its centre. The
            // two lines are sized (weekday one scale step down, month with tight
            // leading) to keep their combined ink inside the day's digit height.
            modifier = Modifier.singleLineBox(dayStyle),
        ) {
            FitText(
                text = head.weekday,
                // One step below the panel's weekday (TextLg), landing on the body
                // floor: glance metadata beside the big day number, sized so the
                // two-line block fits the hero digit band. May still relax to
                // GlanceTextSize for a long localized name (e.g. "Wednesday") on the
                // narrow head-unit card (AGENTS.md#automotive-overrides).
                style = MaterialTheme.typography.calendarWeekday(FemtoDimens.MinBodyTextSize),
                color = MaterialTheme.colorScheme.onSurface,
                minFontSize = FemtoDimens.GlanceTextSize,
            )
            MonthLabel(head.monthForms, head.monthSpoken)
        }
    }

// The month and year in the first form that fits the column beside the day numeral
// once shrunk to the glance floor. A two-digit day leaves the column about 60 dp on
// the narrow head units, too little for a long month and year ("DECEMBER 2026") at
// any size the floor allows, so the label gives way to the abbreviated month and
// year, then to the abbreviated month alone, before it would ellipsize.
@Composable
private fun MonthLabel(
    forms: List<String>,
    spoken: String,
) {
    // Tight leading, so the month packs directly under the weekday inside the digit
    // band instead of adding a padded line box below it.
    val style = MaterialTheme.typography.eyebrowTight()
    BoxWithConstraints {
        val shown = rememberFirstFittingText(forms, style, constraints.maxWidth, FemtoDimens.GlanceTextSize)
        // A screen reader is given the full label as written, whichever form is drawn: an abbreviated form drops the
        // year or the month's name, and the drawn uppercase ("DECEMBER 2026") may be spelled out letter by letter.
        // It replaces the node's text rather than adding a content description: a merged card (the head is read
        // with its day and weekday as one item) speaks a content description instead of the text beside it, which
        // would lose the day and weekday.
        FitText(
            text = shown,
            style = style,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            minFontSize = FemtoDimens.GlanceTextSize,
            modifier = Modifier.testTag(CALENDAR_MONTH_TAG).semantics { text = AnnotatedString(spoken) },
        )
    }
}

// One leading for the agenda's dense lines, the gutter's day numeral and each
// event time, so the two keep one rhythm down the card.
private val AgendaLineHeight = 18.sp

// The date gutter's width, which the rows below a day's first keep empty so
// every event lines up.
private val AgendaGutterWidth = 28.dp

// The gap between the events of one day; days are a section gap apart.
private val AgendaEventGap = 3.dp

// The gap between the date gutter and the event beside it.
private val AgendaGutterGap = 10.dp

// The gutter's inset above and below its labels: the edge of today's tinted
// pill, and blank on the other days.
private val AgendaGutterPadding = 2.dp

// One agenda row: a fixed-width date gutter on the left (today tinted primary),
// on the day's first row only, and one event on the right, or the no-events
// line for a free today. [topGap] is the space above the row, inside it.
//
// The rows stack as the days did when each was one row of a gutter beside its
// events: the events of a day 3 dp apart, the next day a section gap below the
// taller of the gutter and the day's events. So on the first row of a day with
// more events, the gutter overhangs the row (the next event follows the first
// one, not the gutter); a day with one row holds its gutter inside the row, so
// the next day starts below it. Either way the row reports the bottom of what
// it draws (KeepWholeBottom), which the scrolling column keeps whole, and not
// the blank of its line boxes below that: the gutter to its numeral's baseline,
// as ASCII digits sit on it (today's tinted pill may be clipped below it, which
// keeps a day's first event on a card one pill edge too short for the whole
// pill); the event's last line to its baseline and the font's descent
// ([titleDescentPx]), as a title in any script may reach below the baseline;
// and the calendar colour bar, which spans the title's line box, in full.
@Composable
private fun AgendaRow(
    day: DayCell,
    event: EventItem?,
    firstOfDay: Boolean,
    topGap: Dp,
    locale: Locale,
    isToday: Boolean,
    is24Hour: Boolean,
    showColorBars: Boolean,
    titleDescentPx: Int,
) = Layout(
    contents =
        listOf(
            {
                if (firstOfDay) {
                    DayGutter(day = day, locale = locale, isToday = isToday)
                } else {
                    Spacer(modifier = Modifier.width(AgendaGutterWidth))
                }
            },
            {
                if (event == null) {
                    // Only today can reach here (free days are filtered out upstream);
                    // an explicit line beats a bare dash for the one row that stays.
                    Text(
                        text = stringResource(R.string.calendar_no_events),
                        style = MaterialTheme.typography.glanceBody(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        maxLines = 1,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    EventRow(
                        // Event times honour the user's 12/24-hour clock setting, matching
                        // the dashboard clock rather than always printing 24-hour; "All
                        // day" in the same slot marks the untimed events.
                        time =
                            event.time?.format(clockTimeFormatter(is24Hour, LocalLocale.current.platformLocale))
                                ?: stringResource(R.string.calendar_all_day),
                        title = event.title,
                        color = event.color,
                        showColorBar = showColorBars,
                    )
                }
            },
        ),
    modifier = Modifier.fillMaxWidth().padding(top = topGap),
    measurePolicy =
        agendaRowMeasurePolicy(
            gutterOverhangs = firstOfDay && day.events.size > 1,
            lineDescentPx = titleDescentPx.takeUnless { showColorBars && event != null },
        ),
)

// The gutter at its own size, the line beside it in the width left after the
// gutter and AgendaGutterGap, both top-aligned. The gutter is kept to its
// numeral's baseline, or not at all when the row has none. [lineDescentPx] is how far the
// line's last text may reach below its baseline, or null to keep the whole line.
private fun agendaRowMeasurePolicy(
    gutterOverhangs: Boolean,
    lineDescentPx: Int?,
) = MultiContentMeasurePolicy { (gutterMeasurables, lineMeasurables), constraints ->
    val gutter = gutterMeasurables.single().measure(Constraints())
    val lineStart = gutter.width + AgendaGutterGap.roundToPx()
    val line =
        lineMeasurables
            .single()
            .measure(Constraints(maxWidth = (constraints.maxWidth - lineStart).coerceAtLeast(0)))
    val gutterBaseline = gutter[LastBaseline].takeIf { it != AlignmentLine.Unspecified }
    val lineBaseline = line[LastBaseline].takeIf { it != AlignmentLine.Unspecified }
    val gutterInk = gutterBaseline ?: 0
    val lineInk = lineDescentPx?.let { descent -> lineBaseline?.plus(descent) } ?: line.height
    val keepWhole = maxOf(gutterInk, lineInk)
    layout(
        width = constraints.maxWidth,
        height = if (gutterOverhangs) line.height else maxOf(gutter.height, line.height),
        alignmentLines = mapOf(KeepWholeBottom to keepWhole),
    ) {
        gutter.placeRelative(0, 0)
        line.placeRelative(lineStart, 0)
    }
}

// The weekday over the day numeral, today's on a faint tinted pill.
@Composable
private fun DayGutter(
    day: DayCell,
    locale: Locale,
    isToday: Boolean,
) = Column(
    modifier =
        Modifier
            .width(AgendaGutterWidth)
            .then(
                // A faint pill behind today's gutter lifts it out of the agenda
                // at a glance, beyond the primary text tint alone.
                if (isToday) {
                    Modifier
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                } else {
                    Modifier
                },
            ).padding(vertical = AgendaGutterPadding),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(1.dp),
) {
    DayGutterWeekday(day = day, locale = locale, isToday = isToday)
    Text(
        text = "${day.date.dayOfMonth}",
        style = MaterialTheme.typography.glanceMetric(lineHeight = AgendaLineHeight),
        color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        softWrap = false,
    )
}

// The time slot ("14:00" / "All day") states the event kind, so no kind glyph
// leads the row. A calendar color bar may still lead it, but only when the
// window spans more than one calendar (showColorBar) — there it tells the
// calendars apart; otherwise every glyph-width goes to the title on the ~165 dp
// head-unit card.
@Composable
private fun EventRow(
    time: String,
    title: String,
    color: Int,
    showColorBar: Boolean,
) = Column(
    // Time above, title below: the side-by-side row made a wrapping title
    // hang after the time at an unnatural break, while the two-line stack
    // wraps from the text column's left edge.
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(1.dp),
) {
    Text(
        text = time,
        modifier = Modifier.calendarBarIndent(showColorBar),
        style = MaterialTheme.typography.glanceCaption(lineHeight = AgendaLineHeight),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        softWrap = false,
    )
    EventTitleRow(
        title = title,
        color = color,
        showColorBar = showColorBar,
        style = MaterialTheme.typography.glanceBody(),
        textColor = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

// Shared centred hint for the no-data states (permission denied / provider
// fault): one muted message in place of the agenda. A body-size message, centred
// per line and inset by the card padding, so a message that wraps on a narrow
// card stays centred and off the card edge. It sizes to the message and centres
// in any height the card is given beyond it, so a card left to size itself does
// not take the whole row for one line.
@Composable
private fun CenteredHint(text: String) =
    Column(
        modifier = Modifier.fillMaxWidth().padding(FemtoDimens.CardPaddingCompact),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }

// Preview data only; internal so the dashboard previews draw the same card.
internal val PreviewCalendarSnapshot =
    CalendarSnapshot(
        today = LocalDate.of(2026, 3, 30),
        locale = Locale.ENGLISH,
        // The longest common English weekday / month exercise the head's
        // FitText fit-to-width on the narrow card.
        weekday = "Wednesday",
        monthLabel = "September 2026",
        days =
            listOf(
                DayCell(
                    LocalDate.of(2026, 3, 30),
                    "Mon",
                    listOf(
                        EventItem(LocalTime.of(10, 30), "Team standup"),
                        EventItem(LocalTime.of(14, 0), "Pick up kids"),
                    ),
                ),
                DayCell(LocalDate.of(2026, 3, 31), "Tue", emptyList()),
                DayCell(
                    LocalDate.of(2026, 4, 1),
                    "Wed",
                    listOf(EventItem(null, "Quarter close")),
                ),
                DayCell(LocalDate.of(2026, 4, 2), "Thu", emptyList()),
                DayCell(
                    LocalDate.of(2026, 4, 3),
                    "Fri",
                    listOf(EventItem(LocalTime.of(9, 0), "Dentist")),
                ),
                DayCell(LocalDate.of(2026, 4, 4), "Sat", emptyList()),
            ),
        hasCalendarAccess = true,
    )

// Sized to the head-unit binding: each top-row card is ~165 x 207 dp (half the
// info pane on the 853 x 512 dp / 5:3 projection). Wider panels only add slack.
@PreviewLightDark
@PreviewTextStress
@Preview(name = "Calendar card", widthDp = 165, heightDp = 207)
@Composable
private fun CalendarCardPreview() {
    FemtoTheme {
        CalendarCard(snapshot = PreviewCalendarSnapshot, is24Hour = true, onExpand = {})
    }
}

// Date only beside the weather card: the row sizes the card, and the head keeps
// its top-of-card place on the shared hero line.
@PreviewLightDark
@Preview(name = "Calendar card - date only", widthDp = 165, heightDp = 207)
@Composable
private fun CalendarCardDateOnlyPreview() {
    FemtoTheme {
        CalendarCard(
            snapshot = PreviewCalendarSnapshot,
            is24Hour = true,
            onExpand = {},
            modifier = Modifier.fillMaxSize(),
            dateOnly = true,
        )
    }
}

// Date only with the weather card hidden: the card wraps the head across the
// card column's width. Calendar access is denied here, which this mode shows as
// the date alone rather than the denial hint.
@PreviewLightDark
@Preview(name = "Calendar card - date only, wrapped", widthDp = 330)
@Composable
private fun CalendarCardDateOnlyWrappedPreview() {
    FemtoTheme {
        CalendarCard(
            snapshot = PreviewCalendarSnapshot.copy(days = emptyList(), hasCalendarAccess = false),
            is24Hour = true,
            onExpand = {},
            modifier = Modifier.fillMaxWidth(),
            dateOnly = true,
        )
    }
}
