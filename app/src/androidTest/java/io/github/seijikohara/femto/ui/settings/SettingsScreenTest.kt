package io.github.seijikohara.femto.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DisplaySettings
import io.github.seijikohara.femto.data.display.MapStyleSetting
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test

class SettingsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fullscreenLabel = context.getString(R.string.settings_group_fullscreen)
    private val themeLabel = context.getString(R.string.settings_group_theme)
    private val lightSchemeLabel = context.getString(R.string.settings_group_map_scheme_light)
    private val darkSchemeLabel = context.getString(R.string.settings_group_map_scheme_dark)
    private val mapStyleLabel = context.getString(R.string.settings_group_map_style)
    private val glassBlurLabel = context.getString(R.string.settings_group_glass_blur)
    private val locationIntervalLabel = context.getString(R.string.settings_group_location_interval)

    @Test
    fun renders_fullscreen_row() {
        setScreen(category = R.string.settings_section_screen)
        rule.onNodeWithText(fullscreenLabel).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun appearance_category_is_selected_by_default() {
        // Appearance is the master-detail layout's default category (both the
        // wide rail and the narrow list start on it), so its rows show without
        // any navigation — no `category` passed to setScreen here.
        setScreen()
        rule.onNodeWithText(themeLabel).assertIsDisplayed()
    }

    @Test
    fun glass_blur_row_is_shown() {
        setScreen(category = R.string.settings_section_appearance)
        rule.onNodeWithText(glassBlurLabel).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun location_interval_row_is_shown() {
        setScreen(category = R.string.settings_section_location)
        rule.onNodeWithText(locationIntervalLabel).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun auto_map_style_shows_both_scheme_rows() {
        // AUTO can use either scheme (the system theme decides), so both rows show.
        setScreen(
            uiState =
                SettingsUiState.Initial.copy(
                    display = DisplaySettings.Default.copy(mapStyle = MapStyleSetting.AUTO),
                ),
            category = R.string.settings_section_appearance,
        )
        rule.onNodeWithText(lightSchemeLabel).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(darkSchemeLabel).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun map_style_override_choice_hidden_when_matching_app_theme() {
        // mapStyle == AUTO means "match app theme" is on, so the override
        // Light/Dark choice row must not be present.
        setScreen(
            uiState =
                SettingsUiState.Initial.copy(
                    display = DisplaySettings.Default.copy(mapStyle = MapStyleSetting.AUTO),
                ),
            category = R.string.settings_section_appearance,
        )
        rule.onNodeWithText(mapStyleLabel).assertDoesNotExist()
    }

    private fun setScreen(
        uiState: SettingsUiState = SettingsUiState.Initial,
        onAction: (SettingsAction) -> Unit = {},
        onOpenDocument: (SettingsDocument) -> Unit = {},
        darkTheme: Boolean = false,
        // The category to navigate to right after composing, or null to leave the
        // screen on its initial state (the wide rail's default selection / the
        // narrow layout's category list).
        category: Int? = null,
    ) {
        rule.setContent {
            FemtoTheme(darkTheme = darkTheme) {
                SettingsScreen(
                    uiState = uiState,
                    onAction = onAction,
                    onBack = {},
                    destinations = SettingsDestinations.None.copy(openDocument = { onOpenDocument(it) }),
                )
            }
        }
        if (category != null) {
            navigateToCategory(category)
        }
    }

    // Selects [titleRes]'s category via its "Select <title>" click target
    // (SettingsCategoryRail / SettingsCategoryList). Works in both master-detail shapes: in the wide
    // layout the rail is always visible, so this just changes the selection; in
    // the narrow layout the category list is showing until this tap, which also
    // navigates to the detail view — either way, the category's rows are
    // composed and reachable afterward.
    private fun navigateToCategory(titleRes: Int) {
        rule.onNodeWithContentDescription(selectDescription(titleRes)).performScrollTo().performClick()
    }

    private fun selectDescription(titleRes: Int) =
        context.getString(R.string.settings_category_select, context.getString(titleRes))
}
