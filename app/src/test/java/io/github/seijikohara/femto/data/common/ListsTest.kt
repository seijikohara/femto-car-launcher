package io.github.seijikohara.femto.data.common

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** [allOrNull], the all-or-nothing rule for lists read element by element: one gap drops the whole list. */
class ListsTest {
    @Test
    fun `a list without nulls comes back whole`() {
        assertEquals(listOf(1, 2, 3), listOf<Int?>(1, 2, 3).allOrNull())
    }

    @Test
    fun `one null makes the whole list null`() {
        assertNull(listOf(1, null, 3).allOrNull())
    }

    @Test
    fun `an empty list stays empty`() {
        assertEquals(emptyList(), emptyList<Int?>().allOrNull())
    }
}
