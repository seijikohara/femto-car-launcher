package io.github.seijikohara.femto.ui.settings.components

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DisplaySettings
import io.github.seijikohara.femto.data.infopanel.SourceApproval
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.SettingsForCapture
import io.github.seijikohara.femto.testfixtures.fakeKnownInfoSource
import io.github.seijikohara.femto.testfixtures.performClickAndSettle
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.settings.SettingsAction
import io.github.seijikohara.femto.ui.settings.SettingsCategoryId
import io.github.seijikohara.femto.ui.settings.SettingsUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

// The Panels category's info sources: an app waiting for approval says so, and its Allow button approves it.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class InfoSourcesRowsTest {
    @get:Rule
    val rule = createComposeRule()

    private val actions = mutableListOf<SettingsAction>()

    private fun setPanels(state: SettingsUiState) =
        rule.setContent {
            SettingsForCapture(
                initialCategory = SettingsCategoryId.PANELS,
                uiState = state,
                onAction = { actions += it },
            )
        }

    @Test
    fun a_waiting_source_says_it_waits_for_approval() {
        setPanels(INFO_ON.copy(infoSources = listOf(fakeKnownInfoSource())))
        rule.onNodeWithText(stringRes(R.string.settings_info_source_pending)).performScrollTo()
        rule.waitForIdle()
    }

    @Test
    fun allow_approves_the_source() {
        setPanels(INFO_ON.copy(infoSources = listOf(fakeKnownInfoSource())))
        rule
            .onNodeWithText(
                stringRes(R.string.settings_info_source_allow),
            ).performScrollTo()
            .performClickAndSettle(rule)
        assertEquals(
            listOf<SettingsAction>(
                SettingsAction.SetInfoSourceApproval(fakeKnownInfoSource().packageName, SourceApproval.APPROVED),
            ),
            actions,
        )
    }

    @Test
    fun the_sources_hide_with_the_info_card() {
        setPanels(
            SettingsUiState.Initial.copy(
                display = DisplaySettings.Default.copy(showInfo = false),
                infoSources = listOf(fakeKnownInfoSource()),
            ),
        )
        rule.onNodeWithText(stringRes(R.string.settings_info_source_pending)).assertDoesNotExist()
    }

    private companion object {
        val INFO_ON = SettingsUiState.Initial.copy(display = DisplaySettings.Default.copy(showInfo = true))
    }
}
