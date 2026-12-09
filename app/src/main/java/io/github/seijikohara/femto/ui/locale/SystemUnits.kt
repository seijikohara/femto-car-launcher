package io.github.seijikohara.femto.ui.locale

import androidx.core.text.util.LocalePreferences
import io.github.seijikohara.femto.data.common.KMH_PER_MPS
import io.github.seijikohara.femto.data.display.SpeedUnitSetting
import io.github.seijikohara.femto.data.display.TemperatureUnitSetting
import java.util.Locale
import kotlin.math.roundToInt

private const val METERS_PER_MILE = 1609.344

private const val METERS_PER_FOOT = 0.3048

// The mile factor keeps the value it has always had: one derived from
// METERS_PER_MILE differs in its last digits and could flip a rounded reading.
private const val MPH_PER_MPS = 2.2369363f

private const val MM_PER_INCH = 25.4

internal enum class SpeedUnit { KILOMETERS_PER_HOUR, MILES_PER_HOUR }

internal enum class TemperatureUnit { CELSIUS, FAHRENHEIT }

private val ImperialCountries = setOf("US", "GB", "MM")

/**
 * Fallback set of countries that use Fahrenheit for everyday weather, used when
 * [LocalePreferences] does not resolve Fahrenheit. Deliberately separate from
 * [ImperialCountries]: the UK (GB) reads road distances in miles but reports
 * weather in Celsius, so it must not appear here.
 *
 * Includes the US territories GU, VI, AS, and MP. They follow US weather
 * conventions but are absent from the country table that backs
 * [LocalePreferences.getTemperatureUnit] on the JVM (where `Build.VERSION` is
 * the unit-test stub), so this set is what carries them under the test runner.
 */
private val FahrenheitCountries =
    setOf("US", "BS", "BZ", "KY", "FM", "MH", "PW", "LR", "GU", "VI", "AS", "MP")

/** CLDR Unicode extension key for the measurement-unit (`-u-mu-`) override. */
private const val TEMPERATURE_OVERRIDE_KEY = "mu"

internal fun speedUnitFor(locale: Locale = Locale.getDefault()): SpeedUnit =
    if (locale.country in ImperialCountries) {
        SpeedUnit.MILES_PER_HOUR
    } else {
        SpeedUnit.KILOMETERS_PER_HOUR
    }

/**
 * Resolve the temperature unit from CLDR via [LocalePreferences] first, then
 * fall back to [FahrenheitCountries].
 *
 * [LocalePreferences.getTemperatureUnit] returns a CLDR token; only
 * `FAHRENHEIT` ("fahrenhe") maps to Fahrenheit here, and `KELVIN` collapses to
 * Celsius for this two-value enum. The token honours an explicit `-u-mu-`
 * override (e.g. `en-US-u-mu-celsius`) on any platform and resolves US
 * territories via ICU on-device (API 33+).
 *
 * The country-set fallback only applies when no explicit `-u-mu-` override is
 * present: an override is the user's deliberate choice and must win over the
 * country default. Without an override, the fallback catches markets the
 * platform country table misses — notably US territories under the JVM test
 * runner, where the table that backs [LocalePreferences] lacks them.
 */
internal fun temperatureUnitFor(locale: Locale = Locale.getDefault()): TemperatureUnit =
    when {
        LocalePreferences.getTemperatureUnit(locale) == LocalePreferences.TemperatureUnit.FAHRENHEIT -> {
            TemperatureUnit.FAHRENHEIT
        }

        locale.getUnicodeLocaleType(TEMPERATURE_OVERRIDE_KEY) != null -> {
            TemperatureUnit.CELSIUS
        }

        locale.country in FahrenheitCountries -> {
            TemperatureUnit.FAHRENHEIT
        }

        else -> {
            TemperatureUnit.CELSIUS
        }
    }

/** Resolve a user speed-unit setting to a concrete unit; AUTO follows [locale]. */
internal fun SpeedUnitSetting.resolved(locale: Locale = Locale.getDefault()): SpeedUnit =
    when (this) {
        SpeedUnitSetting.AUTO -> speedUnitFor(locale)
        SpeedUnitSetting.KILOMETERS -> SpeedUnit.KILOMETERS_PER_HOUR
        SpeedUnitSetting.MILES -> SpeedUnit.MILES_PER_HOUR
    }

/** Resolve a user temperature-unit setting to a concrete unit; AUTO follows [locale]. */
internal fun TemperatureUnitSetting.resolved(locale: Locale = Locale.getDefault()): TemperatureUnit =
    when (this) {
        TemperatureUnitSetting.AUTO -> temperatureUnitFor(locale)
        TemperatureUnitSetting.CELSIUS -> TemperatureUnit.CELSIUS
        TemperatureUnitSetting.FAHRENHEIT -> TemperatureUnit.FAHRENHEIT
    }

internal fun SpeedUnit.fromMetersPerSecond(mps: Float): Float =
    when (this) {
        SpeedUnit.KILOMETERS_PER_HOUR -> mps * KMH_PER_MPS.toFloat()
        SpeedUnit.MILES_PER_HOUR -> mps * MPH_PER_MPS
    }

/** Return a speed as the whole number every speed readout shows, in this unit. */
internal fun SpeedUnit.speedValue(metersPerSecond: Float): Int = fromMetersPerSecond(metersPerSecond).roundToInt()

/** Convert a metre distance to the odometer unit paired with this speed unit (km or miles). */
internal fun SpeedUnit.tripDistanceFromMeters(meters: Double): Double =
    when (this) {
        SpeedUnit.KILOMETERS_PER_HOUR -> meters / 1000.0
        SpeedUnit.MILES_PER_HOUR -> meters / METERS_PER_MILE
    }

/**
 * Format a distance already in odometer units (km or miles) at one decimal, with
 * the locale's decimal separator and ASCII digits: a whole number would hide the
 * sub-unit progress a slow trip shows.
 */
internal fun formatTripDistance(value: Double): String = "%.1f".formatWithAsciiDigits(value)

/** Return a metre distance as the odometer reading in this unit, without the unit label. */
internal fun SpeedUnit.odometerText(meters: Double): String = formatTripDistance(tripDistanceFromMeters(meters))

/** Odometer unit label paired with this speed unit. */
internal fun SpeedUnit.distanceLabel(): String =
    when (this) {
        SpeedUnit.KILOMETERS_PER_HOUR -> "km"
        SpeedUnit.MILES_PER_HOUR -> "mi"
    }

/** Convert a metre distance to the short-distance unit paired with this speed unit (metres or feet). */
internal fun SpeedUnit.shortDistanceFromMeters(meters: Double): Double =
    when (this) {
        SpeedUnit.KILOMETERS_PER_HOUR -> meters
        SpeedUnit.MILES_PER_HOUR -> meters / METERS_PER_FOOT
    }

/** Short-distance unit label paired with this speed unit, for distances below one [distanceLabel] unit. */
internal fun SpeedUnit.shortDistanceLabel(): String =
    when (this) {
        SpeedUnit.KILOMETERS_PER_HOUR -> "m"
        SpeedUnit.MILES_PER_HOUR -> "ft"
    }

/**
 * Return an altitude in metres as the whole number shown in the unit paired with this speed unit (metres or feet).
 * The conversion happens before the rounding, so an imperial reading is the nearest foot, not a rounded metre
 * converted afterwards.
 */
internal fun SpeedUnit.altitudeValue(meters: Double): Int = shortDistanceFromMeters(meters).roundToInt()

/** Altitude unit label paired with this speed unit: the short-distance unit, since altitude reads in metres or feet. */
internal fun SpeedUnit.altitudeLabel(): String = shortDistanceLabel()

internal fun SpeedUnit.label(): String =
    when (this) {
        SpeedUnit.KILOMETERS_PER_HOUR -> "km/h"
        SpeedUnit.MILES_PER_HOUR -> "mph"
    }

/**
 * Convert a wind speed (supplied in m/s by the weather provider) to the value
 * shown on the dashboard, in the unit paired with [speedUnit] (see
 * [windUnitLabel]) and rounded to a whole number. Imperial locales read wind as
 * mph (paired with the [SpeedOverlay] reading); metric locales keep m/s.
 */
internal fun windValue(
    windMs: Double,
    speedUnit: SpeedUnit,
): Int =
    when (speedUnit) {
        SpeedUnit.MILES_PER_HOUR -> speedUnit.fromMetersPerSecond(windMs.toFloat()).roundToInt()
        SpeedUnit.KILOMETERS_PER_HOUR -> windMs.roundToInt()
    }

/**
 * Wind unit glyph paired with this speed unit: mph in imperial locales, m/s in
 * metric locales — the conventional meteorological wind unit outside imperial
 * markets, a deliberate dashboard-v2 design decision.
 */
internal fun windUnitLabel(speedUnit: SpeedUnit): String =
    when (speedUnit) {
        SpeedUnit.MILES_PER_HOUR -> "mph"
        SpeedUnit.KILOMETERS_PER_HOUR -> "m/s"
    }

/**
 * Format a wind speed as a combined "value unit" string. The dashboard weather
 * card splits the two ([windValue] + [windUnitLabel]) to dim the unit; the
 * maximize panels keep this combined form.
 */
internal fun windLabel(
    windMs: Double,
    speedUnit: SpeedUnit,
): String = "${windValue(windMs, speedUnit)} ${windUnitLabel(speedUnit)}"

/**
 * Precipitation unit glyph paired with this speed unit: inches in imperial
 * locales, millimetres elsewhere. Derived from the speed setting rather than a
 * setting of its own, the same way [windUnitLabel] is — a driver who reads miles
 * reads rainfall in inches.
 */
internal fun precipitationUnitLabel(speedUnit: SpeedUnit): String =
    when (speedUnit) {
        SpeedUnit.MILES_PER_HOUR -> "in"
        SpeedUnit.KILOMETERS_PER_HOUR -> "mm"
    }

/**
 * Format a precipitation amount (supplied in millimetres by the weather
 * provider) for the unit paired with [speedUnit], without the unit glyph.
 * Inches take a second decimal: hundredths are the conventional imperial
 * resolution, and rendering them at one decimal — as millimetres are — would
 * collapse every ordinary shower to "0.0".
 *
 * The decimal separator follows the user's locale, so a German driver reads
 * "0,49"; the digits are ASCII in every locale.
 */
internal fun precipitationValueLabel(
    mm: Double,
    speedUnit: SpeedUnit,
): String =
    when (speedUnit) {
        SpeedUnit.MILES_PER_HOUR -> "%.2f".formatWithAsciiDigits(mm / MM_PER_INCH)
        SpeedUnit.KILOMETERS_PER_HOUR -> "%.1f".formatWithAsciiDigits(mm)
    }

/**
 * Smallest amount, in millimetres, that [precipitationValueLabel] can print as a
 * non-zero number in the unit paired with [speedUnit] — one step of the last
 * decimal it renders.
 *
 * The cut-off follows the display unit because it exists to stop rounding from
 * inventing rain: 0.09 mm renders as "0.1", and 0.2 mm renders as "0.01 in", so
 * a fixed metric threshold would let a trace read as real rainfall on one side
 * and print "0.00 in" on the other.
 */
internal fun precipitationDryThresholdMm(speedUnit: SpeedUnit): Double =
    when (speedUnit) {
        SpeedUnit.MILES_PER_HOUR -> MM_PER_INCH / 100
        SpeedUnit.KILOMETERS_PER_HOUR -> 0.1
    }

internal fun TemperatureUnit.fromCelsius(celsius: Double): Double =
    when (this) {
        TemperatureUnit.CELSIUS -> celsius
        TemperatureUnit.FAHRENHEIT -> celsius * 9 / 5 + 32
    }

/**
 * Return the whole number of degrees shown for [celsius] in this unit: converted
 * first, then rounded. Every weather surface (the hero, the chips, the daily bars,
 * the high / low line, the curve's spoken summary) reads it here, so they agree.
 */
internal fun TemperatureUnit.displayDegrees(celsius: Double): Int = fromCelsius(celsius).roundToInt()

/** Return [displayDegrees] with a bare degree sign, for a reading printed without its scale ([asReading]). */
internal fun TemperatureUnit.degreesLabel(celsius: Double): String = displayDegrees(celsius).asReading("°")

internal fun TemperatureUnit.label(): String =
    when (this) {
        TemperatureUnit.CELSIUS -> "°C"
        TemperatureUnit.FAHRENHEIT -> "°F"
    }
