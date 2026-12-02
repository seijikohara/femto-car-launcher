package io.github.seijikohara.femto.data.common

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
 * body after it returns does not stop on a cancel.
 */
internal suspend fun Call.await(): Response =
    suspendCancellableCoroutine { continuation ->
        // Runs on the cancelling thread while execute() blocks this one; a cancelled call fails its blocked read.
        continuation.invokeOnCancellation { this@await.cancel() }
        runCatching { execute() }
            .onSuccess { response -> continuation.resume(response) { _, late, _ -> late.close() } }
            .onFailure { continuation.resumeWithException(it) }
    }
