package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.routing.RouteResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/** The routing clock the routing tests start from, in milliseconds on the boot clock. */
internal const val START_MS = 1_000_000L

/**
 * The answers of a fake planner, which the rerouter and the candidate finder call through a `route` lambda: [take]
 * records the call [C], moves the test's clock on by [computingMs] through [advanceClock], waits for the answer given
 * for its [key], and runs [beforeAnswering] just before it returns the answer, with no suspension in between. A call
 * that is cancelled while it waits sets [cancelled].
 */
internal class FakeRouteAnswers<C>(
    private val advanceClock: (Long) -> Unit,
) {
    private val recorded = mutableListOf<C>()
    private val answers = mutableMapOf<Int, CompletableDeferred<RouteResult>>()

    /** Every call, in order. */
    val calls: List<C> get() = recorded

    var computingMs = 0L

    var cancelled = false
        private set

    var beforeAnswering: () -> Unit = {}

    /** Give [result] to the call for [key], which has not been answered yet. */
    fun answer(
        key: Int,
        result: RouteResult,
    ) {
        answers.getOrPut(key) { CompletableDeferred() }.complete(result)
    }

    /** Give [result] to the call for the only key a rerouter's tests use. */
    fun answer(result: RouteResult) = answer(key = 0, result = result)

    /** Put [result] in place of the answer for [key], which a later call receives even when an earlier call had one. */
    fun replace(
        key: Int = 0,
        result: RouteResult,
    ) {
        answers[key] = CompletableDeferred(result)
    }

    /** Record [call] and return the answer for [key] once there is one. */
    suspend fun take(
        call: C,
        key: Int = 0,
    ): RouteResult {
        recorded += call
        advanceClock(computingMs)
        return try {
            answers.getOrPut(key) { CompletableDeferred() }.await().also { beforeAnswering() }
        } catch (e: CancellationException) {
            cancelled = true
            throw e
        }
    }
}
