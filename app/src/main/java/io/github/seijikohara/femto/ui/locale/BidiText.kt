package io.github.seijikohara.femto.ui.locale

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection

// Unicode's isolates and their end (UAX #9): the text between them takes its direction from its own first strong
// letter (first-strong) or runs left to right (left-to-right), and the bidi algorithm orders it as one neutral block
// within the text around it.
private const val LEFT_TO_RIGHT_ISOLATE = '\u2066'
private const val FIRST_STRONG_ISOLATE = '\u2068'
private const val POP_DIRECTIONAL_ISOLATE = '\u2069'

/**
 * Return this text isolated for the bidi algorithm, so a right-to-left paragraph neither reorders it nor is reordered
 * by it: the platform's practice for text set beside other text (`BidiFormatter.unicodeWrap`), in the isolate form,
 * which needs no knowledge of the direction around it.
 *
 * A unit symbol set beside its number in one text ("23 °C") goes through it: in a right-to-left paragraph the degree
 * sign of a bare "°C", a neutral there, moves to the far side of the letter and reads "C°". A unit that starts and ends
 * with a letter keeps its order anyway. A number with its signs is a reading and goes through [asReading] instead.
 *
 * Text the app does not write (a track or event title, a place name) goes through it where the app sets it into a
 * sentence of its own, as `BidiFormatter.unicodeWrap` does in the platform's guidance: "Resume" and a title that starts
 * with a bracket or ends with a slash would otherwise trade places with it.
 */
internal fun String.bidiIsolated(): String = "$FIRST_STRONG_ISOLATE$this$POP_DIRECTIONAL_ISOLATE"

/**
 * Return this number as a reading with [sign] after it ("-5", "-12°", "23°"), isolated left to right, so a
 * right-to-left paragraph draws it in the order it is written. Left bare, a right-to-left paragraph moves a leading
 * hyphen-minus behind the digits ("5-"), and the degree sign after a number set in Arabic text in front of it ("°23"):
 * the minus is a neutral that takes the paragraph's direction, and digits that follow Arabic letters count as Arabic
 * numbers, which keep no degree sign beside them. The number is written in ASCII digits whatever the locale. Every
 * number the app draws as a reading, one that can be negative or carries a degree sign, goes through here; a percentage
 * keeps its order on its own.
 */
internal fun Int.asReading(sign: String = ""): String = "$LEFT_TO_RIGHT_ISOLATE$this$sign$POP_DIRECTIONAL_ISOLATE"

/**
 * Return this style with the text's own first strong letter deciding the paragraph's direction
 * (`TextDirection.Content`), for a `Text` whose text should not take the layout's direction: a unit symbol drawn on
 * its own ("°C" keeps its order, as [bidiIsolated] explains), and a `Text` that shows only text the app does not write,
 * such as a track or event title or a place name. Left to the default, a `Text` lays its paragraph out in the layout's
 * direction, so in a right-to-left layout a Latin title that starts with a bracket or ends with a slash would have that
 * bracket or slash moved to its other end. A text with no strong letter of its own keeps the layout's direction.
 *
 * The direction orders the characters only; the alignment follows the layout. A start (or unset) alignment would
 * follow the text's own direction and set a Latin title against the left edge of an Arabic card, out of line with the
 * times, bars and lines beside it, so it is pinned to the layout's start edge: left in a left-to-right layout, right
 * in a right-to-left one. A centred or end alignment stays as the style sets it.
 */
@Composable
@ReadOnlyComposable
internal fun TextStyle.contentDirection(): TextStyle =
    copy(
        textDirection = TextDirection.Content,
        textAlign =
            when (textAlign) {
                TextAlign.Start, TextAlign.Unspecified -> {
                    if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left
                }

                else -> {
                    textAlign
                }
            },
    )

/**
 * Lay [content] out left to right whatever the layout's direction: the media transport (previous, play / pause, next)
 * and the playback progress, which Material's bidirectionality guidance leaves unmirrored because they follow the
 * direction of the tape, not the direction of reading. Only the transport and the progress go in here; the layout
 * around them (the metadata, the art, the shuffle and repeat toggles) keeps the layout's direction. A text inside lays
 * its paragraph out left to right too, which the times beside the progress need: they are ASCII digits in either
 * direction, and the elapsed time stays at the end the progress fills from.
 */
@Composable
internal fun LtrLayout(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
