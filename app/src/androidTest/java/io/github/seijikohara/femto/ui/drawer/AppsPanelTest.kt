package io.github.seijikohara.femto.ui.drawer

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.seijikohara.femto.data.apps.DrawerLayout
import io.github.seijikohara.femto.testfixtures.fakeMapsApp
import io.github.seijikohara.femto.testfixtures.fakeMusicApp
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test

class AppsPanelTest {
    @get:Rule
    val rule = createComposeRule()

    // Every action the panel dispatches, in order.
    private val actions = mutableListOf<AppDrawerAction>()

    // Render AppsPanel with sensible defaults; each test overrides only the
    // input it varies (testing.md: no per-test panel-arg boilerplate).
    private fun setPanel(
        uiState: AppDrawerUiState,
        layout: DrawerLayout = DrawerLayout.GRID,
        pinned: List<String> = emptyList(),
        onClose: () -> Unit = {},
    ) = rule.setContent {
        FemtoTheme {
            AppsPanel(
                uiState =
                    AppsPanelUiState(
                        apps = uiState,
                        options = DrawerOptions.Default.copy(layout = layout, pinned = pinned),
                    ),
                onAction = { actions += it },
                onClose = onClose,
            )
        }
    }

    // Open the expanded search view from the top bar's search button. The field
    // must hold focus there: performTextInput bypasses the IME, so typing alone
    // would not prove the view is the one taking input.
    private fun openSearch() {
        rule.onNodeWithContentDescription("Search").performClick()
        rule.onNodeWithTag(APP_DRAWER_SEARCH_TEST_TAG).assertIsFocused()
    }

    // A node inside the expanded search view's results; the unfiltered panel
    // stays composed underneath it.
    private fun inResults(matcher: SemanticsMatcher) =
        rule.onNode(matcher and hasAnyAncestor(hasTestTag(APP_DRAWER_SEARCH_RESULTS_TEST_TAG)))

    private val maps = fakeMapsApp()
    private val music = fakeMusicApp()

    @Test
    fun search_filters_apps_by_label() {
        setPanel(uiState = AppDrawerUiState.Content(listOf(maps, music)), layout = DrawerLayout.LIST)
        openSearch()
        rule.onNodeWithTag(APP_DRAWER_SEARCH_TEST_TAG).performTextInput("mu")
        inResults(hasText("Music")).assertIsDisplayed()
        inResults(hasText("Maps")).assertDoesNotExist()
    }
}
