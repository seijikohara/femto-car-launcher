package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.DashboardGeometry
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.ui.home.components.PanelVisibility
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Render the main dashboard at the sizes of its previews and assert it composes, measures and lays out without
 * breaking. The size is driven by a [Modifier.requiredSize] wrapper because the dashboard is purely
 * [androidx.compose.foundation.layout.BoxWithConstraints]-driven (no LocalConfiguration / window-size coupling), so the
 * wrapper fully controls the responsive split.
 *
 * Reaching the assertions means the whole tree composed without throwing at that size — the primary "no breakage"
 * signal; a layout that faulted (unbounded constraint, zero-weight arithmetic) would throw before them. The two
 * universal anchors confirm the core structure (map pane + dock) survived the size.
 * `LocationReading.NoPermission` keeps the map on its static fallback (no WebView), and no spectrum is passed, which
 * avoids the audio-visualizer path.
 *
 * This is a composition smoke test; pixel-level clipping and visual regression are the goldens' job, and the 640 dp
 * sizes are the ones no golden renders.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
internal class DashboardResponsiveTest(
    private val case: Case,
) {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun renders_without_breaking() {
        rule.setContent {
            FemtoTheme {
                Box(modifier = Modifier.requiredSize(case.geometry.widthDp.dp, case.geometry.heightDp.dp)) {
                    TestDashboard(
                        modifier = Modifier,
                        uiState = DashboardFixtures.state.copy(locationReading = LocationReading.NoPermission),
                        panels = case.panels,
                        dockPosition = case.dockPosition,
                    )
                }
            }
        }
        rule.waitForIdle()
        // assertExists, not assertIsDisplayed: requiredSize can exceed the test
        // window (the 640dp-tall portrait case in a 512dp window pushes the bottom
        // dock off-window), and on-window visibility is a window-size artifact,
        // not breakage. Presence in the semantics tree means the node composed
        // and laid out at the requested geometry — the size-independent
        // "rendered without breaking" signal.
        rule.onNodeWithText(stringRes(R.string.map_unavailable)).assertExists()
        rule.onNodeWithContentDescription(stringRes(R.string.nav_apps)).assertExists()
    }

    internal data class Case(
        val label: String,
        val geometry: DashboardGeometry,
        val dockPosition: DockPosition = DockPosition.BOTTOM,
        val panels: PanelVisibility = PanelVisibility(),
    ) {
        override fun toString() = label
    }

    companion object {
        private val headUnit = DashboardGeometries.all.single { it.qualifiers == DashboardGeometries.HEAD_UNIT_853X512 }

        // The DashboardScaffold previews: 16:9, 8:3 ultra-wide, 5:3 head unit, portrait phone, left-rail dock, and a
        // partial-visibility case.
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> =
            listOf(
                Case(DashboardGeometries.smallLandscape.id, DashboardGeometries.smallLandscape),
                Case(DashboardGeometries.smallUltrawide.id, DashboardGeometries.smallUltrawide),
                Case(headUnit.id, headUnit),
                Case(DashboardGeometries.smallPortrait.id, DashboardGeometries.smallPortrait),
                Case("${headUnit.id}-left-rail", headUnit, dockPosition = DockPosition.LEFT),
                Case("${headUnit.id}-calendar-hidden", headUnit, panels = PanelVisibility(calendar = false)),
            ).map { arrayOf<Any>(it) }
    }
}
