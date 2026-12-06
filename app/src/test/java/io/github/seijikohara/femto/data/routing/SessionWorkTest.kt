@file:OptIn(ExperimentalCoroutinesApi::class) // runCurrent below.

package io.github.seijikohara.femto.data.routing

import io.github.seijikohara.femto.testfixtures.fakeRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [runUntilOrNull], which binds the rerouter's and the candidate finder's work to a session: a session that has ended, or
 * ends while the work runs, stops the work and gives null; work that ends first gives its answer; the work's own
 * failure and the caller's cancellation pass through.
 */
class SessionWorkTest {
    private val store = ActiveRouteStore()
    private val gate = CompletableDeferred<Unit>()
    private var workCancelled = false

    private fun startSession(): Long = store.start(fakeRoute(), DESTINATION, RouteConditions(), reference = null)

    // Answers once [gate] opens, and notes a cancellation on its way out.
    private suspend fun gatedWork(): String =
        try {
            gate.await()
            ANSWER
        } catch (e: CancellationException) {
            workCancelled = true
            throw e
        }

    @Test
    fun `a session that has already ended stops the work and gives null`() =
        runTest {
            val session = startSession()
            store.clear()

            val run = backgroundScope.async { store.runUntilOrNull({ it?.session != session }) { gatedWork() } }
            runCurrent()

            assertTrue(run.isCompleted)
            assertNull(run.await())
            assertTrue(workCancelled)
        }

    @Test
    fun `a session that ends while the work runs stops it and gives null`() =
        runTest {
            val session = startSession()
            val run = backgroundScope.async { store.runUntilOrNull({ it?.session != session }) { gatedWork() } }
            runCurrent()
            assertFalse(run.isCompleted)

            store.clear()
            runCurrent()

            assertTrue(run.isCompleted)
            assertNull(run.await())
            assertTrue(workCancelled)
        }

    @Test
    fun `work that ends before the session gives its answer`() =
        runTest {
            val session = startSession()
            gate.complete(Unit)

            assertEquals(ANSWER, store.runUntilOrNull({ it?.session != session }) { gatedWork() })
        }

    @Test
    fun `a failure of the work reaches the caller`() =
        runTest {
            val session = startSession()

            val failure =
                assertFailsWith<IllegalStateException> {
                    store.runUntilOrNull<String>({ it?.session != session }) { error("planner broke") }
                }

            assertEquals("planner broke", failure.message)
        }

    @Test
    fun `a cancelled caller cancels the work and gets the cancellation`() =
        runTest {
            val session = startSession()
            var thrown: Throwable? = null
            val caller =
                backgroundScope.launch {
                    try {
                        store.runUntilOrNull({ it?.session != session }) { gatedWork() }
                    } catch (e: CancellationException) {
                        thrown = e
                        throw e
                    }
                }
            runCurrent()

            caller.cancel()
            runCurrent()

            assertTrue(workCancelled)
            assertTrue(thrown is CancellationException)
        }

    private companion object {
        const val ANSWER = "found"
        val DESTINATION = RoutePoint(1.0, 1.0)
    }
}
