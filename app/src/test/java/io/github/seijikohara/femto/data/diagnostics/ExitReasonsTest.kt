package io.github.seijikohara.femto.data.diagnostics

import android.app.ApplicationExitInfo
import org.junit.Test
import java.lang.reflect.Modifier
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExitReasonsTest {
    // A constant a compileSdk bump adds fails this test until exitReasonName names it:
    // the crash history would otherwise print it as a bare REASON_n.
    @Test
    fun `exitReasonName maps every REASON constant to its suffix name`() {
        val reasons =
            ApplicationExitInfo::class.java.fields
                .filter {
                    Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType &&
                        it.name.startsWith("REASON_")
                }
        assertTrue(reasons.isNotEmpty(), "no REASON_ constant was found")
        val mismatches =
            reasons
                .map { it.name to exitReasonName(it.getInt(null)) }
                .filter { (name, printed) -> printed != name.removePrefix("REASON_") }
        assertEquals(emptyList(), mismatches)
    }

    @Test
    fun `exitReasonName falls back to REASON_n for a value with no known constant`() {
        assertEquals("REASON_999", exitReasonName(999))
    }
}
