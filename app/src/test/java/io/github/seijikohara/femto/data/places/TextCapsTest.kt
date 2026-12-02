package io.github.seijikohara.femto.data.places

import org.junit.Test
import kotlin.test.assertEquals

class TextCapsTest {
    // U+1F600 (grinning face) is one code point and two UTF-16 chars: a surrogate pair.
    private val grin = String(Character.toChars(0x1F600))

    @Test
    fun `a cut through a surrogate pair drops its high half`() {
        assertEquals("ab", "ab$grin".takeWhole(3))
    }

    @Test
    fun `a cut right after a surrogate pair keeps the pair whole`() {
        assertEquals("ab$grin", "ab${grin}c".takeWhole(4))
    }

    @Test
    fun `a text within the cap is returned as it is`() {
        assertEquals("ab$grin", "ab$grin".takeWhole(10))
    }
}
