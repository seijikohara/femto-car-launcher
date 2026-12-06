package io.github.seijikohara.femto.testfixtures

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.io.Closeable
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/** How long, in real time, a cancellation test waits for each step before it fails. */
internal const val CANCEL_WAIT_MS = 5_000L

private const val CANCEL_POLL_MS = 10L

/** The length a stalled body announces. */
internal const val STALLED_BODY_LENGTH = 1_000_000

/**
 * How much of a stalled body a [StalledBodyServer] sends before it stalls. More than one 64 KB chunk and less than the
 * body: the copy has written and is blocked on the rest.
 */
internal const val STALLED_SENT_BYTES = 100_000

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

/**
 * A one-connection HTTP/1.1 server whose answer stalls mid-body: a 200 with [headers] and a Content-Length of
 * [bodyLength], then only the first bytes of the body, [sentBytes], and then nothing, with the connection held open
 * until the client hangs up or the server is closed. A client reading on blocks until its call is cancelled.
 */
internal class StalledBodyServer(
    headers: Map<String, String> = emptyMap(),
    bodyLength: Long,
    private val sentBytes: ByteArray,
) : Closeable {
    private val serverSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    private val connection = AtomicReference<Socket?>()
    private val head =
        (listOf("HTTP/1.1 200 OK") + headers.map { (name, value) -> "$name: $value" } + "Content-Length: $bodyLength")
            .joinToString(separator = "\r\n", postfix = "\r\n\r\n")
            .toByteArray(Charsets.US_ASCII)

    init {
        thread(isDaemon = true, name = "StalledBodyServer") { serve() }
    }

    /** The URL of [path] on this server. */
    fun url(path: String): String =
        HttpUrl
            .Builder()
            .scheme("http")
            .host(checkNotNull(serverSocket.inetAddress.hostAddress))
            .port(serverSocket.localPort)
            .encodedPath(path)
            .build()
            .toString()

    // A socket error ends the thread quietly: it comes from close(), or from a client that hung up.
    private fun serve() {
        val _ = runCatching {
            serverSocket.accept().also(connection::set).use { socket ->
                val input = socket.getInputStream()
                input.skipRequestHead()
                socket.getOutputStream().run {
                    write(head)
                    write(sentBytes)
                    flush()
                }
                // Held until the client hangs up or close() ends it.
                while (input.read() != -1) continue
            }
        }
    }

    override fun close() {
        connection.get()?.close()
        serverSocket.close()
    }
}

// Reads up to the blank line that ends the request head; a GET sends nothing after it.
private fun InputStream.skipRequestHead() {
    val end = "\r\n\r\n".toByteArray(Charsets.US_ASCII)
    var matched = 0
    while (matched < end.size) {
        val next = read()
        if (next == -1) return
        matched =
            when (next.toByte()) {
                end[matched] -> matched + 1
                end[0] -> 1
                else -> 0
            }
    }
}
