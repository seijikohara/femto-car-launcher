package io.github.seijikohara.femto.ui.destination.components

import androidx.compose.ui.unit.dp
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.test.assertEquals

/**
 * Decision table for [actionsStacked], which moves a saved place row's buttons under its content: each button takes
 * one 64 dp touch target, and the buttons stack only when the content left beside them would be narrower than its
 * minimum. The widths are in dp, as the rows measure them (the rename row: two buttons, no chrome, a 160 dp field;
 * the display row: up to three buttons, 50 dp of pin and padding, a 100 dp text column).
 */
@RunWith(Parameterized::class)
internal class ActionsStackedTest(
    private val rowWidthDp: Float,
    private val actionCount: Int,
    private val contentChromeDp: Float,
    private val minContentDp: Float,
    private val expected: Boolean,
) {
    @Test
    fun `stacks the buttons only when the content beside them would be too narrow`() {
        assertEquals(
            expected,
            actionsStacked(
                rowWidth = rowWidthDp.dp,
                actionCount = actionCount,
                contentChrome = contentChromeDp.dp,
                minContent = minContentDp.dp,
            ),
        )
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "row={0} actions={1} chrome={2} min={3} -> {4}")
        fun cases(): List<Array<Any>> =
            listOf(
                // The rename row at 800x480 and MEDIUM: a 246 dp field stays beside Save and Cancel.
                arrayOf(374f, 2, 0f, 160f, false),
                // The rename row at LARGE: a 146 dp field would be too narrow.
                arrayOf(274f, 2, 0f, 160f, true),
                // A field exactly at its minimum stays beside the buttons.
                arrayOf(288f, 2, 0f, 160f, false),
                arrayOf(287.5f, 2, 0f, 160f, true),
                // The display row at 800x480 and MEDIUM: a 142 dp text column beside three buttons.
                arrayOf(384f, 3, 50f, 100f, false),
                // The display row at LARGE: a 42 dp text column would be too narrow.
                arrayOf(284f, 3, 50f, 100f, true),
                // The chrome counts: a 300 dp row stacks with it and keeps its buttons beside the text without it.
                arrayOf(300f, 3, 50f, 100f, true),
                arrayOf(300f, 3, 0f, 100f, false),
                // One button leaves more room than three.
                arrayOf(284f, 1, 50f, 100f, false),
            )
    }
}
