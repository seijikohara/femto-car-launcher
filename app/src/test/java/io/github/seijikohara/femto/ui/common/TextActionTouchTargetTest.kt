package io.github.seijikohara.femto.ui.common

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The automotive touch floor (AGENTS.md#automotive-overrides) on text actions that carry no container of their own:
 * a dialog button with a label shorter than the floor still takes the full target both ways.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class TextActionTouchTargetTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `a short-label dialog button is a full-size touch target`() {
        rule.setContent {
            FemtoTheme {
                MessageDialog(title = null, text = MESSAGE, confirmLabel = SHORT_LABEL, onConfirm = {}, onDismiss = {})
            }
        }

        rule
            .onNodeWithText(SHORT_LABEL)
            .assertWidthIsAtLeast(FemtoDimens.MinTouchTarget)
            .assertHeightIsAtLeast(FemtoDimens.MinTouchTarget)
    }

    private companion object {
        const val MESSAGE = "Saved."
        const val SHORT_LABEL = "OK"
    }
}
