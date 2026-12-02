package io.github.seijikohara.femto.testfixtures

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.OkHttpClient
import java.util.concurrent.CopyOnWriteArrayList

/** How long, in real time, a cancellation test waits for each step before it fails. */
internal const val CANCEL_WAIT_MS = 5_000L

private const val CANCEL_POLL_MS = 10L

/** An OkHttp client that keeps every call it makes, so a test can ask whether a call was cancelled. */
internal class CallRecorder {
    private val recorded = CopyOnWriteArrayList<Call>()

    val calls: List<Call> get() = recorded

    val client: OkHttpClient =
        OkHttpClient
            .Builder()
            .addInterceptor { chain ->
                recorded += chain.call()
                chain.proceed(chain.request())
            }.build()
}

/**
 * Run [block] on [Dispatchers.IO], cancel it once [ready] holds, and return what it ended with: its value, or what it
 * threw. Real threads and real time throughout, so a block that stays blocked after the cancel fails here instead of
 * passing under virtual time; each wait gives up after [CANCEL_WAIT_MS].
 */
internal fun <T> cancelOnceReady(
    ready: () -> Boolean,
    block: suspend () -> T,
): Result<T> =
    runBlocking {
        val outcome = CompletableDeferred<Result<T>>()
        val job = launch(Dispatchers.IO) { outcome.complete(runCatching { block() }) }
        withTimeout(CANCEL_WAIT_MS) { while (job.isActive && !ready()) delay(CANCEL_POLL_MS) }
        job.cancel()
        withTimeout(CANCEL_WAIT_MS) { job.join() }
        outcome.await()
    }
