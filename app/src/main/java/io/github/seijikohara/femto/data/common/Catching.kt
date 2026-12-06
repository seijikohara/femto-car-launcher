package io.github.seijikohara.femto.data.common

import kotlinx.coroutines.CancellationException

/**
 * Run [block] as [runCatching] does, handing any failure to [onFailure] (where the caller logs it), except a
 * [CancellationException], which is rethrown. [runCatching] traps cancellation too, and a cancelled coroutine must
 * propagate rather than be misread as a failure that logs and falls back. Inline, so [block] may suspend and may
 * `return@runCatchingUnlessCancelled`.
 */
internal inline fun <T> runCatchingUnlessCancelled(
    onFailure: (Throwable) -> Unit,
    block: () -> T,
): Result<T> =
    runCatching(block).onFailure { error ->
        if (error is CancellationException) throw error
        onFailure(error)
    }
