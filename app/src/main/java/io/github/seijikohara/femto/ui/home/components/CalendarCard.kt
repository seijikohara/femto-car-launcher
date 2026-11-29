package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.calendar.CalendarSnapshot
import io.github.seijikohara.femto.data.calendar.DayCell
import io.github.seijikohara.femto.data.calendar.EventItem
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.FitText
import io.github.seijikohara.femto.ui.theme.Motion
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.theme.PreviewTextStress
import io.github.seijikohara.femto.ui.theme.bigNumber
import io.github.seijikohara.femto.ui.theme.calendarWeekday
import io.github.seijikohara.femto.ui.theme.eyebrowTight
import io.github.seijikohara.femto.ui.theme.glanceBody
import io.github.seijikohara.femto.ui.theme.glanceCaption
import io.github.seijikohara.femto.ui.theme.glanceMetric
import io.github.seijikohara.femto.ui.theme.normalWeight
import io.github.seijikohara.femto.ui.theme.sectionLabel
import io.github.seijikohara.femto.ui.theme.singleLineBox
import java.time.LocalDate
import java.time.LocalTime

// The card's surface, whatever its state: the layout tests measure what the
// state dissolve's layer hands the content against it.
internal const val CALENDAR_CARD_TAG = "calendar-card"

/**
 * Calendar card:
 *
 *  1. Head — big day number (neutral onSurface) + weekday + month label, always
 *     today. Fixed at the top of the card.
 *  2. Days — the coming days (today first), each row showing that day's full set
 *     of events, in a vertically scrollable region beneath the fixed head. Every
 *     visible day renders; overflow scrolls rather than being dropped, so the
 *     agenda never hides an entry behind the card's capped height. Days with no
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
    // Times the card's dissolve between its kinds of content and the head's fade
    // (the big day number + weekday + month) on a date change. A data refresh
    // dissolves neither the card nor the agenda, which scrolls instead, so the
    // user's scroll position stays rather than resetting to today (see
    // CalendarContent).
    motionTier: MotionTier = MotionTier.STANDARD,
    dateOnly: Boolean = false,
) = Surface(
    modifier = modifier.testTag(CALENDAR_CARD_TAG).glassChrome(MaterialTheme.shapes.large, hazeState, glassConfig),
    shape = MaterialTheme.shapes.large,
    color = Color.Transparent,
    contentColor = MaterialTheme.colorScheme.onSurface,
) {
    if (dateOnly) {
        DateOnlyContent(snapshot, motionTier, onExpand)
    } else {
        // The card dissolves when the kind of its content changes, and only then:
        // a refresh stays in the agenda layer, whose head dissolves on its own
        // and whose agenda keeps its scroll state.
        Motion.ContentCrossfade(
            targetState = calendarCardContent(snapshot),
            tier = motionTier,
            label = "calendarCardState",
            modifier = Modifier.fillMaxSize(),
            contentKey = { it::class },
        ) { content ->
            when (content) {
                CalendarCardContent.Loading -> Unit
                CalendarCardContent.Denied -> CenteredHint(stringResource(R.string.calendar_permission_denied))
                CalendarCardContent.Failed -> CenteredHint(stringResource(R.string.calendar_query_failed))
                is CalendarCardContent.Agenda -> CalendarContent(content.snapshot, is24Hour, motionTier, onExpand)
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
        // null is the loading frame: render nothing rather than a denial the
        // user has not earned yet.
        snapshot == null -> CalendarCardContent.Loading

        // A non-null snapshot with access denied carries no real data, so show the
        // denial message instead of a hollow agenda.
        !snapshot.hasCalendarAccess -> CalendarCardContent.Denied

        // Access is granted but the provider query faulted: the empty agenda is
        // a read failure, not a free month, so say so rather than fake it.
        snapshot.queryFailed -> CalendarCardContent.Failed

        else -> CalendarCardContent.Agenda(snapshot)
    }

// The date-only card: the head and nothing else. The head needs no calendar
// access (the repository fills today / weekday / month from the clock alone), so
// a denied grant or a failed query shows the date with no hint. fillMaxWidth, not
// fillMaxSize: the card wraps the head when the caller leaves its height open,
// and the Surface's propagated minimum still stretches this column over a
// caller-sized card (beside the weather card), keeping the head at the top.
@Composable
private fun DateOnlyContent(
    snapshot: CalendarSnapshot?,
    motionTier: MotionTier,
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
                        Modifier
                            .clickable { onExpand() }
                            .semantics { contentDescription = calendarExpandLabel }
                    } else {
                        // No panel to open, so no click action rather than a tap
                        // that does nothing. The merge still reads the day, weekday
                        // and month as one item, as the clickable card's merge does.
                        Modifier.semantics(mergeDescendants = true) {}
                    },
                ).padding(FemtoDimens.CardPaddingCompact),
    ) {
        snapshot?.let { FadingHead(it, motionTier) }
    }
}

@Composable
private fun CalendarContent(
    snapshot: CalendarSnapshot,
    is24Hour: Boolean,
    motionTier: MotionTier,
    onExpand: () -> Unit,
) {
    // clickable + an explicit contentDescription (the AlbumArt idiom in
    // MusicCardMeta): onClickLabel alone sets only the OnClick action label, not
    // the node's content description, so the maximize entry stays discoverable.
    // Hoisted out of the semantics lambda, which is not @Composable. Applied to
    // the whole card (not just the head) so tapping anywhere opens the full-screen
    // panel; the scrollable agenda below has no other clickable children, so
    // Compose routes a tap to this maximize click and a vertical drag to the
    // agenda's scroll without a nested-gesture conflict.
    val calendarExpandLabel = stringResource(R.string.calendar_expand)
    // Remembered at the content level (not keyed on the snapshot) so a data refresh
    // re-emitting the agenda keeps the user's scroll position rather than snapping
    // back to today.
    val agendaScroll = rememberScrollState()
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .clickable { onExpand() }
                .semantics { contentDescription = calendarExpandLabel }
                // Tighter than the shared card padding/gap: the head-unit info-pane
                // card is short, so pack the head and the list to avoid a clip.
                .padding(FemtoDimens.CardPaddingCompact),
        verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGapCompact),
    ) {
        // The head's fade is keyed on the head's data, so it stops above the
        // scrollable agenda: wrapping the agenda in it would recreate the agenda,
        // and reset the user's scroll, on every refresh (see
        // Motion.ContentCrossfade). The card's dissolve around this content may
        // wrap it, because its key, the kind, holds still through a refresh.
        FadingHead(snapshot, motionTier)
        // Free days are dropped rather than rendered as placeholder rows: the glance
        // question is "what is coming up". Today is the one exception — it stays
        // visible even when free.
        val visibleDays = remember(snapshot) { snapshot.visibleDays }
        // The head above stays fixed; the agenda scrolls beneath it. weight(1f)
        // bounds this Column to the card's leftover height so verticalScroll has a
        // real viewport, and every visible day renders — overflow scrolls instead of
        // being dropped whole (contrast FitWholeRows, still used by the maximize
        // panels). A plain scrollable Column, not a LazyColumn: the day list is
        // short, and a plain Column coexists cleanly with the parent maximize click.
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(agendaScroll),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            visibleDays.forEach { day ->
                DayRow(
                    day = day,
                    isToday = day.date == snapshot.today,
                    is24Hour = is24Hour,
                    showColorBars = snapshot.multipleCalendarsVisible,
                )
            }
        }
    }
}

// The head's displayed identity: the big day number, weekday, and month label —
// the fields [Head] renders. Carries all three (rather than the bare date) so the
// crossfade's outgoing frame renders a fully-consistent old head while the incoming
// one renders the new; equality on this drives the head fade.
private data class CalendarHead(
    val day: Int,
    val weekday: String,
    val month: String,
)

// Fades only the head on a date change, keyed on its own displayed identity so
// an agenda-only refresh (same day number / weekday / month) never re-fires it.
@Composable
private fun FadingHead(
    snapshot: CalendarSnapshot,
    motionTier: MotionTier,
) = Motion.ContentCrossfade(
    targetState = CalendarHead(snapshot.today.dayOfMonth, snapshot.weekday, snapshot.monthLabel),
    tier = motionTier,
    label = "calendarHead",
) { head ->
    Head(head)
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
        val dayStyle = MaterialTheme.typography.bigNumber(
            size = FemtoDimens.Text4Xl,
            weight = MaterialTheme.typography.normalWeight,
        )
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
            Text(
                text = head.month.uppercase(),
                // Tight leading, so the month packs directly under the weekday inside
                // the digit band instead of adding a padded line box below it.
                style = MaterialTheme.typography.eyebrowTight(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

// One agenda row: a fixed-width date gutter on the left (today tinted primary) and
// the day's events on the right — every event for the day, or a muted dash when the
// day is free.
@Composable
private fun DayRow(
    day: DayCell,
    isToday: Boolean,
    is24Hour: Boolean,
    showColorBars: Boolean,
) = Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.Top,
) {
    val accent = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Column(
        modifier =
            Modifier
                .width(28.dp)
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
                ).padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        FitText(
            // The full locale short form ("MON", "月") — never a hand-truncated
            // two letters; FitText shrinks the rare longer form (e.g. "LUN.")
            // into the narrow gutter instead.
            text = day.weekdayLetter.uppercase(),
            style = MaterialTheme.typography.sectionLabel(12),
            color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            minFontSize = FemtoDimens.TextXs,
        )
        Text(
            text = "${day.date.dayOfMonth}",
            style = MaterialTheme.typography.glanceMetric().copy(lineHeight = 18.sp),
            color = accent,
            maxLines = 1,
            softWrap = false,
        )
    }
    Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (day.events.isEmpty()) {
            // Only today can reach here (free days are filtered out upstream);
            // an explicit line beats a bare dash for the one row that stays.
            Text(
                text = stringResource(R.string.calendar_no_events),
                style = MaterialTheme.typography.glanceBody(),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                maxLines = 1,
            )
        } else {
            day.events.forEach { event ->
                EventRow(
                    // Event times honour the user's 12/24-hour clock setting, matching
                    // the dashboard clock rather than always printing 24-hour; "All
                    // day" in the same slot marks the untimed events.
                    time =
                        event.time?.format(clockTimeFormatter(is24Hour))
                            ?: stringResource(R.string.calendar_all_day),
                    title = event.title,
                    color = event.color,
                    showColorBar = showColorBars,
                )
            }
        }
    }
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
        // Indent past the bar gutter so the time shares the title's left edge;
        // the bar leads the title row below, spanning its rendered lines.
        modifier =
            if (showColorBar) {
                Modifier.padding(start = FemtoDimens.CalendarBarGutter)
            } else {
                Modifier
            },
        style = MaterialTheme.typography.glanceCaption(lineHeight = 18.sp),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        softWrap = false,
    )
    Row(
        // IntrinsicSize.Min sizes this row to the title text, so the bar's
        // fillMaxHeight spans exactly the rendered line(s) — one line for a
        // short title, both when it wraps — instead of floating as a
        // fixed-height stub beside wrapped text.
        modifier = Modifier.height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CalendarBarGap),
    ) {
        if (showColorBar) {
            CalendarColorBar(color = color, modifier = Modifier.fillMaxHeight())
        }
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.glanceBody(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// Shared centred hint for the no-data states (permission denied / provider
// fault): one muted line in place of the agenda.
@Composable
private fun CenteredHint(text: String) =
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

// Preview data only; internal so the dashboard previews draw the same card.
internal val PreviewCalendarSnapshot =
    CalendarSnapshot(
        today = LocalDate.of(2026, 3, 30),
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
