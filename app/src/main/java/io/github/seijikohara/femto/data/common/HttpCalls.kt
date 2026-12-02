package io.github.seijikohara.femto.data.common

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Response
import kotlin.coroutines.resumeWithException

/**
 * Execute this call and return its response, cancelling the call when the coroutine is cancelled: a request that
 * waits on a stalled server ends at once instead of at its timeout, and the caller sees the cancellation, never the
 * IOException that OkHttp throws in a cancelled call. A response that arrives after the cancellation is closed.
 *
 * The blocking [Call.execute] runs on the caller's thread, as a direct call does: [Call.enqueue] would move every
 * request onto OkHttp's own threads and under its per-host limit. The response wait is all this covers; reading the
 * body after it returns does not stop on a cancel, which [awaitUse] adds for a body worth stopping.
 */
internal suspend fun Call.await(): Response =
    suspendCancellableCoroutine { continuation ->
        // Runs on the cancelling thread while execute() blocks this one; a cancelled call fails its blocked read.
        continuation.invokeOnCancellation { this@await.cancel() }
        runCatching { execute() }
            .onSuccess { response -> continuation.resume(response) { _, late, _ -> late.close() } }
            .onFailure { continuation.resumeWithException(it) }
    }

/**
 * Execute this call as [await] does, hand the response to [block] and close it afterwards. The call is also cancelled
 * when the coroutine is cancelled while [block] runs, so a read blocked on a stalled body fails at once instead of at
 * its timeout; copyChunks turns that failed read into the cancellation. A read ended by the cancelled call becomes a
 * CancellationException only when the body is read through copyChunks, which checks the coroutine after a failed read;
 * any other read of the body throws the IOException.
 */
internal suspend fun <T> Call.awaitUse(block: suspend (Response) -> T): T =
    coroutineScope {
        val finished = CompletableDeferred<Unit>()
        // A watcher that a cancel of this scope ends, and nothing else before block returns. Unconfined and
        // undispatched, it is waiting before block starts, and it cancels the call on the cancelling thread rather
        // than waiting for a dispatcher thread that block's blocked read may hold.
        launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) { finished.await() }
            .invokeOnCompletion { cause -> if (cause != null) this@awaitUse.cancel() }
        try {
            await().use { response -> block(response) }
        } finally {
            finished.complete(Unit)
        }
    }
