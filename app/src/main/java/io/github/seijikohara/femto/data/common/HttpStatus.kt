package io.github.seijikohara.femto.data.common

import okhttp3.Response

// HttpURLConnection predates RFC 6585 and has no constant for 429. Shared by
// every client under data/ that honours a server's throttle.
internal const val HTTP_TOO_MANY_REQUESTS = 429

// A longer Retry-After is taken as a day: far beyond any wait these servers
// ask for, and it keeps the conversion to milliseconds from overflowing into
// a horizon in the past.
private const val MAX_RETRY_AFTER_SECONDS = 24L * 60 * 60

/**
 * Return the wait this response's `Retry-After` header asks for, in milliseconds and at most a day; or null when the
 * header is absent, negative, or in the HTTP-date form. Each client decides what a null wait means.
 */
internal fun Response.retryAfterMsOrNull(): Long? =
    header("Retry-After")
        ?.trim()
        ?.toLongOrNull()
        ?.takeIf { it >= 0 }
        ?.coerceAtMost(MAX_RETRY_AFTER_SECONDS)
        ?.let { it * 1000 }
