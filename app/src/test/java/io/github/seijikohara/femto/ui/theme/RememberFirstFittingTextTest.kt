package io.github.seijikohara.femto.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * [rememberFirstFittingText] measures each form at the floor and picks the first that fits: the longest form in a wide
 * slot, a shorter one as the slot narrows, and the last one when none fits. Native graphics, so the forms are measured
 * with real font metrics, as on a device. At mdpi a dp is a pixel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RememberFirstFittingTextTest {
    @get:Rule
    val rule = createComposeRule()

    private val forms = listOf("DECEMBER 2026", "DEC 2026", "DEC")

    private fun chosenIn(widthPx: Int): String {
        var chosen = ""
        rule.setContent {
            FemtoTheme {
                chosen =
                    rememberFirstFittingText(
                        texts = forms,
                        style = MaterialTheme.typography.eyebrowTight(),
                        maxWidthPx = widthPx,
                        minFontSize = FemtoDimens.GlanceTextSize,
                    )
            }
        }
        rule.waitForIdle()
        return chosen
    }

    @Test
    fun a_generous_width_takes_the_full_form() = assertEquals("DECEMBER 2026", chosenIn(widthPx = 400))

    @Test
    fun a_narrow_column_takes_the_abbreviated_month_and_year() = assertEquals("DEC 2026", chosenIn(widthPx = 70))

    @Test
    fun a_very_narrow_column_takes_the_month_alone() = assertEquals("DEC", chosenIn(widthPx = 30))

    @Test
    fun a_column_nothing_fits_takes_the_last_form() = assertEquals("DEC", chosenIn(widthPx = 1))
}
