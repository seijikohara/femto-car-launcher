package io.github.seijikohara.femto.data.places

/**
 * Return at most [maxChars] UTF-16 chars of this string, one fewer when the cut would leave the high half of a
 * surrogate pair at the end. A received text and a saved place name share the cut, so neither ever ends on half a
 * character.
 */
internal fun String.takeWhole(maxChars: Int): String =
    take(maxChars).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }
