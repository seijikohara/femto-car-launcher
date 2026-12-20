package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.seijikohara.femto.data.infopanel.InfoPanelSnapshot
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.ScreenshotCompareOptions
import io.github.seijikohara.femto.testfixtures.goldenPath
import io.github.seijikohara.femto.ui.home.components.InfoCard
import io.github.seijikohara.femto.ui.home.components.InfoPanel
import io.github.seijikohara.femto.ui.home.components.sampleInfoSnapshot
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The info card and its full-size panel on the head unit, light and dark, from the sample snapshot: a warning value
 * and an open trunk lifted to the top, a stale value dimmed with its age, and a text line. The dark captures draw the
 * theme backdrop behind the glass, as the other panel goldens do.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InfoCardScreenshotTest {
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun info_card_head_unit() =
        capture("info-card-head-unit-853x512") {
            InfoCard(snapshot = sampleInfoSnapshot(), onExpand = {}, modifier = Modifier.width(CARD_WIDTH))
        }

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun info_card_head_unit_dark() =
        capture("info-card-head-unit-853x512-dark", darkTheme = true) {
            InfoCard(snapshot = sampleInfoSnapshot(), onExpand = {}, modifier = Modifier.width(CARD_WIDTH))
        }

    // Alone in the pair (calendar and weather off), the card spans the column: the pair's width.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun info_card_alone_head_unit() =
        capture("info-card-head-unit-853x512-alone") {
            InfoCard(snapshot = sampleInfoSnapshot(), onExpand = {}, modifier = Modifier.width(PAIR_WIDTH))
        }

    // The empty state, with an app waiting for approval: the card keeps its place and says why it is empty.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun info_card_empty_head_unit() =
        capture("info-card-head-unit-853x512-empty") {
            InfoCard(snapshot = EMPTY_WAITING, onExpand = {}, modifier = Modifier.width(CARD_WIDTH))
        }

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun info_card_empty_head_unit_dark() =
        capture("info-card-head-unit-853x512-empty-dark", darkTheme = true) {
            InfoCard(snapshot = EMPTY_WAITING, onExpand = {}, modifier = Modifier.width(CARD_WIDTH))
        }

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun info_panel_empty_head_unit() =
        capture("info-panel-head-unit-853x512-empty") {
            InfoPanel(snapshot = EMPTY_WAITING, onClose = {}, modifier = Modifier.fillMaxSize())
        }

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun info_panel_head_unit() =
        capture("info-panel-head-unit-853x512") {
            InfoPanel(snapshot = sampleInfoSnapshot(), onClose = {}, modifier = Modifier.fillMaxSize())
        }

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun info_panel_head_unit_dark() =
        capture("info-panel-head-unit-853x512-dark", darkTheme = true) {
            InfoPanel(snapshot = sampleInfoSnapshot(), onClose = {}, modifier = Modifier.fillMaxSize())
        }

    private fun capture(
        name: String,
        darkTheme: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        captureRoboImage(filePath = goldenPath(name), roborazziOptions = ScreenshotCompareOptions) {
            FemtoTheme(darkTheme = darkTheme) {
                if (darkTheme) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
                } else {
                    content()
                }
            }
        }
    }

    private companion object {
        // One card of the head unit's calendar + weather pair.
        val CARD_WIDTH = 160.dp

        // The whole pair, as the calendar card's golden takes it (PanelScreenshotTest).
        val PAIR_WIDTH = 320.dp

        val EMPTY_WAITING = InfoPanelSnapshot(nowMs = 0, sources = emptyList(), pendingApps = 2)
    }
}
