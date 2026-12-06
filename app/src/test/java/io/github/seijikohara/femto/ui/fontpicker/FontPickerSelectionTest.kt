package io.github.seijikohara.femto.ui.fontpicker

import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.fonts.FontSlot
import io.github.seijikohara.femto.data.fonts.FontSource
import io.github.seijikohara.femto.data.fonts.GoogleFontFamily
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The font picker is a single-choice list: each row is a radio button, and only the
 * row of the chosen font reports itself selected to accessibility services.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
class FontPickerSelectionTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun setPicker(downloadFailed: Set<String> = emptySet()) {
        rule.setContent {
            FemtoTheme {
                FontPickerScreen(
                    uiState =
                        FontPickerUiState(
                            slot = FontSlot.LATIN,
                            selectedSource = FontSource.GoogleFonts(CHOSEN),
                            families =
                                listOf(
                                    GoogleFontFamily(OTHER, "Sans Serif", listOf("latin")),
                                    GoogleFontFamily(CHOSEN, "Sans Serif", listOf("latin")),
                                ),
                            downloadFailed = downloadFailed,
                            status = PickerStatus.READY,
                        ),
                    onAction = {},
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun the_chosen_font_row_is_a_selected_radio_button() {
        setPicker()

        rule
            .onNodeWithText(CHOSEN)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assertIsSelected()
    }

    @Test
    fun the_other_rows_are_not_selected() {
        setPicker()

        rule.onNodeWithText(OTHER).assertIsNotSelected()
        rule.onNodeWithText(context.getString(R.string.font_picker_system)).assertIsNotSelected()
    }

    // A chosen family whose download failed is not the font the theme renders,
    // so its row does not claim the selection (its check is hidden too).
    @Test
    fun a_chosen_family_whose_download_failed_is_not_selected() {
        setPicker(downloadFailed = setOf(CHOSEN))

        rule.onNodeWithText(CHOSEN).assertIsNotSelected()
    }

    private companion object {
        const val CHOSEN = "Inter"
        const val OTHER = "Roboto"
    }
}
