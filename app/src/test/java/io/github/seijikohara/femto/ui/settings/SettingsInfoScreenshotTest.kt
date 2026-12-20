package io.github.seijikohara.femto.ui.settings

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DisplaySettings
import io.github.seijikohara.femto.data.infopanel.SourceApproval
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.ScreenshotCompareOptions
import io.github.seijikohara.femto.testfixtures.SettingsForCapture
import io.github.seijikohara.femto.testfixtures.fakeKnownInfoSource
import io.github.seijikohara.femto.testfixtures.goldenPath
import io.github.seijikohara.femto.testfixtures.stringRes
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Panels category scrolled down to the info card's rows, which the unscrolled Panels golden (SettingsScreenshotTest)
 * does not reach: its switch and the place it takes at the top of the pane, and the info sources at its foot, an app
 * waiting for approval first and an allowed one after it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsInfoScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun settings_panels_info_head_unit() {
        setPanels()
        // The info card's switch at the top of the pane, the place choice below it.
        val titleText = stringRes(R.string.settings_group_panel_info)
        val title = rule.onNodeWithText(titleText)
        title.performScrollTo()
        val pane = rule.onNode(hasScrollAction() and hasAnyDescendant(hasText(titleText)))
        val offset = title.fetchSemanticsNode().boundsInRoot.top - pane.fetchSemanticsNode().boundsInRoot.top
        pane.performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy -> check(scrollBy(0f, offset)) }
        capture("settings-panels-head-unit-853x512-info")
    }

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun settings_panels_info_sources_head_unit() {
        setPanels()
        rule.onNodeWithText(ALLOWED_LABEL).performScrollTo()
        capture("settings-panels-head-unit-853x512-info-sources")
    }

    private fun setPanels() =
        rule.setContent {
            SettingsForCapture(
                initialCategory = SettingsCategoryId.PANELS,
                uiState =
                    SettingsUiState.Initial.copy(
                        display = DisplaySettings.Default.copy(showInfo = true),
                        infoSources =
                            listOf(
                                fakeKnownInfoSource(),
                                fakeKnownInfoSource(
                                    packageName = "com.example.charger",
                                    label = ALLOWED_LABEL,
                                    approval = SourceApproval.APPROVED,
                                ),
                            ),
                    ),
            )
        }

    private fun capture(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(filePath = goldenPath(name), roborazziOptions = ScreenshotCompareOptions)
    }

    private companion object {
        const val ALLOWED_LABEL = "Charger"
    }
}
