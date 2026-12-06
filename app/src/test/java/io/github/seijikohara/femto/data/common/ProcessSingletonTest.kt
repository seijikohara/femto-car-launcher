package io.github.seijikohara.femto.data.common

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

@RunWith(RobolectricTestRunner::class)
class ProcessSingletonTest {
    private val application: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `every call returns the instance the first call created`() {
        val created = AtomicInteger()
        val singleton = ProcessSingleton { _ -> Any().also { created.incrementAndGet() } }

        val first = singleton.get(application)

        assertSame(first, singleton.get(application))
        assertSame(first, singleton.get(ContextWrapper(application)))
        assertEquals(1, created.get())
    }

    @Test
    fun `create receives the application context, not the caller's`() {
        val received = AtomicReference<Context>()
        val singleton = ProcessSingleton { app -> Any().also { received.set(app) } }

        singleton.get(ContextWrapper(application))

        assertSame(application, received.get())
    }

    @Test
    fun `a call waiting on the first creation gets that instance instead of creating another`() {
        val creating = CountDownLatch(1)
        val release = CountDownLatch(1)
        val created = AtomicInteger()
        val singleton =
            ProcessSingleton { _ ->
                created.incrementAndGet()
                creating.countDown()
                release.await()
                Any()
            }
        val firstResult = AtomicReference<Any>()
        val secondResult = AtomicReference<Any>()

        val first = thread { firstResult.set(singleton.get(application)) }
        creating.await()
        // The first thread holds the lock inside create, so the second must block on it before create returns.
        val second = thread { secondResult.set(singleton.get(application)) }
        val deadline = System.nanoTime() + WAIT_NANOS
        while (second.state != Thread.State.BLOCKED && System.nanoTime() < deadline) Thread.yield()
        assertEquals(Thread.State.BLOCKED, second.state)
        release.countDown()
        first.join()
        second.join()

        assertEquals(1, created.get())
        assertSame(firstResult.get(), secondResult.get())
    }

    @Test
    fun `a create that throws caches nothing and the next call tries again`() {
        val failure = IllegalStateException("cannot open")
        val attempts = AtomicInteger()
        val singleton =
            ProcessSingleton { _ ->
                if (attempts.incrementAndGet() == 1) throw failure
                Any()
            }

        val thrown = assertFailsWith<IllegalStateException> { singleton.get(application) }
        val instance = singleton.get(application)

        assertSame(failure, thrown)
        assertSame(instance, singleton.get(application))
        assertEquals(2, attempts.get())
    }

    private companion object {
        const val WAIT_NANOS = 10_000_000_000L
    }
}
