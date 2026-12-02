package io.github.seijikohara.femto.data.common

import kotlinx.coroutines.CancellationException
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CatchingTest {
    @Test
    fun `a cancellation is rethrown and never reaches onFailure`() {
        val handed = mutableListOf<Throwable>()
        val cancellation = CancellationException("cancelled")

        val thrown =
            assertFailsWith<CancellationException> {
                runCatchingUnlessCancelled(onFailure = { handed += it }) { throw cancellation }
            }

        assertSame(cancellation, thrown)
        assertTrue(handed.isEmpty())
    }

    // An Error as well as an Exception: the helper catches what runCatching catches.
    @Test
    fun `any other throwable is handed to onFailure and returned as the failure`() {
        val handed = mutableListOf<Throwable>()
        val failures = listOf(IllegalStateException("broken"), StackOverflowError("deep"))

        val results =
            failures.map { failure ->
                runCatchingUnlessCancelled(onFailure = { handed += it }) { throw failure }
            }

        assertEquals(failures, handed)
        assertEquals(failures, results.map { it.exceptionOrNull() })
    }

    @Test
    fun `a value is returned without calling onFailure`() {
        val handed = mutableListOf<Throwable>()

        val result = runCatchingUnlessCancelled(onFailure = { handed += it }) { 42 }

        assertEquals(Result.success(42), result)
        assertTrue(handed.isEmpty())
    }

    @Test
    fun `the Exception-only helper returns an exception as the failure`() {
        val failure = IllegalStateException("broken")

        val result = runCatchingExceptionsUnlessCancelled<Int> { throw failure }

        assertSame(failure, result.exceptionOrNull())
    }

    @Test
    fun `the Exception-only helper rethrows a cancellation`() {
        val cancellation = CancellationException("cancelled")

        val thrown =
            assertFailsWith<CancellationException> { runCatchingExceptionsUnlessCancelled<Int> { throw cancellation } }

        assertSame(cancellation, thrown)
    }

    // Unlike runCatchingUnlessCancelled: the sites it serves caught Exception, so an Error must still reach the caller.
    @Test
    fun `the Exception-only helper lets an Error through`() {
        val error = StackOverflowError("deep")

        val thrown = assertFailsWith<StackOverflowError> { runCatchingExceptionsUnlessCancelled<Int> { throw error } }

        assertSame(error, thrown)
    }
}
