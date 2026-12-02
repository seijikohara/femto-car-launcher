package io.github.seijikohara.femto.data.common

import kotlinx.coroutines.CancellationException

/**
 * Run [block] as [runCatching] does, handing any failure to [onFailure] (where the caller logs it), except a
 * [CancellationException], which is rethrown. [runCatching] traps cancellation too, and a cancelled coroutine must
 * propagate rather than be misread as a failure that logs and falls back. Inline, so [block] may suspend and may
 * `return@runCatchingUnlessCancelled`. This one catches every [Throwable], as [runCatching] does, where
 * [runCatchingExceptionsUnlessCancelled] catches [Exception] only: use this one where the code swallows everything.
 */
internal inline fun <T> runCatchingUnlessCancelled(
    onFailure: (Throwable) -> Unit,
    block: () -> T,
): Result<T> =
    runCatching(block).onFailure { error ->
        if (error is CancellationException) throw error
        onFailure(error)
    }

/**
 * Run [block] and return its value, or the [Exception] it threw as the failure, except a [CancellationException],
 * which is rethrown. Inline, so [block] may suspend. This one catches [Exception] only, so an [Error] propagates, where
 * [runCatchingUnlessCancelled] catches every [Throwable]: use this one only where the code catches `Exception`.
 */
internal inline fun <T> runCatchingExceptionsUnlessCancelled(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
