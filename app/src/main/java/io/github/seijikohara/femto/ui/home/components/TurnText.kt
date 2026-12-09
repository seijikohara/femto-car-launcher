package io.github.seijikohara.femto.ui.home.components

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.routing.TurnKind
import io.github.seijikohara.femto.ui.home.TurnManeuver
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.distanceLabel
import io.github.seijikohara.femto.ui.locale.shortDistanceFromMeters
import io.github.seijikohara.femto.ui.locale.shortDistanceLabel
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.roundToLong

// A distance that rounds to this many metres or feet reads in kilometres or miles instead.
private const val SHORT_DISTANCE_UP_TO = 1_000L

// Below this many metres or feet the distance rounds to FINE_STEP, from here to COARSE_STEP: near the turn the
// readout counts down in small steps, farther out a finer one would change every second without helping.
private const val FINE_STEP_BELOW = 200.0
private const val FINE_STEP = 10L
private const val COARSE_STEP = 50L

/**
 * Return the turn card's distance [meters] as its value and its unit label, in [speedUnit]'s family. Below 1,000
 * metres or feet in whole metres or feet, rounded to 10 below 200 and to 50 from there; from 1,000 (after rounding)
 * in kilometres or miles, rounded as the route row rounds them ([remainingDistanceTenthsOrNull]). The digits are ASCII
 * whatever the locale ([cardNumber]); [locale] picks the decimal separator.
 */
internal fun turnDistance(
    meters: Double,
    speedUnit: SpeedUnit,
    locale: Locale = Locale.getDefault(),
): Pair<String, String> =
    roundedDistance(meters, speedUnit, locale).let { rounded ->
        rounded.value to if (rounded.long) speedUnit.distanceLabel() else speedUnit.shortDistanceLabel()
    }

/**
 * Return the same distance as [turnDistance], rounded the same way, for a spoken sentence: the value with a dot as its
 * separator whatever the locale, since the sentence is English, and the unit spelled out ("metres", "feet",
 * "kilometres", "miles"), which an engine reads where it would spell "m" or "ft" letter by letter.
 */
internal fun spokenTurnDistance(
    meters: Double,
    speedUnit: SpeedUnit,
    resources: Resources,
): Pair<String, String> =
    roundedDistance(meters, speedUnit, Locale.ROOT).let { rounded ->
        rounded.value to resources.getString(spokenUnitRes(speedUnit, rounded.long))
    }

// A rounded distance and whether it reads in the long unit (kilometres or miles) rather than the short one.
private data class RoundedDistance(
    val value: String,
    val long: Boolean,
)

private fun roundedDistance(
    meters: Double,
    speedUnit: SpeedUnit,
    locale: Locale,
): RoundedDistance {
    val short = speedUnit.shortDistanceFromMeters(meters.coerceAtLeast(0.0))
    val step = if (short < FINE_STEP_BELOW) FINE_STEP else COARSE_STEP
    return ((short / step).roundToLong() * step)
        .takeIf { it < SHORT_DISTANCE_UP_TO }
        ?.let { rounded -> RoundedDistance(cardNumber(rounded.toDouble(), decimals = 0, locale), long = false) }
        ?: RoundedDistance(remainingDistanceText(meters, speedUnit, locale), long = true)
}

@StringRes
private fun spokenUnitRes(
    speedUnit: SpeedUnit,
    long: Boolean,
): Int =
    when (speedUnit) {
        SpeedUnit.KILOMETERS_PER_HOUR -> if (long) R.string.voice_unit_kilometres else R.string.voice_unit_metres
        SpeedUnit.MILES_PER_HOUR -> if (long) R.string.voice_unit_miles else R.string.voice_unit_feet
    }

/**
 * Return [value] with [decimals] decimals as the turn card writes every number: in ASCII digits whatever the locale,
 * so the distance, the ring's exit label and the exit number in the line of text show one set of digits in every
 * language, with the separator [locale] uses beside those digits.
 */
internal fun cardNumber(
    value: Double,
    decimals: Int,
    locale: Locale = Locale.getDefault(),
): String =
    DecimalFormat(
        if (decimals > 0) "0." + "0".repeat(decimals) else "0",
        DecimalFormatSymbols
            .getInstance(
                Locale
                    .Builder()
                    .setLocale(locale)
                    .setUnicodeLocaleKeyword("nu", "latn")
                    .build(),
            ).apply { zeroDigit = '0' },
    ).apply { roundingMode = RoundingMode.HALF_UP }
        .format(value)

/**
 * Return the turn card's line of text for [maneuver] in the device's language: "Turn left", "Take exit 2",
 * "Destination" in English. The exit number is the plain integer the ring's label shows ([exitNumberText]), not an
 * ordinal.
 */
@Composable
internal fun turnText(maneuver: TurnManeuver): String =
    turnTextSpec(maneuver).let { spec -> stringResource(spec.line.card, *spec.args.toTypedArray()) }

/**
 * Return the same line of text as the composable [turnText], read from [resources], for a sentence that is spoken. The
 * voice speaks English only, so the line comes from the untranslated voice_maneuver_* strings: the card's own line
 * follows the device's language, and spliced into the spoken sentence it would mix two languages.
 */
internal fun spokenTurnText(
    maneuver: TurnManeuver,
    resources: Resources,
): String = turnTextSpec(maneuver).let { spec -> resources.getString(spec.line.voice, *spec.args.toTypedArray()) }

// A line of text and the arguments it formats, which the card's composable and the spoken sentence both resolve, each
// from its own string and through its own way of reading a resource.
private class TurnTextSpec(
    val line: TurnLine,
    val args: List<String>,
)

// Each line a manoeuvre reads as, with the card's string and the voice's English one.
private enum class TurnLine(
    @StringRes val card: Int,
    @StringRes val voice: Int,
) {
    STRAIGHT(R.string.turn_card_straight, R.string.voice_maneuver_straight),
    LEFT(R.string.turn_card_left, R.string.voice_maneuver_left),
    RIGHT(R.string.turn_card_right, R.string.voice_maneuver_right),
    SLIGHT_LEFT(R.string.turn_card_slight_left, R.string.voice_maneuver_slight_left),
    SLIGHT_RIGHT(R.string.turn_card_slight_right, R.string.voice_maneuver_slight_right),
    SHARP_LEFT(R.string.turn_card_sharp_left, R.string.voice_maneuver_sharp_left),
    SHARP_RIGHT(R.string.turn_card_sharp_right, R.string.voice_maneuver_sharp_right),
    KEEP_LEFT(R.string.turn_card_keep_left, R.string.voice_maneuver_keep_left),
    KEEP_RIGHT(R.string.turn_card_keep_right, R.string.voice_maneuver_keep_right),
    U_TURN(R.string.turn_card_u_turn, R.string.voice_maneuver_u_turn),
    ROUNDABOUT_EXIT(R.string.turn_card_roundabout_exit, R.string.voice_maneuver_roundabout_exit),
    ROUNDABOUT_ENTER(R.string.turn_card_roundabout_enter, R.string.voice_maneuver_roundabout_enter),
    EXIT(R.string.turn_card_exit, R.string.voice_maneuver_exit),
    ARRIVE(R.string.turn_card_arrive, R.string.voice_maneuver_arrive),
}

private fun turnTextSpec(maneuver: TurnManeuver): TurnTextSpec =
    when {
        maneuver is TurnManeuver.Turn && maneuver.kind.roundabout && maneuver.exitNumber > 0 -> {
            TurnTextSpec(
                TurnLine.ROUNDABOUT_EXIT,
                listOf(exitNumberText(maneuver.exitNumber)),
            )
        }

        else -> {
            TurnTextSpec(turnLine(maneuver), emptyList())
        }
    }

/**
 * Return a roundabout's [exitNumber] as the card writes it, a whole [cardNumber]: one form for the ring's label and the
 * line of text ("Take exit 2"), so the two always show the same digits.
 */
internal fun exitNumberText(exitNumber: Int): String = cardNumber(exitNumber.toDouble(), decimals = 0)

private val TurnKind.roundabout: Boolean
    get() = this == TurnKind.ROUNDABOUT_COUNTERCLOCKWISE || this == TurnKind.ROUNDABOUT_CLOCKWISE

// The card never announces off-route and beeline hints (turnCardStateOrNull drops them); should one reach it, it
// reads as going on.
private fun turnLine(maneuver: TurnManeuver): TurnLine =
    (maneuver as? TurnManeuver.Turn)?.kind?.let(::turnKindLine) ?: TurnLine.ARRIVE

// A roundabout's line without its exit number; one with it reads as ROUNDABOUT_EXIT. Both motorway exits read the same:
// the arrow shows the side, and a line naming it would not fit a narrow card.
private fun turnKindLine(kind: TurnKind): TurnLine =
    when (kind) {
        TurnKind.STRAIGHT, TurnKind.OFF_ROUTE, TurnKind.BEELINE -> TurnLine.STRAIGHT
        TurnKind.LEFT -> TurnLine.LEFT
        TurnKind.RIGHT -> TurnLine.RIGHT
        TurnKind.SLIGHT_LEFT -> TurnLine.SLIGHT_LEFT
        TurnKind.SLIGHT_RIGHT -> TurnLine.SLIGHT_RIGHT
        TurnKind.SHARP_LEFT -> TurnLine.SHARP_LEFT
        TurnKind.SHARP_RIGHT -> TurnLine.SHARP_RIGHT
        TurnKind.KEEP_LEFT -> TurnLine.KEEP_LEFT
        TurnKind.KEEP_RIGHT -> TurnLine.KEEP_RIGHT
        TurnKind.U_TURN_LEFT, TurnKind.U_TURN_RIGHT, TurnKind.U_TURN -> TurnLine.U_TURN
        TurnKind.ROUNDABOUT_COUNTERCLOCKWISE, TurnKind.ROUNDABOUT_CLOCKWISE -> TurnLine.ROUNDABOUT_ENTER
        TurnKind.EXIT_LEFT, TurnKind.EXIT_RIGHT -> TurnLine.EXIT
    }
