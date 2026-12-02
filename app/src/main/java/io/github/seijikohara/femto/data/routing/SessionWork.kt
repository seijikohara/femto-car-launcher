package io.github.seijikohara.femto.data.routing

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Run [block] until [ended] holds for the active route, and return what [block] returned; null when [ended] stopped it.
 *
 * Work bound to a session holds the single planner, so it stops as soon as its session ends, which frees the planner
 * for whatever ended it. The watch runs beside [block], so a route that has already ended stops [block] at its first
 * suspension. A failure of [block] and a cancellation of the caller pass through to the caller.
 */
internal suspend fun <T : Any> ActiveRouteStore.runUntilOrNull(
    ended: (ActiveRoute?) -> Boolean,
    block: suspend () -> T,
): T? =
    coroutineScope {
        var result: T? = null
        val work = launch { result = block() }
        val watch =
            launch {
                active.first { ended(it) }
                work.cancel()
            }
        work.join()
        watch.cancel()
        result
    }
