package io.github.seijikohara.femto.data.common

import io.github.seijikohara.femto.testfixtures.CANCEL_WAIT_MS
import io.github.seijikohara.femto.testfixtures.CallRecorder
import io.github.seijikohara.femto.testfixtures.cancelOnceReady
import io.github.seijikohara.femto.testfixtures.loopbackHttpUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.BufferedSource
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertIs
import kotlin.test.assertTrue

// Real threads: execute() blocks an IO thread while the cancel arrives from another.
class HttpCallsTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `a cancel while the server stalls cancels the call`() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val recorder = CallRecorder()

        val outcome =
            cancelOnceReady(ready = { server.requestCount > 0 }) { recorder.client.newCall(request()).await() }

        assertIs<CancellationException>(outcome.exceptionOrNull())
        assertTrue(recorder.calls.single().isCanceled())
    }

    @Test
    fun `a response that arrives after the cancel is closed`() {
        server.enqueue(MockResponse().setBody("late"))
        val closed = AtomicBoolean(false)
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    chain.proceed(chain.request()).let { response ->
                        response.newBuilder().body(CloseRecordingBody(response.body, closed)).build()
                    }
                }.build()

        val outcome =
            runBlocking {
                val result = CompletableDeferred<Result<Response>>()
                launch(Dispatchers.IO) {
                    val self = coroutineContext.job
                    // The dispatcher goes idle after OkHttp's own check for a cancelled call, just before execute()
                    // returns the response: a cancel there reaches await() alone.
                    client.dispatcher.idleCallback = Runnable { self.cancel() }
                    result.complete(runCatching { client.newCall(request()).await() })
                }
                withTimeout(CANCEL_WAIT_MS) { result.await() }
            }

        assertIs<CancellationException>(outcome.exceptionOrNull())
        assertTrue(closed.get())
    }

    private fun request(): Request = Request.Builder().url(server.loopbackHttpUrl("/forecast")).build()

    private class CloseRecordingBody(
        private val delegate: ResponseBody,
        private val closed: AtomicBoolean,
    ) : ResponseBody() {
        override fun contentType() = delegate.contentType()

        override fun contentLength() = delegate.contentLength()

        override fun source(): BufferedSource = delegate.source()

        override fun close() {
            closed.set(true)
            delegate.close()
        }
    }
}
