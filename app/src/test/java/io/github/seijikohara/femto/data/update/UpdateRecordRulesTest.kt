package io.github.seijikohara.femto.data.update

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpdateRecordRulesTest {
    // --- raisedTo ---------------------------------------------------------------

    @Test
    fun `raisedTo starts a missing record at the version`() = assertEquals(5, null.raisedTo(5))

    @Test
    fun `raisedTo lifts a lower record to the version`() = assertEquals(5, 3.raisedTo(5))

    @Test
    fun `raisedTo keeps an equal record`() = assertEquals(5, 5.raisedTo(5))

    @Test
    fun `raisedTo keeps a higher record`() = assertEquals(7, 7.raisedTo(5))

    // --- clearedBelow -----------------------------------------------------------

    @Test
    fun `clearedBelow leaves a missing record missing`() = assertNull(null.clearedBelow(5))

    @Test
    fun `clearedBelow clears a skip of an older build`() = assertNull(3.clearedBelow(5))

    @Test
    fun `clearedBelow keeps a skip of that very build`() = assertEquals(5, 5.clearedBelow(5))

    @Test
    fun `clearedBelow keeps a skip of a newer build`() = assertEquals(7, 7.clearedBelow(5))
}
