package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.Cloud
import com.composables.icons.lucide.Droplet
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Umbrella
import com.composables.icons.lucide.Wind
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.weather.HourlyForecast
import io.github.seijikohara.femto.data.weather.WeatherCode
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.data.weather.isStale
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.GlassSurface
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.asReading
import io.github.seijikohara.femto.ui.locale.degreesLabel
import io.github.seijikohara.femto.ui.locale.displayDegrees
import io.github.seijikohara.femto.ui.locale.label
import io.github.seijikohara.femto.ui.locale.precipitationDryThresholdMm
import io.github.seijikohara.femto.ui.locale.precipitationUnitLabel
import io.github.seijikohara.femto.ui.locale.precipitationValueLabel
import io.github.seijikohara.femto.ui.locale.windUnitLabel
import io.github.seijikohara.femto.ui.locale.windValue
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.FitText
import io.github.seijikohara.femto.ui.theme.Motion
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.theme.cardMeta
import io.github.seijikohara.femto.ui.theme.dashboardHeroNumber
import io.github.seijikohara.femto.ui.theme.eyebrow
import io.github.seijikohara.femto.ui.theme.glanceCaption
import io.github.seijikohara.femto.ui.theme.lineBoxHeight
import io.github.seijikohara.femto.ui.theme.normalWeight
import io.github.seijikohara.femto.ui.theme.rememberSharedFitStyle
import io.github.seijikohara.femto.ui.theme.singleLineBox
import io.github.seijikohara.femto.ui.theme.weatherGlyphs
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

// The card's surface, whatever its state: the layout tests measure what the
// state dissolve's layer hands the content against it.
internal const val WEATHER_CARD_TAG = "weather-card"

/**
 * Weather card. Three vertical sections stacked on the
 * [FemtoDimens.CardSectionGapCompact] rhythm:
 *
 *  1. Head — big temperature + a hero per-condition glyph. Fixed at the top.
 *  2. Metrics — Feels / Wind / Humid row. Fixed below the head.
 *  3. Forecast — hourly chips in a 3-column grid, one [ForecastRow] per grid
 *     row, in a vertically scrollable region beneath the fixed head and metrics
 *     that ends on a whole row ([WholeRowScrollColumn]). Every hour renders;
 *     overflow scrolls rather than being dropped. Left to size itself, the card
 *     shows [FORECAST_GLANCE_ROWS] rows; given a taller height, it shows as many
 *     whole rows as fit.
 *
 * Typography and spacing originated in the `.weather-card` rules of the
 * retired dashboard-v2 design mockup — the same intentional relaxation of
 * the dashboard's body-size floor ([FemtoDimens.MinBodyTextSize]) as
 * [CalendarCard] applies here.
 */
@Composable
internal fun WeatherCard(
    snapshot: WeatherSnapshot?,
    temperatureUnit: TemperatureUnit,
    speedUnit: SpeedUnit,
    is24Hour: Boolean,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
) = GlassSurface(
    hazeState = hazeState,
    glassConfig = glassConfig,
    // glassChrome clips to the rounded shape (keeping the ripple inside) and
    // paints the frosted-glass backdrop over the map; the maximize tap lives on
    // the whole populated card (ExpandableCardBody).
    modifier = modifier.testTag(WEATHER_CARD_TAG),
) {
    // The card dissolves between its data and its empty state, and only then: a
    // refresh stays in the data layer, whose head and metrics dissolve on their
    // own and whose forecast keeps its scroll state.
    Motion.ContentCrossfade(
        targetState = snapshot,
        label = "weatherCardState",
        contentKey = { it != null },
        // The caller's minimum reaches every state, so the card fills the height
        // the dashboard gives it whatever it shows.
        propagateMinConstraints = true,
    ) { shown ->
        if (shown != null) {
            // During a refresh outage the repository serves the same cached snapshot
            // (identical fetchedAt, conflated by the StateFlow), so the card ages it
            // locally: past WEATHER_STALE_THRESHOLD it surfaces an "as of HH:mm"
            // caption rather than presenting hours-old data as current.
            val asOf =
                if (rememberWeatherFresh(shown)) {
                    null
                } else {
                    stringResource(
                        R.string.weather_as_of,
                        asOfTimeLabel(shown.fetchedAt, is24Hour, LocalLocale.current.platformLocale),
                    )
                }
            // In the data layer, which the card's dissolve keys on there being data,
            // not on the snapshot: a refresh keeps the user's forecast scroll
            // position, and only a pass through the empty state resets it.
            WeatherData(shown, asOf, temperatureUnit, speedUnit, is24Hour, onExpand)
        } else {
            EmptyState()
        }
    }
}

// How many forecast rows the card shows when left to size itself: the next 12
// hours, a glance ahead. The rest of the day scrolls, and the full-screen panel
// has the whole forecast.
internal const val FORECAST_GLANCE_ROWS = 4

// The data state's content: the head and metrics over the scrolling forecast.
// The forecast's hour labels share one size fitted to a chip's width, which comes
// from the card's width here: the forecast rows are the scrolling column's own
// children, so no layout between them can measure it.
@Composable
private fun WeatherData(
    snapshot: WeatherSnapshot,
    asOf: String?,
    temperatureUnit: TemperatureUnit,
    speedUnit: SpeedUnit,
    is24Hour: Boolean,
    onExpand: () -> Unit,
) = BoxWithConstraints(propagateMinConstraints = true) {
    val bodyWidthPx = with(LocalDensity.current) { cardBodyWidthPx(constraints.maxWidth) }
    ExpandableCardBody(
        expandLabel = stringResource(R.string.weather_expand),
        onExpand = onExpand,
        head = {
            // Head and Metrics each dissolve independently on a data refresh
            // (keyed on the whole snapshot, so a genuinely new fetch — not a
            // per-frame value — drives the fade); kept as two separate Crossfade
            // nodes rather than one wrapping both. Keyed on the data, they stop
            // above the scrolling forecast, which they would otherwise recreate on
            // every refresh (see Motion.ContentCrossfade).
            Motion.ContentCrossfade(targetState = snapshot, label = "weatherHead") { current ->
                Head(current, temperatureUnit, asOf)
            }
            Motion.ContentCrossfade(targetState = snapshot, label = "weatherMetrics") { current ->
                Metrics(current, temperatureUnit, speedUnit)
            }
        },
        preferredRows = FORECAST_GLANCE_ROWS,
    ) {
        // The hourly forecast scrolls beneath the fixed hero.
        ForecastRows(snapshot.hourly, snapshot.sunrise, snapshot.sunset, temperatureUnit, is24Hour, bodyWidthPx)
    }
}

/**
 * A measured-only sample of the weather card's data state at [FORECAST_GLANCE_ROWS] forecast rows: the same content
 * the card draws for data ([WeatherData]: the inset, the head with its metrics, the gap and the rows), over a
 * placeholder forecast of exactly that many rows. The head carries the stale "as of" caption, its tallest form, so the
 * glance rows still fit whole once the data goes stale, and the card's height does not change when it does: a fresh
 * head leaves that one line's height blank below the rows. The dashboard measures it at the weather card's width to
 * learn the height the card takes at a glance, whatever state the card is in, and never places it, so it is neither
 * drawn nor hit-testable; its semantics are cleared, so no screen reader finds it either. The values do not matter:
 * every line of the head, the metrics and the chips is one line of a fixed line height.
 */
@Composable
internal fun WeatherHeightSample(
    temperatureUnit: TemperatureUnit,
    speedUnit: SpeedUnit,
    is24Hour: Boolean,
    modifier: Modifier = Modifier,
) = Box(modifier = modifier.clearAndSetSemantics {}) {
    val asOf =
        stringResource(
            R.string.weather_as_of,
            asOfTimeLabel(SampleWeatherSnapshot.fetchedAt, is24Hour, LocalLocale.current.platformLocale),
        )
    WeatherData(SampleWeatherSnapshot, asOf, temperatureUnit, speedUnit, is24Hour, onExpand = {})
}

// The height sample's data: FORECAST_GLANCE_ROWS full rows of hours.
private val SampleWeatherSnapshot =
    WeatherSnapshot(
        tempC = 20.0,
        code = WeatherCode.CLEAR,
        windMs = 0.0,
        humidityPercent = 50,
        uvIndex = null,
        isDay = true,
        sunrise = null,
        sunset = null,
        hourly =
            List(FORECAST_GLANCE_ROWS * FORECAST_COLUMNS) { hour ->
                HourlyForecast(LocalTime.of(SAMPLE_FIRST_HOUR + hour, 0), 20.0, WeatherCode.CLEAR)
            },
        daily = emptyList(),
        fetchedAt = Instant.EPOCH,
    )

// Two-digit hours, the widest a 24-hour label gets.
private const val SAMPLE_FIRST_HOUR = 10

/**
 * Re-evaluate [snapshot] freshness on a tick so the card surfaces an "as of"
 * caption once the data ages past [WEATHER_STALE_THRESHOLD] during an outage.
 * The cached snapshot's `fetchedAt` does not change while the repository keeps
 * serving it (and the StateFlow conflates the identical value), so without this
 * local tick the card would show hours-old data as current. Once stale, the
 * loop stops until a new snapshot.
 */
@Composable
private fun rememberWeatherFresh(snapshot: WeatherSnapshot): Boolean =
    produceState(initialValue = !snapshot.isStale(Instant.now()), snapshot) {
        while (value) {
            delay(STALE_RECHECK_INTERVAL_MS)
            value = !snapshot.isStale(Instant.now())
        }
    }.value

// Cadence of the staleness re-check; the threshold is an hour, so a minute's
// granularity flips the caption within a minute of crossing it.
private const val STALE_RECHECK_INTERVAL_MS = 60_000L

/**
 * What the PRECIP slot has to report, resolved from the snapshot before any
 * formatting. Keeping it a type rather than a formatted string is what lets the
 * unit suffix follow the data — inferring "is this a quantity?" from the
 * rendered characters coupled the two and broke on an empty string.
 */
internal sealed interface PrecipReading {
    /** MET's probability, published only inside its Nordic model domain. */
    data class Chance(
        val percent: Int,
    ) : PrecipReading

    /**
     * Forecast millimetres, at or above the display unit's dry cut-off
     * ([precipitationDryThresholdMm]). Always millimetres — the provider's unit —
     * with the conversion left to the formatting site.
     */
    data class Amount(
        val mm: Double,
    ) : PrecipReading

    /** An amount below the threshold: reported in words, not as a number. */
    data object Dry : PrecipReading

    /** Neither field present — the reading is missing, not zero. */
    data object Unknown : PrecipReading
}

// Chance first where MET publishes it: a probability answers the driver's
// question better than a quantity. Everywhere else the global model's amount is
// the only reading there is. [speedUnit] settles the dry cut-off, which tracks
// the unit the amount will be printed in.
internal fun precipReading(
    snapshot: WeatherSnapshot,
    speedUnit: SpeedUnit,
): PrecipReading {
    snapshot.precipitationProbabilityPercent?.let { return PrecipReading.Chance(it) }
    val mm = snapshot.precipitationMm ?: return PrecipReading.Unknown
    return if (mm < precipitationDryThresholdMm(speedUnit)) PrecipReading.Dry else PrecipReading.Amount(mm)
}

// "as of" needs minute precision, so it takes the clock's formatter rather than
// the forecast's hour-only one.
private fun asOfTimeLabel(
    fetchedAt: Instant,
    is24Hour: Boolean,
    locale: Locale,
): String =
    fetchedAt
        .atZone(ZoneId.systemDefault())
        .toLocalTime()
        .format(clockTimeFormatter(is24Hour, locale))

@Composable
private fun Head(
    snapshot: WeatherSnapshot,
    temperatureUnit: TemperatureUnit,
    asOfLabel: String?,
) {
    val tempLabel = temperatureUnit.displayDegrees(snapshot.tempC).asReading()
    val glyphs = weatherGlyphs()
    val tempStyle = MaterialTheme.typography.dashboardHeroNumber()
    Column(modifier = Modifier.fillMaxWidth()) {
        // Stale-data eyebrow: only present once the snapshot ages past the
        // staleness threshold, so fresh readings carry no extra chrome.
        if (asOfLabel != null) {
            Text(
                text = asOfLabel,
                style = MaterialTheme.typography.eyebrow(fontWeight = MaterialTheme.typography.normalWeight),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        // Big temperature on the left, the hero condition glyph beside it on the
        // right; SpaceBetween balances the two across the card width. The glyph is a
        // sibling of the temperature (not of the whole head column), so it centres on
        // the temperature's clamped slot whether or not the stale eyebrow is present —
        // the temperature keeps its ink on the shared hero line with the calendar day
        // and the clock, and the glyph centres on that line (see CalendarCard.Head /
        // ClockOverlay).
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Temperature value + the dimmed scale (°C / °F) trailing it on the
            // value's baseline — the shared dashboard value/unit treatment; the 4dp
            // gap replaces the old top/start superscript padding.
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // Clamped to its own lineHeight (singleLineBox): without this, the
                // platform's default font padding inflates the hero numeral's measured
                // height well past its nominal line box (55px vs. 42px at this size).
                // Keeping the head compact leaves the scrollable forecast below a
                // taller viewport, so more hours show before it needs to scroll.
                Text(
                    text = tempLabel,
                    style = tempStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.singleLineBox(tempStyle).alignByBaseline(),
                )
                UnitSuffix(temperatureUnit.label(), modifier = Modifier.alignByBaseline())
            }
            FemtoIcon(
                imageVector = glyphIconFor(snapshot.code, snapshot.isDay),
                contentDescription = stringResource(labelResFor(snapshot.code)),
                tint = glyphTintFor(snapshot.code, snapshot.isDay, glyphs),
                // Sized to the temperature's line box (not a fixed dp), so it tracks
                // the digits under the user's font-size setting. Smaller than the
                // maximized panel's FemtoDimens.WeatherGlyphHero.
                modifier = Modifier.size(lineBoxHeight(tempStyle)),
            )
        }
    }
}

// Feels / Wind / Humidity below the head, as three centred icon-over-value
// columns sharing the row evenly (weight) so each reading gets a full cell rather
// than crowding inline — the wind value needs the width on the narrow card. Each
// label rides its glyph's content description.
@Composable
private fun Metrics(
    snapshot: WeatherSnapshot,
    temperatureUnit: TemperatureUnit,
    speedUnit: SpeedUnit,
) {
    val humidityLabel = snapshot.humidityPercent?.let { "$it%" } ?: MISSING_VALUE
    // Precipitation for the hour ahead. This slot used to show a "feels like"
    // temperature, but MET publishes no apparent temperature and the card simply
    // repeated the air temperature — a second reading that could never differ from
    // the one above it.
    //
    // Probability first, amount as the fallback: MET publishes
    // probability_of_precipitation only inside its Nordic model domain (verified
    // absent for Tokyo, London and San Francisco), so keying the slot on it alone
    // left most of the world reading a permanent em dash. The amount comes from the
    // global model, so somewhere in the world always has a value to show.
    // Decide WHAT the slot reports before deciding how it reads, so the unit below
    // follows the data rather than being inferred from the rendered characters.
    val precip = precipReading(snapshot, speedUnit)
    val precipLabel =
        when (precip) {
            is PrecipReading.Chance -> "${precip.percent}%"
            is PrecipReading.Amount -> precipitationValueLabel(precip.mm, speedUnit)
            PrecipReading.Dry -> stringResource(R.string.weather_precip_none)
            PrecipReading.Unknown -> MISSING_VALUE
        }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Metric(
            icon = Lucide.Umbrella,
            label = stringResource(R.string.weather_metric_precip),
            value = precipLabel,
            modifier = Modifier.weight(1f),
            // The unit rides a measured amount only: a chance carries its own "%",
            // and "None" / the em dash are words, not quantities.
            unit = if (precip is PrecipReading.Amount) precipitationUnitLabel(speedUnit) else null,
        )
        Metric(
            icon = Lucide.Wind,
            label = stringResource(R.string.weather_metric_wind),
            value = "${windValue(snapshot.windMs, speedUnit)}",
            modifier = Modifier.weight(1f),
            unit = windUnitLabel(speedUnit),
        )
        Metric(
            icon = Lucide.Droplet,
            label = stringResource(R.string.weather_metric_humidity),
            value = humidityLabel,
            modifier = Modifier.weight(1f),
        )
    }
}

// One metric as a centred icon-over-value column. A worded [unit] (wind,
// precipitation) trails the value as a dimmed suffix; the bare "%" (humidity)
// value passes no unit and stays tight to the number.
//
// The reading is one auto-shrinking line rather than a value and a unit side by
// side in a Row. Three metrics split the narrow card evenly, so a cell is about
// 41dp on the 853x512 reference and less on the 800x480 floor — and a Row
// measures its children in order, handing the value the width it asks for and
// clipping the unit out of the remainder. "12.4 mm" measured 48dp against that
// 41dp cell and printed as "12.4 m": a plausible wrong unit rather than visibly
// broken text. Measured together, the pair shrinks instead.
@Composable
private fun Metric(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
) = Column(
    modifier = modifier,
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(3.dp),
) {
    FemtoIcon(
        imageVector = icon,
        contentDescription = label,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(16.dp),
    )
    FitText(
        text = valueWithUnit(value, unit),
        style =
            MaterialTheme.typography.glanceCaption(
                base = MaterialTheme.typography.cardMeta(),
                fontWeight = MaterialTheme.typography.normalWeight,
            ),
        color = MaterialTheme.colorScheme.onSurface,
        // Glance metadata already sits below the body floor by design
        // (AGENTS.md#automotive-overrides); this is how far the safety valve may
        // go before the reading ellipsizes instead, matching the forecast chip.
        minFontSize = FemtoDimens.TextXs,
    )
}

// The forecast lays its hours out three to a row (left-to-right, then
// top-to-bottom). Three keeps the chips legible even on the narrow head-unit
// card; the card's scrolling forecast region holds every row, so the source
// hourly list is never pre-truncated here: the card shows FORECAST_GLANCE_ROWS
// at rest, or as many as a taller card fits, and the rest scrolls.
private const val FORECAST_COLUMNS = 3

// The forecast hours as [ForecastRow]s, each row one row of the card's scrolling
// column, with one size for every hour label in the card. A chip gets a third of
// the narrow card ([bodyWidthPx], the width the card body leaves its rows), so
// the labels shrink, and the widest decides: the 12-hour "午後10時" or "오후 10시"
// runs a figure wider than "午後9時", and sized alone it would settle a step
// smaller than the hour beside it (see rememberSharedFitStyle).
@Composable
private fun ForecastRows(
    hourly: List<HourlyForecast>,
    sunrise: LocalTime?,
    sunset: LocalTime?,
    temperatureUnit: TemperatureUnit,
    is24Hour: Boolean,
    bodyWidthPx: Int,
) {
    val locale = LocalLocale.current.platformLocale
    val labels = remember(hourly, is24Hour, locale) { hourly.map { forecastHourLabel(it.time, is24Hour, locale) } }
    val baseStyle = MaterialTheme.typography.eyebrow(fontWeight = MaterialTheme.typography.normalWeight)
    val gapPx = with(LocalDensity.current) { FemtoDimens.ForecastChipGap.roundToPx() }
    // A chip's width as the Row's weights hand it out, rounded down so the
    // narrower of two neighbours still fits.
    val chipWidthPx = (bodyWidthPx - gapPx * (FORECAST_COLUMNS - 1)) / FORECAST_COLUMNS
    val labelStyle = rememberSharedFitStyle(labels, baseStyle, chipWidthPx, ForecastLabelMinSize)
    hourly.zip(labels).chunked(FORECAST_COLUMNS).forEach { rowHours ->
        ForecastRow(rowHours, labelStyle, sunrise, sunset, temperatureUnit)
    }
}

// Glance metadata already sits below the body floor by design
// (AGENTS.md#automotive-overrides); this is how far an hour label may shrink
// before it ellipsizes instead.
private val ForecastLabelMinSize = FemtoDimens.TextXs

// One forecast row: up to [FORECAST_COLUMNS] hour chips, each paired with its
// label, padded with spacers on a short final row so the columns stay aligned.
@Composable
private fun ForecastRow(
    rowHours: List<Pair<HourlyForecast, String>>,
    labelStyle: TextStyle,
    sunrise: LocalTime?,
    sunset: LocalTime?,
    temperatureUnit: TemperatureUnit,
) {
    Row(
        // The row's lowest marks are the temperatures, ASCII digits on their
        // baseline: the card may end there and clip the blank below them.
        modifier = Modifier.fillMaxWidth().keepWholeToLastBaseline(),
        horizontalArrangement = Arrangement.spacedBy(FemtoDimens.ForecastChipGap),
    ) {
        rowHours.forEach { (hour, label) ->
            ForecastChip(
                hour,
                label,
                labelStyle,
                sunrise,
                sunset,
                temperatureUnit,
                modifier = Modifier.weight(1f),
            )
        }
        repeat(FORECAST_COLUMNS - rowHours.size) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun ForecastChip(
    forecast: HourlyForecast,
    label: String,
    labelStyle: TextStyle,
    sunrise: LocalTime?,
    sunset: LocalTime?,
    temperatureUnit: TemperatureUnit,
    modifier: Modifier = Modifier,
) {
    val glyphs = weatherGlyphs()
    val isDay = isDaylight(forecast.time, sunrise, sunset)
    // No cell background — the forecast reads as clean translucent columns on the
    // card's glass, consistent with the frameless overlays (an opaque chip box
    // popped as a solid panel inside the glass). No side padding: the label
    // takes the chip's whole width, and ForecastChipGap already parts the chips.
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // The shared size (ForecastRows) as its own floor, so the label renders at
        // exactly that size; a label too wide there ellipsizes.
        FitText(
            text = label,
            style = labelStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            minFontSize = labelStyle.fontSize,
        )
        FemtoIcon(
            imageVector = glyphIconFor(forecast.code, isDay),
            // Named rather than null: the glyph carries the only rain / snow /
            // thunder distinction in the chip, so a null description would drop it
            // from the reading entirely.
            contentDescription = stringResource(labelResFor(forecast.code)),
            tint = glyphTintFor(forecast.code, isDay, glyphs),
            modifier = Modifier.size(FemtoDimens.WeatherGlyphSmall),
        )
        Text(
            text = temperatureUnit.degreesLabel(forecast.tempC),
            style =
                MaterialTheme.typography.glanceCaption(
                    base = MaterialTheme.typography.bodyMedium,
                    fontWeight = MaterialTheme.typography.normalWeight,
                    lineHeight = 15.sp,
                ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

// Sizes to the glyph and centres in any height the card is given beyond it.
@Composable
private fun EmptyState() =
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        // The cold-start window reads as an error when shown as text. Per the
        // spec the empty state is an icon-only placeholder with no error copy;
        // the unavailable string moves to contentDescription so TalkBack still
        // announces the state.
        FemtoIcon(
            imageVector = Lucide.Cloud,
            contentDescription = stringResource(R.string.weather_unavailable),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
    }

// Sized to the head-unit binding: each top-row card is ~165 x 207 dp (half the
// info pane on the 853 x 512 dp / 5:3 projection).
@PreviewLightDark
@Preview(name = "Weather card", widthDp = 165, heightDp = 207)
@Composable
private fun WeatherCardPreview() {
    FemtoTheme {
        WeatherCard(
            snapshot =
                WeatherSnapshot(
                    tempC = 13.0,
                    code = WeatherCode.CLOUDY,
                    windMs = 3.0556,
                    humidityPercent = 58,
                    uvIndex = 3.0,
                    isDay = true,
                    sunrise = LocalTime.of(6, 0),
                    sunset = LocalTime.of(18, 0),
                    hourly =
                        listOf(
                            HourlyForecast(LocalTime.of(9, 0), 14.0, WeatherCode.CLEAR),
                            HourlyForecast(LocalTime.of(10, 0), 16.0, WeatherCode.CLEAR),
                            HourlyForecast(LocalTime.of(11, 0), 17.0, WeatherCode.PARTLY_CLOUDY),
                        ),
                    daily = emptyList(),
                    fetchedAt = Instant.now(),
                ),
            temperatureUnit = TemperatureUnit.CELSIUS,
            speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
            is24Hour = true,
            onExpand = {},
        )
    }
}
