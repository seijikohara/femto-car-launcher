package io.github.seijikohara.femto.ui.drawer

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.apps.DrawerIconSize
import io.github.seijikohara.femto.data.apps.DrawerLayout
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.MainLooperDrainRule
import io.github.seijikohara.femto.testfixtures.RequestedWindowSizeRule
import io.github.seijikohara.femto.testfixtures.fakeAppEntry
import io.github.seijikohara.femto.testfixtures.fakeMapsApp
import io.github.seijikohara.femto.testfixtures.fakeMusicApp
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertTrue

/**
 * The apps panel driven the way a person drives it: a tile, a pinned tile or a recent tapped, an app's menu and the
 * display-options menu opened from a long press or the overflow, the letter rail touched, and the loading, error and
 * empty states. The search's own contract is `AppsPanelSearchTest`; the goldens pin the tiles, pins and recents.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class AppsPanelTest {
    // The app menus and the display options open in popup windows, and the
    // search view's window holds a text field.
    @get:Rule(order = 0)
    val requestedWindowSizeRule = RequestedWindowSizeRule()

    // The loading indicator spins and the search field's cursor blinks past a test's end.
    @get:Rule(order = 1)
    val mainLooperDrainRule = MainLooperDrainRule()

    @get:Rule(order = 2)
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
        rule.onNodeWithContentDescription(stringRes(R.string.drawer_search)).performClick()
        rule.onNodeWithTag(APP_DRAWER_SEARCH_TEST_TAG).assertIsFocused()
    }

    // A node inside the expanded search view's results; the unfiltered panel
    // stays composed underneath it.
    private fun inResults(matcher: SemanticsMatcher) =
        rule.onNode(matcher and hasAnyAncestor(hasTestTag(APP_DRAWER_SEARCH_RESULTS_TEST_TAG)))

    // Open the display-options overflow (layout toggle + icon-size presets).
    private fun openDisplayOptions() = rule.onNodeWithTag(APP_DRAWER_ICON_SIZE_TEST_TAG).performClick()

    private val maps = fakeMapsApp()
    private val music = fakeMusicApp()

    @Test
    fun loading_renders_progress_indicator() {
        setPanel(uiState = AppDrawerUiState.Loading)
        rule.onNodeWithTag(APP_DRAWER_PROGRESS_TEST_TAG).assertIsDisplayed()
    }

    @Test
    fun collapse_button_dispatches_on_close() {
        var closed = false
        setPanel(uiState = AppDrawerUiState.Content(listOf(maps)), onClose = { closed = true })
        rule.onNodeWithContentDescription(stringRes(R.string.panel_collapse)).performClickAndSettle(rule)
        assertTrue(closed)
    }

    @Test
    fun content_renders_tiles_and_dispatches_component_name_on_tap() {
        setPanel(uiState = AppDrawerUiState.Content(listOf(maps)))
        rule.onNodeWithText(maps.label).assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(listOf(AppDrawerAction.Launch(maps.componentName)), actions)
    }

    @Test
    fun long_press_dispatches_pin_for_an_unpinned_app() {
        setPanel(uiState = AppDrawerUiState.Content(listOf(maps)))
        rule.onNodeWithText(maps.label).performTouchInput { longClick() }
        rule.onNodeWithText(stringRes(R.string.drawer_pin)).assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(listOf(AppDrawerAction.TogglePin(maps.componentName)), actions)
    }

    @Test
    fun layout_toggle_in_the_display_menu_dispatches() {
        setPanel(uiState = AppDrawerUiState.Content(listOf(maps)))
        openDisplayOptions()
        // In grid layout the menu offers the list layout.
        rule.onNodeWithText(stringRes(R.string.drawer_layout_list)).performClick()
        rule.waitForIdle()
        assertEquals(listOf(AppDrawerAction.ToggleLayout), actions)
    }

    @Test
    fun empty_content_shows_no_apps_message() {
        setPanel(uiState = AppDrawerUiState.Content(emptyList()))
        rule.onNodeWithText(stringRes(R.string.drawer_no_apps)).assertIsDisplayed()
    }

    @Test
    fun search_with_no_match_shows_no_matches_message() {
        setPanel(uiState = AppDrawerUiState.Content(listOf(maps)), layout = DrawerLayout.LIST)
        openSearch()
        rule.onNodeWithTag(APP_DRAWER_SEARCH_TEST_TAG).performTextInput("zzz")
        inResults(hasText(stringRes(R.string.drawer_no_matches))).assertIsDisplayed()
    }

    @Test
    fun pinned_apps_render_in_the_dock_and_launch_on_tap() {
        setPanel(
            uiState = AppDrawerUiState.Content(listOf(maps, music)),
            pinned = listOf(music.componentName.flattenToString()),
        )
        // The pinned app appears twice: once in the grid, once in the dock.
        assertEquals(2, rule.onAllNodesWithText(music.label).fetchSemanticsNodes().size)
        rule.onAllNodesWithText(music.label).onLast().performClick()
        rule.waitForIdle()
        assertEquals(listOf(AppDrawerAction.Launch(music.componentName)), actions)
    }

    @Test
    fun error_shows_retry_and_dispatches_on_tap() {
        setPanel(uiState = AppDrawerUiState.Error)
        rule.onNodeWithText(stringRes(R.string.drawer_load_error)).assertIsDisplayed()
        rule.onNodeWithText(stringRes(R.string.drawer_retry)).assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(listOf(AppDrawerAction.Refresh), actions)
    }

    @Test
    fun icon_size_menu_dispatches_the_selected_preset() {
        setPanel(uiState = AppDrawerUiState.Content(listOf(maps)))
        openDisplayOptions()
        rule.onNodeWithText(stringRes(R.string.drawer_icon_size_large)).assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(listOf(AppDrawerAction.SelectIconSize(DrawerIconSize.LARGE)), actions)
    }

    @Test
    fun content_renders_the_recent_row_and_launches_a_recent_on_tap() {
        // The recent app is not in the grid, so its tile is the only "Music" node.
        setPanel(uiState = AppDrawerUiState.Content(apps = listOf(maps), recentApps = listOf(music)))
        // DrawerSectionHeader upper-cases its label, so match the text in any case.
        rule.onNodeWithText(stringRes(R.string.drawer_recent_apps), ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText(music.label).assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(listOf(AppDrawerAction.Launch(music.componentName)), actions)
    }

    @Test
    fun the_recent_row_is_hidden_while_a_search_query_is_active() {
        val recentLabel = stringRes(R.string.drawer_recent_apps)
        setPanel(uiState = AppDrawerUiState.Content(apps = listOf(maps, music), recentApps = listOf(maps)))
        // Recents show while browsing...
        rule.onNodeWithText(recentLabel, ignoreCase = true).assertIsDisplayed()
        // ...and step aside once a query is active (the filtered list is the signal).
        openSearch()
        rule.onNodeWithTag(APP_DRAWER_SEARCH_TEST_TAG).performTextInput("ma")
        inResults(hasText(recentLabel, ignoreCase = true)).assertDoesNotExist()
    }

    @Test
    fun tapping_the_alphabet_rail_jumps_to_that_section() {
        // One app per letter A..Z: more than one bucket (so the rail shows) and a
        // list tall enough that the Z section starts well below the fold.
        val apps =
            ('A'..'Z').map { letter ->
                fakeAppEntry(packageName = "com.app$letter", className = ".Main", label = "$letter-app")
            }
        setPanel(uiState = AppDrawerUiState.Content(apps), layout = DrawerLayout.LIST)
        // The list starts at the top; the Z section is off-screen, so the only "Z" on
        // screen is the rail's own letter (the Z inline marker is not composed yet).
        rule.onNodeWithText("A-app").assertIsDisplayed()
        // A touch at the rail's "Z" letter resolves to the Z bucket (the rail scrubs
        // proportionally over its full height) and scrolls that section's app into view.
        rule.onNodeWithText("Z").performTouchInput {
            down(center)
            up()
        }
        rule.onNodeWithText("Z-app").assertIsDisplayed()
    }
}
