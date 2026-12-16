package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * What the metric row gives up as it narrows, with cells of known widths: 293 dp together, with seven gaps between
 * them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class MetricRowLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private var maxWidth by mutableStateOf(WIDE)

    @Before
    fun setRow() =
        rule.setContent {
            MetricRowLayout(
                speed = { Cell(SPEED, 100.dp) },
                distance = {
                    Cell("distanceRule", 1.dp)
                    Cell(DISTANCE, 60.dp)
                },
                average = {
                    Cell("averageRule", 1.dp)
                    Cell(AVERAGE, 50.dp)
                },
                separator = { Cell("rule", 1.dp) },
                since = { Cell(SINCE, 40.dp) },
                reset = { Cell(RESET, 40.dp) },
                modifier = Modifier.testTag(ROW).widthIn(max = maxWidth),
            )
        }

    @Test
    fun a_row_with_room_hugs_its_cells_at_the_usual_gap() {
        assertEquals(377.dp, rule.onNodeWithTag(ROW).getUnclippedBoundsInRoot().width)
        assertEquals(listOf(SPEED, DISTANCE, AVERAGE, SINCE, RESET), shownAt(WIDE))
    }

    @Test
    fun the_gaps_narrow_before_a_cell_goes() =
        assertEquals(listOf(SPEED, DISTANCE, AVERAGE, SINCE, RESET), shownAt(328.dp))

    @Test
    fun the_start_time_goes_first() = assertEquals(listOf(SPEED, DISTANCE, AVERAGE, RESET), shownAt(327.dp))

    @Test
    fun the_average_goes_next() = assertEquals(listOf(SPEED, DISTANCE, RESET), shownAt(282.dp))

    @Test
    fun the_distance_goes_last() = assertEquals(listOf(SPEED, RESET), shownAt(221.dp))

    @Test
    fun the_reset_ends_the_row_at_every_width() =
        listOf(328.dp, 327.dp, 282.dp, 221.dp).forEach { width ->
            shownAt(width)
            val reset = rule.onNodeWithTag(RESET).getUnclippedBoundsInRoot()
            assertEquals(width to 40.dp, reset.right to reset.width)
        }

    private fun shownAt(width: Dp): List<String> {
        rule.runOnIdle { maxWidth = width }
        rule.waitForIdle()
        return listOf(SPEED, DISTANCE, AVERAGE, SINCE, RESET).filter { rule.onNodeWithTag(it).isDisplayed() }
    }

    @Composable
    private fun Cell(
        tag: String,
        width: Dp,
    ) = Box(modifier = Modifier.testTag(tag).size(width, 36.dp))

    private companion object {
        val WIDE = 500.dp
        const val ROW = "row"
        const val SPEED = "speed"
        const val DISTANCE = "distance"
        const val AVERAGE = "average"
        const val SINCE = "since"
        const val RESET = "reset"
    }
}
