package io.github.seijikohara.femto.ui.diagnostics

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.diagnostics.DiagnosticFact
import io.github.seijikohara.femto.data.diagnostics.DiagnosticSection
import io.github.seijikohara.femto.data.diagnostics.FactHealth
import io.github.seijikohara.femto.data.diagnostics.FactValue
import io.github.seijikohara.femto.data.diagnostics.SectionId
import io.github.seijikohara.femto.data.diagnostics.SectionPayload
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test

class DiagnosticsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val networkTitle = context.getString(R.string.diagnostics_section_network)
    private val appTitle = context.getString(R.string.diagnostics_section_app)

    private val failingNetworkSection =
        DiagnosticSection(
            SectionId.NETWORK,
            SectionPayload.Facts(
                listOf(DiagnosticFact("Connectivity", FactValue.Status("OFFLINE", FactHealth.ERROR))),
            ),
        )
    private val healthyAppSection =
        DiagnosticSection(
            SectionId.APP,
            SectionPayload.Facts(listOf(DiagnosticFact("Version", FactValue.Text("1.0 (debug)")))),
        )

    @Test
    fun error_section_starts_expanded() {
        setScreen(DiagnosticsUiState(sections = listOf(failingNetworkSection)))
        rule.onNodeWithText("OFFLINE").assertIsDisplayed()
    }

    @Test
    fun badge_shows_issue_count() {
        setScreen(DiagnosticsUiState(sections = listOf(failingNetworkSection)))
        rule.onNodeWithText("1").assertIsDisplayed()
    }

    @Test
    fun problems_only_hides_healthy_sections() {
        setScreen(
            DiagnosticsUiState(
                sections = listOf(healthyAppSection, failingNetworkSection),
                problemsOnly = true,
            ),
        )
        rule.onNodeWithText(appTitle).assertDoesNotExist()
        rule.onNodeWithText(networkTitle).assertIsDisplayed()
    }

    private fun setScreen(
        uiState: DiagnosticsUiState,
        onAction: (DiagnosticsAction) -> Unit = {},
    ) = rule.setContent {
        FemtoTheme {
            DiagnosticsScreen(
                uiState = uiState,
                onAction = onAction,
                onBack = {},
            )
        }
    }
}
