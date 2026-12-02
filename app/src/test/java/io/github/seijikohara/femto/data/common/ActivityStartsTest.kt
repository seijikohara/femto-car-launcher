package io.github.seijikohara.femto.data.common

import android.content.ActivityNotFoundException
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ActivityStartsTest {
    @Test
    fun `a start that succeeds returns true without logging`() {
        val logged = mutableListOf<RuntimeException>()

        val started = survivingActivityStart(log = { logged += it }) {}

        assertTrue(started)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun `a start without a handler is logged and returns false`() {
        val logged = mutableListOf<RuntimeException>()
        val failure = ActivityNotFoundException()

        val started = survivingActivityStart(log = { logged += it }) { throw failure }

        assertFalse(started)
        assertEquals(listOf<RuntimeException>(failure), logged)
    }

    @Test
    fun `a start that is not permitted is logged and returns false`() {
        val logged = mutableListOf<RuntimeException>()
        val failure = SecurityException("not exported")

        val started = survivingActivityStart(log = { logged += it }) { throw failure }

        assertFalse(started)
        assertEquals(listOf<RuntimeException>(failure), logged)
    }

    @Test
    fun `any other exception propagates without logging`() {
        val logged = mutableListOf<RuntimeException>()
        val failure = IllegalStateException("broken")

        val thrown =
            assertFailsWith<IllegalStateException> { survivingActivityStart(log = { logged += it }) { throw failure } }

        assertSame(failure, thrown)
        assertTrue(logged.isEmpty())
    }
}
