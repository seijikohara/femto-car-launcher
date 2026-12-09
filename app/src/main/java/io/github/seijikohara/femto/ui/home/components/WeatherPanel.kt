package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.weather.DailyForecast
import io.github.seijikohara.femto.data.weather.HourlyForecast
import io.github.seijikohara.femto.data.weather.WeatherCode
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.MaximizePanel
import io.github.seijikohara.femto.ui.common.PanelIconButton
import io.github.seijikohara.femto.ui.common.ScrollEdgeFrame
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.asReading
import io.github.seijikohara.femto.ui.locale.asciiStringResource
import io.github.seijikohara.femto.ui.locale.contentDirection
import io.github.seijikohara.femto.ui.locale.degreesLabel
import io.github.seijikohara.femto.ui.locale.displayDegrees
import io.github.seijikohara.femto.ui.locale.label
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.MirroredIcons
import io.github.seijikohara.femto.ui.theme.Motion
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.theme.attributionCredit
import io.github.seijikohara.femto.ui.theme.bigNumber
import io.github.seijikohara.femto.ui.theme.cardMeta
import io.github.seijikohara.femto.ui.theme.eyebrow
import io.github.seijikohara.femto.ui.theme.weatherDataColors
import io.github.seijikohara.femto.ui.theme.weatherGlyphs
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * Full-screen weather panel, data-graphics first: a hero row (temperature,
 * condition, today's high/low, and a precipitation nowcast), the 24 h
 * temperature curve as the centerpiece, a 7-day outlook drawn as shared-scale
 * temperature range bars, and a 2x2 grid of visual metric tiles (sun arc, wind
 * compass, UV, humidity).
 *
 * Landscape (wider than tall — the reference head unit) puts the daily bars and
 * the tile grid side by side; portrait stacks them. The curve always spans the
 * panel's full width.
 *
 * The panel scrolls as one page; a divider ([io.github.seijikohara.femto.ui.common.ScrollEdgeFrame]) shows at each
 * edge it can still scroll past, so a row sliced by the panel's edge reads as continuing rather than cut off.
 */
@Composable
internal fun WeatherPanel(
    snapshot: WeatherSnapshot,
    temperatureUnit: TemperatureUnit,
    speedUnit: SpeedUnit,
    is24Hour: Boolean,
    onOpenExternal: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    // A tap on the data credit; opens the licences and credits screen.
    onOpenLicenses: () -> Unit = {},
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
) = MaximizePanel(
    title = stringResource(R.string.weather_title),
    onClose = onClose,
    actions = {
        PanelIconButton(
            icon = MirroredIcons.OpenExternal,
            description = stringResource(R.string.weather_open_app),
            onClick = onOpenExternal,
        )
    },
    modifier = modifier,
    hazeState = hazeState,
    glassConfig = glassConfig,
) {
    // Landscape reads wider than tall (the reference head unit is 853x512);
    // portrait (the phone-mount case, 412x915) stacks the two lower sections.
    val portrait = maxHeight > maxWidth
    val scroll = rememberScrollState()
    ScrollEdgeFrame(scroll = scroll, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
        ) {
            // Each region dissolves on a data refresh — keyed on the whole snapshot,
            // so a genuinely new fetch (not a per-frame value) drives the fade. Keyed
            // on the data, they sit inside the scrolling Column rather than around
            // it, which they would otherwise recreate on every refresh, losing the
            // user's scroll position (see Motion.ContentCrossfade).
            Motion.ContentCrossfade(targetState = snapshot, label = "weatherPanelHero") {
                Hero(snapshot = it, temperatureUnit = temperatureUnit, is24Hour = is24Hour)
            }
            if (snapshot.hourly.size >= 2) {
                // Keyed on the hourly DATA (not the snapshot, whose fetchedAt changes
                // every refresh): a periodic refetch with identical hours must not
                // dissolve the settled curve and replay its draw-on.
                Motion.ContentCrossfade(targetState = snapshot.hourly, label = "weatherPanelCurve") {
                    WeatherTempCurve(
                        hourly = it,
                        sunrise = snapshot.sunrise,
                        sunset = snapshot.sunset,
                        temperatureUnit = temperatureUnit,
                        is24Hour = is24Hour,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Motion.ContentCrossfade(targetState = snapshot, label = "weatherPanelDetails") {
                if (portrait) {
                    Column(verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap)) {
                        if (it.daily.isNotEmpty()) DailyRangeList(it, temperatureUnit)
                        WeatherTileGrid(it, speedUnit, is24Hour)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FemtoDimens.ScreenPadding),
                    ) {
                        if (it.daily.isNotEmpty()) {
                            DailyRangeList(it, temperatureUnit, modifier = Modifier.weight(1f))
                        }
                        WeatherTileGrid(it, speedUnit, is24Hour, modifier = Modifier.weight(1f))
                    }
                }
            }
            // CC BY 4.0 credit for the forecast data — MET's terms require visible
            // attribution, a link to the licence, and an indication that the data
            // was adapted (the curve, nowcast and range bars are derived renderings).
            // The text names the adaptation; the tap opens the licences screen,
            // which carries the licence link. Static legal text, not glance content,
            // so attributionCredit's sub-floor size applies (see Type.kt) — the tap
            // target, not the text, grows to the automotive floor, sized to the text
            // and without a ripple, the same treatment as the map credit.
            Box(
                modifier =
                    Modifier
                        .heightIn(min = FemtoDimens.MinTouchTarget)
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            onClickLabel = stringResource(R.string.attribution_open_licenses),
                            role = Role.Button,
                            onClick = onOpenLicenses,
                        ),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = stringResource(R.string.weather_attribution),
                    style = MaterialTheme.typography.attributionCredit(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Hero(
    snapshot: WeatherSnapshot,
    temperatureUnit: TemperatureUnit,
    is24Hour: Boolean,
    modifier: Modifier = Modifier,
) {
    val glyphs = weatherGlyphs()
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                text = temperatureUnit.displayDegrees(snapshot.tempC).asReading(),
                style = MaterialTheme.typography.bigNumber(),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = temperatureUnit.label(),
                style = MaterialTheme.typography.titleLarge.contentDirection(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, start = 2.dp),
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            FemtoIcon(
                imageVector = glyphIconFor(snapshot.code, snapshot.isDay),
                // Decorative: the condition name beneath the glyph is the
                // accessible label, so the icon itself carries none.
                contentDescription = null,
                tint = glyphTintFor(snapshot.code, snapshot.isDay, glyphs),
                modifier = Modifier.size(FemtoDimens.WeatherGlyphHero),
            )
            Text(
                text = stringResource(labelResFor(snapshot.code)),
                style = MaterialTheme.typography.cardMeta(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            snapshot.daily.firstOrNull()?.let { today ->
                Text(
                    text =
                        asciiStringResource(
                            R.string.weather_high_low,
                            temperatureUnit.degreesLabel(today.tempMaxC),
                            temperatureUnit.degreesLabel(today.tempMinC),
                        ),
                    style = MaterialTheme.typography.eyebrow(),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
            NowcastLine(snapshot, is24Hour)
        }
    }
}

// The hero's precipitation callout ("Rain around 14:00 · 60%"), tinted with the
// precipitation blue. Absent entirely on a dry outlook — no placeholder.
@Composable
private fun NowcastLine(
    snapshot: WeatherSnapshot,
    is24Hour: Boolean,
    modifier: Modifier = Modifier,
) {
    val outlook = precipOutlookOrNull(snapshot.hourly) ?: return
    val base =
        when (outlook) {
            is PrecipOutlook.Now -> {
                stringResource(
                    if (outlook.snow) R.string.weather_nowcast_snow_now else R.string.weather_nowcast_rain_now,
                )
            }

            is PrecipOutlook.Upcoming -> {
                stringResource(
                    if (outlook.snow) R.string.weather_nowcast_snow_at else R.string.weather_nowcast_rain_at,
                    forecastHourLabel(outlook.at, is24Hour, LocalLocale.current.platformLocale),
                )
            }
        }
    val text =
        outlook.probabilityPercent
            ?.let { asciiStringResource(R.string.weather_nowcast_probability, base, it) }
            ?: base
    Text(
        text = text,
        style = MaterialTheme.typography.cardMeta(),
        color = weatherDataColors().precipitation,
        modifier = modifier,
        maxLines = 1,
    )
}

// Fixed label columns in the daily rows so the bars align into one shared
// chart: weekday / glyph / low / bar / high / probability badge.
private val DailyTempLabelWidth = 40.dp

// The narrowest the daily list's weekday column gets: three letters of a short weekday.
private val DailyWeekdayMinWidth = 44.dp

/**
 * Return the width of the daily list's weekday column: the widest of the seven weekdays [locale] writes in [style],
 * and at least [DailyWeekdayMinWidth]. Measured once per locale and style, and the same for every row, so the
 * columns of the list stay aligned. A language without a short weekday form (Arabic writes the full name) needs more
 * than three letters' room.
 */
@Composable
private fun weekdayColumnWidth(
    locale: Locale,
    style: androidx.compose.ui.text.TextStyle,
): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(locale, style, density) {
        val widest =
            DayOfWeek.entries.maxOf { day ->
                measurer.measure(day.getDisplayName(TextStyle.SHORT, locale), style, maxLines = 1).size.width
            }
        with(density) { widest.toDp() }.coerceAtLeast(DailyWeekdayMinWidth)
    }
}

private val DailyBadgeWidth = 40.dp
private val DailyBarHeight = 6.dp

// Probability below this is noise at a glance; the curve carries the detail.
private const val PRECIP_BADGE_MIN_PERCENT = 30

// A flat week (every day at one temperature) still needs a scale to divide by.
private const val MIN_WEEK_SPAN_C = 1.0

/**
 * The one week-wide scale every daily range bar is drawn on, so relative warmth
 * compares down the column: from the week's lowest minimum across a [span] of at
 * least [MIN_WEEK_SPAN_C] degrees Celsius.
 */
internal data class WeekTempScale(
    val min: Double,
    val span: Double,
) {
    /** Return where [tempC] sits on the scale, clamped to the bar's 0..1. */
    fun fractionOf(tempC: Double): Float = ((tempC - min) / span).toFloat().coerceIn(0f, 1f)
}

/** Return the scale spanning [daily], or null when there is no day to span. */
internal fun weekTempScaleOrNull(daily: List<DailyForecast>): WeekTempScale? =
    daily.minOfOrNull { it.tempMinC }?.let { weekMin ->
        WeekTempScale(min = weekMin, span = (daily.maxOf { it.tempMaxC } - weekMin).coerceAtLeast(MIN_WEEK_SPAN_C))
    }

/**
 * The 7-day outlook as shared-scale temperature range bars: each day's min→max
 * spans a bar coloured by the temperature ramp, all rows on one week-wide
 * scale so relative warmth is comparable down the column. The current day
 * carries a dot at the present temperature; wet days a probability badge.
 */
@Composable
private fun DailyRangeList(
    snapshot: WeatherSnapshot,
    temperatureUnit: TemperatureUnit,
    modifier: Modifier = Modifier,
) {
    val daily = snapshot.daily
    val glyphs = weatherGlyphs()
    val dataColors = weatherDataColors()
    // Read the platform Locale through LocalLocale rather than Locale.getDefault():
    // the latter does not read observable Compose state, so the weekday labels
    // would not recompose if the user changes the system locale mid-session.
    val locale = LocalLocale.current.platformLocale
    val scale = weekTempScaleOrNull(daily) ?: return
    val weekdayStyle = MaterialTheme.typography.titleMedium
    val weekdayWidth = weekdayColumnWidth(locale, weekdayStyle)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        daily.forEachIndexed { index, day ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale),
                    style = weekdayStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.width(weekdayWidth),
                    maxLines = 1,
                )
                FemtoIcon(
                    imageVector = glyphIconFor(day.code, isDay = true),
                    contentDescription = stringResource(labelResFor(day.code)),
                    tint = glyphTintFor(day.code, isDay = true, glyphs),
                    modifier = Modifier.size(FemtoDimens.WeatherGlyphLarge),
                )
                Text(
                    text = temperatureUnit.degreesLabel(day.tempMinC),
                    style = MaterialTheme.typography.cardMeta(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(DailyTempLabelWidth),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                )
                DailyRangeBar(
                    day = day,
                    scale = scale,
                    // The current day anchors "you are here" on the shared scale.
                    currentTempC = snapshot.tempC.takeIf { index == 0 },
                    modifier = Modifier.weight(1f).height(DailyBarHeight),
                )
                Text(
                    text = temperatureUnit.degreesLabel(day.tempMaxC),
                    style = MaterialTheme.typography.cardMeta(),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.width(DailyTempLabelWidth),
                    maxLines = 1,
                )
                val probability = day.precipitationProbabilityPercent
                if (probability != null && probability >= PRECIP_BADGE_MIN_PERCENT) {
                    Text(
                        text = "$probability%",
                        style = MaterialTheme.typography.cardMeta(),
                        color = dataColors.precipitation,
                        modifier = Modifier.width(DailyBadgeWidth),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                    )
                } else {
                    Spacer(modifier = Modifier.width(DailyBadgeWidth))
                }
            }
        }
    }
}

@Composable
private fun DailyRangeBar(
    day: DailyForecast,
    scale: WeekTempScale,
    currentTempC: Double?,
    modifier: Modifier = Modifier,
) {
    val dataColors = weatherDataColors()
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val dotColor = MaterialTheme.colorScheme.onSurface
    Canvas(modifier = modifier) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(trackColor, cornerRadius = radius)
        val startFraction = scale.fractionOf(day.tempMinC)
        val endFraction = scale.fractionOf(day.tempMaxC)
        // Keep at least a pill's length visible, shifting it back inside the
        // track when the day sits at the week's hot edge (Canvas does not clip,
        // so an overshoot would paint into the neighbouring label).
        val minLength = size.height
        val endX = (endFraction * size.width).coerceAtLeast(minLength)
        val startX = (startFraction * size.width).coerceAtMost(endX - minLength)
        drawRoundRect(
            brush =
                Brush.horizontalGradient(
                    colors =
                        listOf(
                            tempColorAt(dataColors.tempStops, day.tempMinC.toFloat()),
                            tempColorAt(dataColors.tempStops, day.tempMaxC.toFloat()),
                        ),
                    startX = startX,
                    endX = endX,
                ),
            topLeft = Offset(startX, 0f),
            size = Size(endX - startX, size.height),
            cornerRadius = radius,
        )
        currentTempC?.let { current ->
            val fraction = scale.fractionOf(current)
            drawCircle(dotColor, radius = size.height * 0.66f, center = Offset(fraction * size.width, size.height / 2f))
        }
    }
}

@PreviewLightDark
@androidx.compose.ui.tooling.preview.Preview(name = "Weather panel · head unit", widthDp = 805, heightDp = 400)
@androidx.compose.ui.tooling.preview.Preview(name = "Weather panel · portrait", widthDp = 364, heightDp = 700)
@Composable
private fun WeatherPanelPreview() {
    FemtoTheme {
        WeatherPanel(
            snapshot =
                WeatherSnapshot(
                    tempC = 18.0,
                    code = WeatherCode.CLEAR,
                    windMs = 2.6667,
                    windDirectionDeg = 225.0,
                    humidityPercent = 58,
                    uvIndex = 4.0,
                    isDay = true,
                    sunrise = LocalTime.of(5, 42),
                    sunset = LocalTime.of(19, 14),
                    hourly =
                        listOf(
                            HourlyForecast(LocalTime.of(12, 0), 19.0, WeatherCode.CLEAR),
                            HourlyForecast(LocalTime.of(13, 0), 20.0, WeatherCode.CLEAR),
                            HourlyForecast(LocalTime.of(14, 0), 21.0, WeatherCode.PARTLY_CLOUDY),
                            HourlyForecast(LocalTime.of(15, 0), 21.0, WeatherCode.PARTLY_CLOUDY),
                            HourlyForecast(LocalTime.of(16, 0), 20.0, WeatherCode.CLOUDY),
                            HourlyForecast(LocalTime.of(17, 0), 18.0, WeatherCode.CLOUDY, 0.4, 45),
                            HourlyForecast(LocalTime.of(18, 0), 16.0, WeatherCode.RAIN, 1.2, 70),
                            HourlyForecast(LocalTime.of(19, 0), 15.0, WeatherCode.RAIN, 0.8, 60),
                            HourlyForecast(LocalTime.of(20, 0), 14.0, WeatherCode.CLOUDY),
                            HourlyForecast(LocalTime.of(21, 0), 13.0, WeatherCode.CLEAR),
                            HourlyForecast(LocalTime.of(22, 0), 13.0, WeatherCode.CLEAR),
                            HourlyForecast(LocalTime.of(23, 0), 12.0, WeatherCode.CLEAR),
                        ),
                    daily =
                        listOf(
                            DailyForecast(LocalDate.of(2026, 5, 1), 22.0, 14.0, WeatherCode.CLEAR),
                            DailyForecast(LocalDate.of(2026, 5, 2), 23.0, 15.0, WeatherCode.PARTLY_CLOUDY),
                            DailyForecast(LocalDate.of(2026, 5, 3), 21.0, 14.0, WeatherCode.RAIN, 65),
                            DailyForecast(LocalDate.of(2026, 5, 4), 20.0, 13.0, WeatherCode.CLOUDY),
                            DailyForecast(LocalDate.of(2026, 5, 5), 22.0, 14.0, WeatherCode.CLEAR),
                            DailyForecast(LocalDate.of(2026, 5, 6), 18.0, 12.0, WeatherCode.RAIN_SHOWERS, 75),
                            DailyForecast(LocalDate.of(2026, 5, 7), 21.0, 13.0, WeatherCode.PARTLY_CLOUDY),
                        ),
                    fetchedAt = Instant.now(),
                ),
            temperatureUnit = TemperatureUnit.CELSIUS,
            speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
            is24Hour = true,
            onOpenExternal = {},
            onClose = {},
        )
    }
}
