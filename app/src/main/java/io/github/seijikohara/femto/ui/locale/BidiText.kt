package io.github.seijikohara.femto.ui.locale

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection

// Unicode's first-strong isolate and its end (UAX #9): the text between them takes its direction from its own first
// strong letter, and the bidi algorithm orders it as one neutral block within the text around it.
private const val FIRST_STRONG_ISOLATE = '\u2068'
private const val POP_DIRECTIONAL_ISOLATE = '\u2069'

/**
 * Return this text isolated for the bidi algorithm, so a right-to-left paragraph neither reorders it nor is reordered
 * by it: the platform's practice for text set beside other text (`BidiFormatter.unicodeWrap`), in the isolate form,
 * which needs no knowledge of the direction around it.
 *
 * A unit symbol set beside its number in one text ("23 °C") goes through it: in a right-to-left paragraph the degree
 * sign of a bare "°C", a neutral there, moves to the far side of the letter and reads "C°". A unit that starts and ends
 * with a letter keeps its order anyway, and so does a reading such as "23°" or "100%", whose sign the bidi algorithm
 * keeps with the ASCII number before it; such a reading needs no isolate.
 *
 * Text the app does not write (a track or event title, a place name) goes through it where the app sets it into a
 * sentence of its own, as `BidiFormatter.unicodeWrap` does in the platform's guidance: "Resume" and a title that starts
 * with a bracket or ends with a slash would otherwise trade places with it.
 */
internal fun String.bidiIsolated(): String = "$FIRST_STRONG_ISOLATE$this$POP_DIRECTIONAL_ISOLATE"

/**
 * Return this style with the text's own first strong letter deciding the paragraph's direction
 * (`TextDirection.Content`), for a `Text` whose text should not take the layout's direction: a unit symbol drawn on
 * its own ("°C" keeps its order, as [bidiIsolated] explains), and a `Text` that shows only text the app does not write,
 * such as a track or event title or a place name. Left to the default, a `Text` lays its paragraph out in the layout's
 * direction, so in a right-to-left layout a Latin title that starts with a bracket or ends with a slash would have that
 * bracket or slash moved to its other end. A text with no strong letter of its own keeps the layout's direction.
 */
internal fun TextStyle.contentDirection(): TextStyle = copy(textDirection = TextDirection.Content)
