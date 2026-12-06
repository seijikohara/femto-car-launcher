package io.github.seijikohara.femto.ui.common

/**
 * Return whether this text matches a search: an empty [trimmedQuery] matches
 * everything, any other a case-insensitive substring. The app drawer and the
 * font picker share this rule. The caller trims the query once per filter
 * pass, not once per item.
 */
internal fun String.matchesQuery(trimmedQuery: String): Boolean =
    trimmedQuery.isEmpty() || contains(trimmedQuery, ignoreCase = true)
