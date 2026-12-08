package io.github.seijikohara.femto.data.weather

import android.location.Location
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

// The maximize panel draws a 24 h temperature curve and a 7-day outlook;
// the compact card caps its own display shorter (see WeatherCard).
private const val FORECAST_DAYS = 7
private const val HOURLY_SLICE_LENGTH = 24
private const val NOON_HOUR = 12

/**
 * Map this Locationforecast response to the weather card's snapshot, or return
 * null when the first entry or its air temperature is missing. [zone] groups the
 * hours and days by the local calendar; [now] dates the sun times, and
 * [fetchedAt] stamps [WeatherSnapshot.fetchedAt] (an answer the disk cache
 * served is older than [now]).
 */
internal fun MetForecast.toSnapshot(
    location: Location,
    zone: ZoneId,
    now: Instant,
    fetchedAt: Instant = now,
): WeatherSnapshot? {
    val first = properties.timeseries.firstOrNull() ?: return null
    val instant = first.data.instant.details
    val temp = instant.airTemperature ?: return null
    val symbol = symbolCode(first.data.next1Hours, first.data.next6Hours)
    val sun = SunCalculator.compute(location.latitude, location.longitude, now.atZone(zone).toLocalDate(), zone)
    return WeatherSnapshot(
        tempC = temp,
        code = WeatherCode.fromMetSymbol(symbol),
        windMs = instant.windSpeed ?: 0.0,
        windDirectionDeg = instant.windFromDirection,
        humidityPercent = instant.relativeHumidity?.roundToInt(),
        precipitationProbabilityPercent = first.data.oneHourProbability(),
        // The amount also comes from the 1-hour block only, for the reason on [oneHourProbability].
        precipitationMm = first.data.next1Hours
            ?.details
            ?.precipitationAmount,
        uvIndex = instant.ultravioletIndexClearSky,
        // Day unless the symbol explicitly carries the _night suffix
        // (_day / _polartwilight / no suffix all read as day).
        isDay = symbol?.endsWith("_night") != true,
        sunrise = sun.sunrise,
        sunset = sun.sunset,
        hourly = hourlySlice(properties.timeseries, zone),
        daily = dailyForecasts(properties.timeseries, zone),
        fetchedAt = fetchedAt,
    )
}

// The first symbol code among [period], in the caller's order of preference:
// the current conditions prefer the 1-hour block, a day's midday entry the
// 6-hour block.
private fun symbolCode(vararg period: MetForecast.Period?): String? =
    period.firstNotNullOfOrNull { it?.summary?.symbolCode }

// The hour ahead, from the 1-hour block only: a 6-hour block would
// answer a different question (the chance somewhere in the next six
// hours) under the same label. Absent on the far tail, so null-safe.
//
// The probability is Nordic-domain only — MET's global model omits it
// entirely, so it stays null for most of the world and the card reads
// the amount instead.
private fun MetForecast.EntryData.oneHourProbability(): Int? =
    next1Hours
        ?.details
        ?.probabilityOfPrecipitation
        ?.roundToInt()

// The first HOURLY_SLICE_LENGTH hourly-resolution entries (those carrying a
// next_1_hours block) starting at the current hour — Locationforecast emits
// them oldest-first from "now".
internal fun hourlySlice(
    timeseries: List<MetForecast.Timeseries>,
    zone: ZoneId,
): List<HourlyForecast> =
    timeseries
        .asSequence()
        .filter { it.data.next1Hours != null }
        .mapNotNull { entry ->
            val time = parseInstant(entry.time)?.atZone(zone)?.toLocalTime() ?: return@mapNotNull null
            val temp = entry.data.instant.details.airTemperature ?: return@mapNotNull null
            val hour = entry.data.next1Hours
            HourlyForecast(
                time = time,
                tempC = temp,
                code = WeatherCode.fromMetSymbol(hour?.summary?.symbolCode),
                precipitationMm = hour?.details?.precipitationAmount,
                precipitationProbabilityPercent = entry.data.oneHourProbability(),
            )
            // take AFTER the mapping, so an entry dropped for a missing
            // temperature or unparseable time doesn't silently shorten the
            // 24 h window it was counted against.
        }.take(HOURLY_SLICE_LENGTH)
        .toList()

// Aggregate the timeseries into FORECAST_DAYS local days: max/min of the
// instant air temperatures, and a representative symbol from the entry nearest
// local noon. MET gives instant points, not pre-summarised days.
internal fun dailyForecasts(
    timeseries: List<MetForecast.Timeseries>,
    zone: ZoneId,
): List<DailyForecast> =
    timeseries
        .groupBy { parseInstant(it.time)?.atZone(zone)?.toLocalDate() }
        .entries
        .mapNotNull { (date, entries) ->
            date ?: return@mapNotNull null
            val temps = entries.mapNotNull { it.data.instant.details.airTemperature }
            if (temps.isEmpty()) return@mapNotNull null
            // Far-tail entries (6 h apart) can miss the day's real extremes
            // between samples; their 6-hour envelope carries the truth. Only
            // tail entries contribute it — see [tailSixHourDetails].
            val envelopeMax = tailSixHourDetails(entries).mapNotNull { it.airTemperatureMax }
            val envelopeMin = tailSixHourDetails(entries).mapNotNull { it.airTemperatureMin }
            DailyForecast(
                date = date,
                tempMaxC = (temps + envelopeMax).max(),
                tempMinC = (temps + envelopeMin).min(),
                code = WeatherCode.fromMetSymbol(representativeSymbol(entries, zone)),
                precipitationProbabilityPercent = peakPrecipProbability(entries),
            )
        }.sortedBy { it.date }
        .take(FORECAST_DAYS)

// The day's peak probability. Near-term hourly entries carry BOTH a 1-hour
// and a 6-hour block; a 6-hour block starting at 19:00-23:00 reaches into
// the next morning, so counting it would pin tomorrow's overnight rain on
// today (a wrong-day badge on the 7-day list). Rule: an entry's 6-hour
// block counts only when the entry has no 1-hour block — i.e. only on the
// far-tail days, whose entries are themselves 6 h apart.
private fun peakPrecipProbability(entries: List<MetForecast.Timeseries>): Int? =
    entries
        .mapNotNull { entry ->
            val hour = entry.data.next1Hours
            when {
                hour != null -> {
                    hour.details?.probabilityOfPrecipitation
                }

                else -> {
                    entry.data.next6Hours
                        ?.details
                        ?.probabilityOfPrecipitation
                }
            }
        }.maxOrNull()
        ?.roundToInt()

// 6-hour details from entries WITHOUT a 1-hour block (the far tail). Near
// entries' 6-hour blocks overlap the next local day and would leak its
// weather backwards — the same wrong-day hazard as the probability rule.
private fun tailSixHourDetails(entries: List<MetForecast.Timeseries>): List<MetForecast.PeriodDetails> =
    entries
        .filter { it.data.next1Hours == null }
        .mapNotNull { it.data.next6Hours?.details }

private fun representativeSymbol(
    entries: List<MetForecast.Timeseries>,
    zone: ZoneId,
): String? =
    entries
        .minByOrNull { abs((parseInstant(it.time)?.atZone(zone)?.hour ?: 0) - NOON_HOUR) }
        ?.let { symbolCode(it.data.next6Hours, it.data.next1Hours, it.data.next12Hours) }

private fun parseInstant(iso: String): Instant? = runCatching { Instant.parse(iso) }.getOrNull()
