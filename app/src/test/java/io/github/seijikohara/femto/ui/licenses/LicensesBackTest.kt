package io.github.seijikohara.femto.ui.licenses

import androidx.activity.ComponentDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.RequestedWindowSizeRule
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.common.FemtoModalSheet
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog
import kotlin.test.assertFalse

/**
 * The system Back on a licence's text returns to the list, as the on-screen
 * arrow does: it closed the whole sheet. Back reaches the sheet's window, so the
 * press goes through that window's dispatcher.
 */
@RunWith(RobolectricTestRunner::class)
class LicensesBackTest {
    // The sheet opens its own window.
    @get:Rule(order = 0)
    val requestedWindowSizeRule = RequestedWindowSizeRule()

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private var uiState by mutableStateOf(LicensesUiState(isLoading = false, libraries = listOf(ITEM), selected = ITEM))
    private var dismissed = false

    @Test
    fun back_on_a_licence_shows_the_list_and_keeps_the_sheet_open() {
        rule.setContent {
            FemtoTheme {
                FemtoModalSheet(onDismiss = { dismissed = true }, fullscreen = false, heightFraction = 0.9f) {
                    LicensesScreen(
                        uiState = uiState,
                        onAction = { action ->
                            if (action == LicensesAction.ClearSelection) uiState = uiState.copy(selected = null)
                        },
                        onBack = { dismissed = true },
                    )
                }
            }
        }
        rule.waitForIdle()

        rule.runOnIdle { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()

        rule.onNodeWithText(stringRes(R.string.licenses_title)).assertExists()
        assertFalse(dismissed)
    }

    private companion object {
        val ITEM =
            LicenseItem(
                id = "example",
                name = "Example library",
                licenseName = "Apache License 2.0",
                licenseText = "Licensed under the Apache License.",
                url = null,
            )
    }
}
