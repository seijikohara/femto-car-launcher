package io.github.seijikohara.femto.data.common

import org.junit.Test
import java.io.File
import kotlin.test.assertEquals

class AtomicFilesTest {
    // A sweep finds a write's leftover by this name, so the name must not drift.
    @Test
    fun `the temporary file sits beside its target with the tmp suffix`() {
        val dir = File("offline_map")

        assertEquals(File(dir, "index-v1.json.tmp"), File(dir, "index-v1.json").atomicTempSibling())
    }
}
