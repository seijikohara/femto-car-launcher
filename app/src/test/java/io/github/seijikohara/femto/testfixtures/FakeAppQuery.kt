package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.apps.AppEntry
import kotlinx.coroutines.channels.Channel

/**
 * App query for the apps panel's view-model tests. Each call counts, then waits until the test answers it with
 * [answer] or [fail]; answers serve the calls in order, and one given ahead of a call is kept for it. A test holds a
 * query open by not answering it yet.
 */
internal class FakeAppQuery {
    private val replies = Channel<Result<List<AppEntry>>>(Channel.UNLIMITED)

    /** The number of queries started so far. */
    var calls = 0
        private set

    suspend fun query(): List<AppEntry> {
        calls++
        return replies.receive().getOrThrow()
    }

    fun answer(apps: List<AppEntry>) {
        replies.trySend(Result.success(apps))
    }

    fun fail() {
        replies.trySend(Result.failure(IllegalStateException("pm died")))
    }
}
