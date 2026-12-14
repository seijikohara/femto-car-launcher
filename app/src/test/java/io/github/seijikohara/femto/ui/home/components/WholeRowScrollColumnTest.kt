package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The scrolling column of the calendar and weather cards ([WholeRowScrollColumn]): its viewport ends on a row
 * boundary however it is measured, it reports a caller's minimum with the remainder blank below the viewport, it wraps
 * to its preferred rows when left to size itself, and its scrolling stops with the last row flush to the viewport's
 * bottom edge. A row's kept-whole bottom (KeepWholeBottom), below its bottom edge or above it, moves the boundary,
 * not the rows below it.
 * Rows are 40 dp tall and 10 dp apart, so their bottom edges fall at 40, 90, 140, 190 and 240 dp; mdpi makes a dp one
 * pixel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-mdpi")
class WholeRowScrollColumnTest {
    @get:Rule
    val rule = createComposeRule()

    private val state = WholeRowScrollState()

    private var rowCount by mutableIntStateOf(ROW_COUNT)

    private fun setColumn(
        modifier: Modifier,
        preferredRows: Int = Int.MAX_VALUE,
    ) {
        rule.setContent {
            FemtoTheme {
                Box {
                    WholeRowScrollColumn(
                        state = state,
                        modifier = modifier.width(ColumnWidth).testTag(COLUMN_TAG),
                        rowGap = RowGap,
                        preferredRows = preferredRows,
                    ) {
                        repeat(rowCount) { index ->
                            Box(Modifier.fillMaxWidth().height(RowHeight).testTag(rowTag(index)))
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    // Scroll through the semantics action a screen reader uses.
    private fun scrollBy(y: Float) {
        rule.onNode(ScrollRegion).performSemanticsAction(SemanticsActions.ScrollBy) { action ->
            assertTrue(action(0f, y))
        }
        rule.waitForIdle()
    }

    private fun columnHeight(): Dp = rule.onNodeWithTag(COLUMN_TAG).getUnclippedBoundsInRoot().height

    @Test
    fun `the viewport ends on the last row that fits whole`() {
        // Row 3 ends at 140 dp and row 4 at 190 dp, past the 165 dp cap.
        setColumn(Modifier.heightIn(max = 165.dp))
        assertEquals(140.dp, columnHeight())
    }

    @Test
    fun `the viewport is empty when even the first row does not fit`() {
        setColumn(Modifier.heightIn(max = 30.dp))
        assertEquals(0.dp, columnHeight())
    }

    @Test
    fun `a fixed height is reported whole with the rows ending on a boundary inside it`() {
        setColumn(Modifier.height(165.dp))
        assertEquals(listOf(165.dp, 140), listOf(columnHeight(), state.viewportHeight))
    }

    @Test
    fun `a loosely measured column wraps its preferred rows`() {
        setColumn(Modifier.heightIn(max = 1000.dp), preferredRows = 2)
        assertEquals(90.dp, columnHeight())
    }

    @Test
    fun `a minimum taller than the preferred rows shows the whole rows inside it`() {
        // The aim is the 150 dp minimum, whose last whole row ends at 140 dp.
        setColumn(Modifier.heightIn(min = 150.dp, max = 1000.dp), preferredRows = 2)
        assertEquals(listOf(150.dp, 140), listOf(columnHeight(), state.viewportHeight))
    }

    @Test
    fun `a swipe up scrolls toward the last row and stops with it flush to the viewport`() {
        setColumn(Modifier.heightIn(max = 165.dp))
        repeat(SWIPES) { rule.onNodeWithTag(COLUMN_TAG).performTouchInput { swipeUp() } }
        rule.waitForIdle()

        val column = rule.onNodeWithTag(COLUMN_TAG).getUnclippedBoundsInRoot()
        val lastRow = rule.onNodeWithTag(rowTag(ROW_COUNT - 1), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(listOf(100, column.bottom), listOf(state.offset, lastRow.bottom))
    }

    @Test
    fun `the scroll-by action scrolls and clamps at both ends`() {
        setColumn(Modifier.heightIn(max = 165.dp))
        scrollBy(1000f)
        val atEnd = state.offset
        scrollBy(-1000f)
        assertEquals(listOf(100, 0), listOf(atEnd, state.offset))
    }

    @Test
    fun `the offset re-clamps when the rows shrink`() {
        setColumn(Modifier.heightIn(max = 165.dp))
        scrollBy(1000f)
        // Four rows end at 190 dp: 50 dp past the 140 dp viewport.
        rowCount = 4
        rule.waitForIdle()
        assertEquals(50, state.offset)
    }

    // Four 40 dp rows 10 dp apart. The second is a 30 dp layout under a 10 dp top padding that draws 60 dp down, so it
    // reaches 70 dp below the row's top through the padding. Rows stack at 0, 50, 100 and 150 dp; the boundaries fall
    // at 40, 140 and 190 dp: the overhang carries the second row's to 120 dp (not the row's own 90), inside the third
    // row, which starts at 100 dp, so the second row ends no viewport.
    private fun setOverhangColumn(maxHeight: Dp) {
        rule.setContent {
            FemtoTheme {
                Box {
                    WholeRowScrollColumn(
                        state = state,
                        modifier = Modifier.heightIn(max = maxHeight).width(ColumnWidth).testTag(COLUMN_TAG),
                        rowGap = RowGap,
                    ) {
                        Box(Modifier.fillMaxWidth().height(RowHeight))
                        KeepWholeRow(height = 30, keepWhole = 60, modifier = Modifier.padding(top = 10.dp))
                        Box(Modifier.fillMaxWidth().height(RowHeight).testTag(rowTag(2)))
                        Box(Modifier.fillMaxWidth().height(RowHeight))
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `an overhang keeps the rows' stacking and the boundary after it covers the overhang`() {
        setOverhangColumn(maxHeight = 145.dp)
        val thirdRowTop = rule.onNodeWithTag(rowTag(2), useUnmergedTree = true).getUnclippedBoundsInRoot().top
        assertEquals(listOf(140.dp, 100.dp), listOf(columnHeight(), thirdRowTop))
    }

    @Test
    fun `the viewport never ends inside the row an overhang reaches into`() {
        // The overhang's bottom, 120 dp, fits the cap, but it lies inside the third row.
        setOverhangColumn(maxHeight = 130.dp)
        assertEquals(40.dp, columnHeight())
    }

    @Test
    fun `the viewport never ends inside an overhang`() {
        // The row's own bottom edge, 90 dp, fits the cap; its overhang does not.
        setOverhangColumn(maxHeight = 115.dp)
        assertEquals(40.dp, columnHeight())
    }

    // A 40 dp row whose last 10 dp lie below what it keeps whole, then a 40 dp row 10 dp below it: the first boundary
    // falls at 30 dp and the first row's own bottom edge at 40 dp.
    private fun setTailColumn(
        modifier: Modifier,
        preferredRows: Int = Int.MAX_VALUE,
    ) {
        rule.setContent {
            FemtoTheme {
                Box {
                    WholeRowScrollColumn(
                        state = state,
                        modifier = modifier.width(ColumnWidth).testTag(COLUMN_TAG),
                        rowGap = RowGap,
                        preferredRows = preferredRows,
                    ) {
                        KeepWholeRow(height = 40, keepWhole = 30)
                        Box(Modifier.fillMaxWidth().height(RowHeight))
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `the viewport may end inside a row's tail where the aim does`() {
        // The 35 dp cap fits the boundary, 30 dp, not the row's own bottom edge, 40 dp.
        setTailColumn(Modifier.heightIn(max = 35.dp))
        assertEquals(listOf(35.dp, 35), listOf(columnHeight(), state.viewportHeight))
    }

    @Test
    fun `the viewport takes a row's whole tail where the aim has room for it`() {
        // The 70 dp height fits the first row down to its own bottom edge, not the second row (90 dp).
        setTailColumn(Modifier.height(70.dp))
        assertEquals(listOf(70.dp, 40), listOf(columnHeight(), state.viewportHeight))
    }

    @Test
    fun `a loosely measured column wraps its preferred rows with their tails`() {
        setTailColumn(Modifier.heightIn(max = 1000.dp), preferredRows = 1)
        assertEquals(listOf(40.dp, 40), listOf(columnHeight(), state.viewportHeight))
    }

    private companion object {
        const val COLUMN_TAG = "whole-row-column"
        const val ROW_COUNT = 5

        // Enough full-length swipes to reach the end of a 100 dp scroll.
        const val SWIPES = 3

        val ColumnWidth = 200.dp
        val RowHeight = 40.dp
        val RowGap = 10.dp

        val ScrollRegion = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

        fun rowTag(index: Int) = "row-$index"
    }
}

// A row [height] px tall that draws to [keepWhole] px below its top and reports that bottom through KeepWholeBottom.
@Composable
private fun KeepWholeRow(
    height: Int,
    keepWhole: Int,
    modifier: Modifier = Modifier,
) = Layout(content = {}, modifier = modifier.fillMaxWidth()) { _, constraints ->
    layout(constraints.maxWidth, height, mapOf(KeepWholeBottom to keepWhole)) {}
}
