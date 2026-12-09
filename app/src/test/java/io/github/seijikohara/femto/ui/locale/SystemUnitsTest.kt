package io.github.seijikohara.femto.ui.locale

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import java.util.Locale
import kotlin.math.roundToInt

class SystemUnitsTest {
    private lateinit var defaultLocale: Locale

    // precipitationValueLabel formats for the user's locale on purpose — a German
    // driver reads "0,49" — so the expected strings below only mean anything with
    // the default pinned.
    @Before
    fun pinDefaultLocale() {
        defaultLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun restoreDefaultLocale() = Locale.setDefault(defaultLocale)

    @Test
    fun `us country defaults to imperial speed`() {
        assertEquals(SpeedUnit.MILES_PER_HOUR, speedUnitFor(Locale.US))
    }

    @Test
    fun `gb country defaults to imperial speed`() {
        val gb = Locale
            .Builder()
            .setLanguage("en")
            .setRegion("GB")
            .build()
        assertEquals(SpeedUnit.MILES_PER_HOUR, speedUnitFor(gb))
    }

    @Test
    fun `mm country defaults to imperial speed`() {
        val mm = Locale
            .Builder()
            .setLanguage("my")
            .setRegion("MM")
            .build()
        assertEquals(SpeedUnit.MILES_PER_HOUR, speedUnitFor(mm))
    }

    @Test
    fun `jp country defaults to metric speed`() {
        assertEquals(SpeedUnit.KILOMETERS_PER_HOUR, speedUnitFor(Locale.JAPAN))
    }

    @Test
    fun `de country defaults to metric speed`() {
        assertEquals(SpeedUnit.KILOMETERS_PER_HOUR, speedUnitFor(Locale.GERMANY))
    }

    @Test
    fun `unknown country defaults to metric`() {
        val xx = Locale
            .Builder()
            .setLanguage("xx")
            .setRegion("XX")
            .build()
        assertEquals(SpeedUnit.KILOMETERS_PER_HOUR, speedUnitFor(xx))
    }

    @Test
    fun `tripDistanceFromMeters returns kilometres when speed unit is metric`() {
        assertEquals(1.0, SpeedUnit.KILOMETERS_PER_HOUR.tripDistanceFromMeters(1000.0), 1e-6)
    }

    @Test
    fun `tripDistanceFromMeters returns miles when speed unit is imperial`() {
        assertEquals(1.0, SpeedUnit.MILES_PER_HOUR.tripDistanceFromMeters(1609.344), 1e-6)
    }

    @Test
    fun `distanceLabel returns km when speed unit is metric`() {
        assertEquals("km", SpeedUnit.KILOMETERS_PER_HOUR.distanceLabel())
    }

    @Test
    fun `distanceLabel returns mi when speed unit is imperial`() {
        assertEquals("mi", SpeedUnit.MILES_PER_HOUR.distanceLabel())
    }

    @Test
    fun `temperatureUnitFor returns fahrenheit when country is us`() {
        assertEquals(TemperatureUnit.FAHRENHEIT, temperatureUnitFor(Locale.US))
    }

    @Test
    fun `temperatureUnitFor returns celsius when country is gb`() {
        val gb = Locale
            .Builder()
            .setLanguage("en")
            .setRegion("GB")
            .build()
        assertEquals(TemperatureUnit.CELSIUS, temperatureUnitFor(gb))
    }

    @Test
    fun `temperatureUnitFor returns celsius when country is jp`() {
        assertEquals(TemperatureUnit.CELSIUS, temperatureUnitFor(Locale.JAPAN))
    }

    @Test
    fun `temperatureUnitFor returns fahrenheit for us territory guam`() {
        // GU follows US weather conventions but is absent from the platform
        // country table on the JVM; the expanded fallback set must carry it.
        val guam = Locale
            .Builder()
            .setLanguage("en")
            .setRegion("GU")
            .build()
        assertEquals(TemperatureUnit.FAHRENHEIT, temperatureUnitFor(guam))
    }

    @Test
    fun `temperatureUnitFor honors u-mu-celsius override against fahrenheit country`() {
        // A US locale that explicitly requests Celsius via CLDR must win over
        // the country default.
        val usCelsius = Locale.forLanguageTag("en-US-u-mu-celsius")
        assertEquals(TemperatureUnit.CELSIUS, temperatureUnitFor(usCelsius))
    }

    @Test
    fun `temperatureUnitFor honors u-mu-fahrenhe override against celsius country`() {
        // A metric locale that explicitly requests Fahrenheit via CLDR must win
        // over the country default.
        val deFahrenheit = Locale.forLanguageTag("de-DE-u-mu-fahrenhe")
        assertEquals(TemperatureUnit.FAHRENHEIT, temperatureUnitFor(deFahrenheit))
    }

    @Test
    fun `fromCelsius returns 32 when zero celsius in fahrenheit`() {
        assertEquals(32.0, TemperatureUnit.FAHRENHEIT.fromCelsius(0.0), 1e-6)
    }

    @Test
    fun `fromCelsius returns 212 when hundred celsius in fahrenheit`() {
        assertEquals(212.0, TemperatureUnit.FAHRENHEIT.fromCelsius(100.0), 1e-6)
    }

    @Test
    fun `fromCelsius returns input when celsius`() {
        assertEquals(0.0, TemperatureUnit.CELSIUS.fromCelsius(0.0), 1e-6)
    }

    @Test
    fun `displayDegrees converts before it rounds`() {
        // 21.4 °C is 70.52 °F, shown as 71; rounding the Celsius first would give
        // 21 °C, which is 69.8 °F, shown as 70.
        assertEquals(71, TemperatureUnit.FAHRENHEIT.displayDegrees(21.4))
    }

    @Test
    fun `degreesLabel rounds a half degree up and adds the degree sign`() {
        // The reading sits in a left-to-right isolate (U+2066 ... U+2069).
        assertEquals("\u20660°\u2069", TemperatureUnit.CELSIUS.degreesLabel(-0.5))
    }

    @Test
    fun `label returns degrees celsius when celsius`() {
        assertEquals("°C", TemperatureUnit.CELSIUS.label())
    }

    @Test
    fun `label returns degrees fahrenheit when fahrenheit`() {
        assertEquals("°F", TemperatureUnit.FAHRENHEIT.label())
    }

    @Test
    fun `windLabel returns metres per second when speed unit is metric`() {
        // 10 m/s stays 10 m/s; the metric branch keeps m/s per the mockup.
        assertEquals("10 m/s", windLabel(10.0, SpeedUnit.KILOMETERS_PER_HOUR))
    }

    @Test
    fun `windLabel returns miles per hour when speed unit is imperial`() {
        // 27.7778 m/s (100 km/h) rounds to 62 mph, matching the SpeedOverlay reading.
        assertEquals("62 mph", windLabel(27.7778, SpeedUnit.MILES_PER_HOUR))
    }

    @Test
    fun `windValue shows what the old km per h round trip showed for every one-decimal reading`() {
        // The snapshot used to store MET's m/s as km/h and windValue converted it
        // back; this is that old formula, written out. MET sends one decimal, so
        // each input is parsed from its text the way the JSON decoder reads it.
        val mismatches =
            (0..599).flatMap { tenths ->
                val ms = "${tenths / 10}.${tenths % 10}".toDouble()
                val storedKmh = ms * 3.6
                listOf(
                    SpeedUnit.KILOMETERS_PER_HOUR to (storedKmh / 3.6).roundToInt(),
                    SpeedUnit.MILES_PER_HOUR to (storedKmh * 0.6213712).roundToInt(),
                ).filter { (unit, oldShown) -> windValue(ms, unit) != oldShown }
                    .map { (unit, oldShown) -> "$ms m/s in $unit: was $oldShown, now ${windValue(ms, unit)}" }
            }
        assertEquals(emptyList<String>(), mismatches)
    }

    @Test
    fun `precipitationUnitLabel returns millimetres when speed unit is metric`() {
        assertEquals("mm", precipitationUnitLabel(SpeedUnit.KILOMETERS_PER_HOUR))
    }

    @Test
    fun `precipitationUnitLabel returns inches when speed unit is imperial`() {
        assertEquals("in", precipitationUnitLabel(SpeedUnit.MILES_PER_HOUR))
    }

    @Test
    fun `precipitationValueLabel keeps millimetres at one decimal`() {
        assertEquals("12.4", precipitationValueLabel(12.4, SpeedUnit.KILOMETERS_PER_HOUR))
    }

    @Test
    fun `precipitationValueLabel converts to inches at two decimals`() {
        // 12.4 mm is 0.488 in; hundredths are the conventional imperial resolution,
        // and a single decimal would collapse an ordinary shower to "0.5".
        assertEquals("0.49", precipitationValueLabel(12.4, SpeedUnit.MILES_PER_HOUR))
    }

    @Test
    fun `the amount is written the way the user's locale writes numbers`() {
        // Not an accident of String.format: the slot is a reading for the driver in
        // front of it, so the decimal mark follows their locale. Pinned as a
        // contract because the expected strings elsewhere in this class depend on
        // it — they are the en-US rendering, not a universal one.
        Locale.setDefault(Locale.GERMANY)

        assertEquals("0,49", precipitationValueLabel(12.4, SpeedUnit.MILES_PER_HOUR))
        assertEquals("12,4", precipitationValueLabel(12.4, SpeedUnit.KILOMETERS_PER_HOUR))
    }

    @Test
    fun `precipitationValueLabel rounds an inch exactly`() {
        assertEquals("1.00", precipitationValueLabel(25.4, SpeedUnit.MILES_PER_HOUR))
    }

    @Test
    fun `the metric dry threshold is one tenth of a millimetre`() {
        assertEquals(0.1, precipitationDryThresholdMm(SpeedUnit.KILOMETERS_PER_HOUR), 1e-9)
    }

    @Test
    fun `the imperial dry threshold is one hundredth of an inch`() {
        // The smallest amount "%.2f" can print in inches — below it the slot would
        // read "0.00 in" instead of saying the hour is dry.
        assertEquals(0.254, precipitationDryThresholdMm(SpeedUnit.MILES_PER_HOUR), 1e-9)
    }

    @Test
    fun `each dry threshold is the smallest amount its unit can print`() {
        // Ties the two constants above to the formatter rather than restating them:
        // the threshold itself must survive rounding, one step below it must not.
        // Compared against the formatter's own zero, so this case says what it means
        // in any locale.
        SpeedUnit.entries.forEach { unit ->
            val zero = precipitationValueLabel(0.0, unit)
            val threshold = precipitationDryThresholdMm(unit)
            assertNotEquals("$unit rounds its own threshold away", zero, precipitationValueLabel(threshold, unit))
            assertEquals(
                "$unit prints a sub-threshold trace as rain",
                zero,
                precipitationValueLabel(threshold * 0.4, unit),
            )
        }
    }

    @Test
    fun `altitude reads in metres for the metric unit`() {
        assertEquals(100, SpeedUnit.KILOMETERS_PER_HOUR.altitudeValue(100.3))
        assertEquals("m", SpeedUnit.KILOMETERS_PER_HOUR.altitudeLabel())
    }

    @Test
    fun `altitude reads in feet for the imperial unit`() {
        assertEquals(329, SpeedUnit.MILES_PER_HOUR.altitudeValue(100.3))
        assertEquals("ft", SpeedUnit.MILES_PER_HOUR.altitudeLabel())
    }

    @Test
    fun `imperial altitude rounds after the conversion`() {
        // 100.3 m is 329.07 ft; converting the rounded 100 m would read 328.
        assertEquals(329, SpeedUnit.MILES_PER_HOUR.altitudeValue(100.3))
        assertNotEquals(SpeedUnit.MILES_PER_HOUR.altitudeValue(100.0), SpeedUnit.MILES_PER_HOUR.altitudeValue(100.3))
    }
}
