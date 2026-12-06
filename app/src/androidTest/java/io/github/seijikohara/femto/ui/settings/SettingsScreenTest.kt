package io.github.seijikohara.femto.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DisplaySettings
import io.github.seijikohara.femto.data.display.MapBackend
import io.github.seijikohara.femto.data.display.MapStyleSetting
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Assert.assertEquals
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
    private val mapBackendLabel = context.getString(R.string.settings_map_backend)
    private val glassBlurLabel = context.getString(R.string.settings_group_glass_blur)
    private val locationIntervalLabel = context.getString(R.string.settings_group_location_interval)
    private val googleMapsLabel = context.getString(R.string.settings_map_backend_googlemaps)
    private val googleMapsKeyLabel = context.getString(R.string.settings_google_maps_key)
    private val googleMapsKeyHintLabel = context.getString(R.string.settings_google_maps_key_hint)
    private val googleMapsKeySaveLabel = context.getString(R.string.settings_google_maps_key_save)
    private val googleMapsKeyClearLabel = context.getString(R.string.settings_google_maps_key_clear)
    private val googleMapsMapIdLabel = context.getString(R.string.settings_google_maps_map_id)
    private val googleMapsMapIdHintLabel = context.getString(R.string.settings_google_maps_map_id_hint)
    private val googleMapsMapIdSaveLabel = context.getString(R.string.settings_google_maps_map_id_save)
    private val googleMapsMapIdClearLabel = context.getString(R.string.settings_google_maps_map_id_clear)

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

    @Test
    fun selecting_googlemaps_with_no_key_switches_backend_and_opens_key_dialog() {
        // Selecting Google Maps when no key is stored must switch the backend immediately
        // (so the map area shows the missing-key notice) AND open the entry dialog.
        val actions = mutableListOf<SettingsAction>()
        setScreen(
            uiState =
                SettingsUiState.Initial.copy(
                    display = DisplaySettings.Default.copy(googleMapsApiKey = ""),
                ),
            onAction = { actions += it },
            category = R.string.settings_section_map,
        )
        optionOf(mapBackendLabel, googleMapsLabel).performScrollTo().performClick()
        rule.onNodeWithText(googleMapsKeyHintLabel).assertIsDisplayed()
        assertEquals(listOf(SettingsAction.SetMapBackend(MapBackend.GOOGLEMAPS)), actions)
    }

    @Test
    fun saving_google_key_in_dialog_dispatches_set_backend_then_save_key() {
        // Selecting Google Maps with no key dispatches SetMapBackend(GOOGLEMAPS)
        // immediately, then entering a key and tapping Save dispatches SaveGoogleMapsKey
        // (which also atomically persists the backend in the ViewModel).
        val actions = mutableListOf<SettingsAction>()
        setScreen(
            uiState =
                SettingsUiState.Initial.copy(
                    display = DisplaySettings.Default.copy(googleMapsApiKey = ""),
                ),
            onAction = { actions += it },
            category = R.string.settings_section_map,
        )
        optionOf(mapBackendLabel, googleMapsLabel).performScrollTo().performClick()
        // The disclosure is now plain body text and the field label duplicates the
        // dialog title, so target the only editable node (the OutlinedTextField).
        rule.onNode(hasSetTextAction()).performTextInput("AIzaNewKey")
        rule.onNodeWithText(googleMapsKeySaveLabel).performClick()
        assertEquals(
            listOf(SettingsAction.SetMapBackend(MapBackend.GOOGLEMAPS), SettingsAction.SaveGoogleMapsKey("AIzaNewKey")),
            actions,
        )
    }

    @Test
    fun clear_in_google_key_dialog_dispatches_clear_google_maps_key() {
        val actions = mutableListOf<SettingsAction>()
        setScreen(
            uiState =
                SettingsUiState.Initial.copy(
                    display =
                        DisplaySettings.Default.copy(
                            mapBackend = MapBackend.GOOGLEMAPS,
                            googleMapsApiKey = "AIzaOld",
                        ),
                ),
            onAction = { actions += it },
            category = R.string.settings_section_map,
        )
        rule.onNodeWithText(googleMapsKeyLabel).performScrollTo().performClick()
        rule.onNodeWithText(googleMapsKeyClearLabel).performClick()
        assertEquals(listOf(SettingsAction.ClearGoogleMapsKey), actions)
    }

    @Test
    fun saving_map_id_in_dialog_dispatches_set_google_maps_map_id() {
        // Entering a Map ID and tapping Save dispatches SetGoogleMapsMapId; unlike the
        // key, this does not switch the backend (the key already did).
        val actions = mutableListOf<SettingsAction>()
        setScreen(
            uiState =
                SettingsUiState.Initial.copy(
                    display =
                        DisplaySettings.Default.copy(
                            mapBackend = MapBackend.GOOGLEMAPS,
                            googleMapsApiKey = "AIzaTestKey",
                            googleMapsMapId = "",
                        ),
                ),
            onAction = { actions += it },
            category = R.string.settings_section_map,
        )
        rule.onNodeWithText(googleMapsMapIdLabel).performScrollTo().performClick()
        // The hint marks the dialog as open; the field label duplicates the row title,
        // so target the only editable node (the OutlinedTextField).
        rule.onNodeWithText(googleMapsMapIdHintLabel).assertIsDisplayed()
        rule.onNode(hasSetTextAction()).performTextInput("MAP_ID_99")
        rule.onNodeWithText(googleMapsMapIdSaveLabel).performClick()
        assertEquals(listOf(SettingsAction.SetGoogleMapsMapId("MAP_ID_99")), actions)
    }

    @Test
    fun clear_in_map_id_dialog_dispatches_clear_google_maps_map_id() {
        val actions = mutableListOf<SettingsAction>()
        setScreen(
            uiState =
                SettingsUiState.Initial.copy(
                    display =
                        DisplaySettings.Default.copy(
                            mapBackend = MapBackend.GOOGLEMAPS,
                            googleMapsApiKey = "AIzaTestKey",
                            googleMapsMapId = "MAP_ID_OLD",
                        ),
                ),
            onAction = { actions += it },
            category = R.string.settings_section_map,
        )
        rule.onNodeWithText(googleMapsMapIdLabel).performScrollTo().performClick()
        rule.onNodeWithText(googleMapsMapIdClearLabel).performClick()
        assertEquals(listOf(SettingsAction.ClearGoogleMapsMapId), actions)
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

    // The [option] toggle button of the inline choice titled [row]: the
    // buttons' row sits beside the title inside the row's segment.
    private fun optionOf(
        row: String,
        option: String,
    ) = rule.onNode(hasText(option) and hasParent(hasAnySibling(hasText(row))))
}
