package io.github.seijikohara.femto.testfixtures

import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import org.junit.Test
import kotlin.test.assertTrue

/** Falsifiability guards for the rectangle helpers every dashboard layout test leans on. */
class LayoutGeometryTest {
    @Test
    fun `the overlap check catches an overlap`() {
        // Falsifiability guard for the helper the matrix test leans on.
        assertTrue(DpRect(0.dp, 0.dp, 10.dp, 10.dp).overlaps(DpRect(9.dp, 9.dp, 20.dp, 20.dp)))
        assertTrue(!DpRect(0.dp, 0.dp, 10.dp, 10.dp).overlaps(DpRect(10.dp, 0.dp, 20.dp, 10.dp)))
    }

    @Test
    fun `the contain check holds a rectangle inside it, edges included, and refuses one that sticks out`() {
        assertTrue(DpRect(0.dp, 0.dp, 10.dp, 10.dp).contains(DpRect(0.dp, 0.dp, 10.dp, 10.dp)))
        assertTrue(!DpRect(0.dp, 0.dp, 10.dp, 10.dp).contains(DpRect(1.dp, 1.dp, 11.dp, 9.dp)))
    }
}
