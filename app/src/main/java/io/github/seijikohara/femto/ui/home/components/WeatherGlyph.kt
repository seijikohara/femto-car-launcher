package io.github.seijikohara.femto.ui.home.components

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.composables.icons.lucide.Cloud
import com.composables.icons.lucide.CloudDrizzle
import com.composables.icons.lucide.CloudFog
import com.composables.icons.lucide.CloudHail
import com.composables.icons.lucide.CloudLightning
import com.composables.icons.lucide.CloudRain
import com.composables.icons.lucide.CloudSnow
import com.composables.icons.lucide.CloudSun
import com.composables.icons.lucide.CloudSunRain
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Moon
import com.composables.icons.lucide.Sun
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.weather.WeatherCode
import io.github.seijikohara.femto.ui.theme.WeatherGlyphColors
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// Shared weather-glyph mapping used by both the compact WeatherCard and the
// WeatherPanel: WeatherCode (+ daylight) -> icon / accent tint / condition
// label, plus the daylight test and the forecast hour label. Promoted from
// WeatherCard's private helpers so the panel renders identical glyphs.

internal fun glyphIconFor(
    code: WeatherCode,
    isDay: Boolean,
): ImageVector =
    when (code) {
        WeatherCode.CLEAR -> if (isDay) Lucide.Sun else Lucide.Moon

        WeatherCode.PARTLY_CLOUDY -> Lucide.CloudSun

        // Thunder first: it is the one condition a driver should never have to
        // read a label to notice.
        WeatherCode.THUNDERSTORM -> Lucide.CloudLightning

        // Sleet / freezing rain gets the hail glyph — the only one that reads as
        // "falling ice" rather than either rain or snow.
        WeatherCode.FREEZING_RAIN -> Lucide.CloudHail

        WeatherCode.SNOW,
        WeatherCode.SNOW_SHOWERS,
        -> Lucide.CloudSnow

        WeatherCode.DRIZZLE -> Lucide.CloudDrizzle

        // Showers are intermittent, so the sun-behind-rain glyph separates them
        // from steady rain.
        WeatherCode.RAIN_SHOWERS -> Lucide.CloudSunRain

        WeatherCode.RAIN -> Lucide.CloudRain

        WeatherCode.FOG -> Lucide.CloudFog

        // Nothing falling, nothing to distinguish: the plain cloud.
        WeatherCode.CLOUDY,
        WeatherCode.UNKNOWN,
        -> Lucide.Cloud
    }

internal fun glyphTintFor(
    code: WeatherCode,
    isDay: Boolean,
    glyphs: WeatherGlyphColors,
): Color =
    when (code) {
        WeatherCode.CLEAR -> if (isDay) glyphs.sun else glyphs.moon

        WeatherCode.PARTLY_CLOUDY -> glyphs.cloudSun

        WeatherCode.THUNDERSTORM -> glyphs.thunder

        // Freezing rain rides the icy tint: what matters on the road is the ice,
        // not that it arrives as rain.
        WeatherCode.FREEZING_RAIN,
        WeatherCode.SNOW,
        WeatherCode.SNOW_SHOWERS,
        -> glyphs.snow

        WeatherCode.DRIZZLE,
        WeatherCode.RAIN,
        WeatherCode.RAIN_SHOWERS,
        -> glyphs.rain

        WeatherCode.CLOUDY,
        WeatherCode.FOG,
        WeatherCode.UNKNOWN,
        -> glyphs.cloud
    }

// Whether the code reports falling snow, which the nowcast words as snow rather
// than rain. Freezing rain stays rain there, although it shares the icy tint.
// Exhaustive, like the glyph and tint mappings: a new code must take a side.
internal val WeatherCode.isSnowfall: Boolean
    get() =
        when (this) {
            WeatherCode.SNOW,
            WeatherCode.SNOW_SHOWERS,
            -> true

            WeatherCode.CLEAR,
            WeatherCode.PARTLY_CLOUDY,
            WeatherCode.CLOUDY,
            WeatherCode.FOG,
            WeatherCode.DRIZZLE,
            WeatherCode.RAIN,
            WeatherCode.FREEZING_RAIN,
            WeatherCode.RAIN_SHOWERS,
            WeatherCode.THUNDERSTORM,
            WeatherCode.UNKNOWN,
            -> false
        }

@StringRes
internal fun labelResFor(code: WeatherCode): Int =
    when (code) {
        WeatherCode.CLEAR -> R.string.weather_cond_sunny
        WeatherCode.PARTLY_CLOUDY -> R.string.weather_cond_partly_cloudy
        WeatherCode.CLOUDY -> R.string.weather_cond_cloudy
        WeatherCode.FOG -> R.string.weather_cond_fog
        WeatherCode.DRIZZLE -> R.string.weather_cond_drizzle
        WeatherCode.RAIN -> R.string.weather_cond_rain
        WeatherCode.FREEZING_RAIN -> R.string.weather_cond_freezing_rain
        WeatherCode.SNOW -> R.string.weather_cond_snow
        WeatherCode.RAIN_SHOWERS -> R.string.weather_cond_rain_showers
        WeatherCode.SNOW_SHOWERS -> R.string.weather_cond_snow_showers
        WeatherCode.THUNDERSTORM -> R.string.weather_cond_thunderstorm
        WeatherCode.UNKNOWN -> R.string.weather_cond_unknown
    }

// Fixed daylight window used only when the snapshot carries no sunrise/sunset
// bounds, so a forecast hour past sunset still reads as night.
private val FallbackDaylightHours = 6..18

// Day/night drives the sun-vs-moon glyph for CLEAR. Use the snapshot's real
// sunrise/sunset when present; fall back to [FallbackDaylightHours] only when
// either bound is missing.
internal fun isDaylight(
    time: LocalTime,
    sunrise: LocalTime?,
    sunset: LocalTime?,
): Boolean =
    if (sunrise != null && sunset != null) {
        time >= sunrise && time < sunset
    } else {
        time.hour in FallbackDaylightHours
    }

// Forecast hour label in the same notation family as the clock and the
// calendar ("12:00" / the locale's hour-only 12-hour form, "12 PM" in English),
// so the 12/24-hour setting is visibly honoured.
private val ForecastHourFormatter24: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val ForecastHourFormatter12 = MeridiemFormatter(skeleton = "h", fallbackPattern = "h a")

internal fun forecastHourLabel(
    time: LocalTime,
    is24Hour: Boolean,
    locale: Locale,
): String = time.format(if (is24Hour) ForecastHourFormatter24 else ForecastHourFormatter12.forLocale(locale))
