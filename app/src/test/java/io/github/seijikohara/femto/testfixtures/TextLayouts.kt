package io.github.seijikohara.femto.testfixtures

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.text.TextLayoutResult
import kotlin.test.assertNotNull

/**
 * The text layout this node exposes, or null for a node that is not a laid-out text. The layout is not a semantics
 * property; the node offers it through an action that fills a list.
 */
internal fun SemanticsNode.textLayoutOrNull(): TextLayoutResult? =
    mutableListOf<TextLayoutResult>()
        .also { val _ = config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(it) }
        .firstOrNull()

/** The text layout of the node, which must exist and must expose one. */
internal fun SemanticsNodeInteraction.textLayout(): TextLayoutResult =
    assertNotNull(fetchSemanticsNode().textLayoutOrNull(), "the node exposed no text layout")
