package io.github.seijikohara.femto.testfixtures

import android.icu.text.Bidi
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.text.style.TextDirection

/**
 * Return [text] in the order a right-to-left paragraph draws it, read left to right, with the bidi controls dropped. A
 * Compose `Text` in a right-to-left layout lays its paragraph out right to left whatever its content
 * (`TextStyle.resolveDefaults`), so this is the order the screen shows. The node's own text layout is no witness for a
 * plain-string `Text`: the one its semantics expose is rebuilt without that default and follows the content instead.
 */
internal fun drawnRightToLeft(text: String): String = drawn(text, Bidi.RTL)

/** Return the text this node shows, joined across its text values. */
internal fun SemanticsNodeInteraction.shownText(): String =
    fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(separator = "") { it.text }

/**
 * Return the text this `Text` node shows in the order a right-to-left layout draws it, as [drawnRightToLeft] reads it,
 * with the paragraph direction the node's style asks for: a style that leaves the direction to the content
 * (`TextDirection.Content`) takes it from the text's first strong letter, falling back to the layout's; any other
 * leaves it right to left. The style is read off the node's text layout, which carries the style the `Text` was given.
 */
internal fun SemanticsNodeInteraction.drawnInRightToLeftLayout(): String {
    val layout = textLayout()
    val level =
        when (layout.layoutInput.style.textDirection) {
            TextDirection.Ltr -> Bidi.LTR
            TextDirection.ContentOrLtr -> Bidi.LEVEL_DEFAULT_LTR
            TextDirection.Content, TextDirection.ContentOrRtl -> Bidi.LEVEL_DEFAULT_RTL
            else -> Bidi.RTL
        }
    return drawn(layout.layoutInput.text.text, level)
}

private fun drawn(
    text: String,
    paragraphLevel: Byte,
): String = Bidi().apply { setPara(text, paragraphLevel, null) }.writeReordered(Bidi.REMOVE_BIDI_CONTROLS.toInt())
