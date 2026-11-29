package io.github.seijikohara.femto.ui.home

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.ui.home.components.DashboardScaffold
import io.github.seijikohara.femto.ui.home.components.GlassConfig
import io.github.seijikohara.femto.ui.home.components.MapConfig
import io.github.seijikohara.femto.ui.home.components.PanelVisibility
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The weather forecast and the calendar agenda scroll inside the layer their card's state dissolve composes them in,
 * and that layer must hand them the card's bounded height as the card did before the dissolve: each scrolling region
 * ends one card inset above its card's bottom edge and spans the card's width inside the inset, and the two cards of
 * the top row keep one height. A layer that passed an unbounded height would let the region wrap its rows and run
 * past the card. The rows each region shows are held by the dashboard goldens and the screenshot catalog.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class InfoCardScrollLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun setDashboard() {
        rule.setContent {
            FemtoTheme(motionTier = MotionTier.STANDARD) {
                DashboardScaffold(
                    uiState = DashboardFixtures.state,
                    is24Hour = true,
                    showClockSeconds = true,
                    speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                    temperatureUnit = TemperatureUnit.CELSIUS,
                    mapConfig = MapConfig(),
                    panels = PanelVisibility(),
                    glassConfig = GlassConfig(),
                    onAction = {},
                    modifier = Modifier.fillMaxSize(),
                    clock = DashboardFixtures.fixedClock,
                    mapSurface = { _, _ -> Box(Modifier.fillMaxSize()) },
                    motionTier = MotionTier.STANDARD,
                )
            }
        }
        rule.waitForIdle()
    }

    private fun bounds(matcher: SemanticsMatcher): Rect =
        rule.onNode(matcher, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    // The card's expand target spans the whole card; its scrolling region lies inside it.
    private fun cardAndRegion(expandLabel: Int): Pair<Rect, Rect> {
        val card = hasContentDescription(context.getString(expandLabel))
        val region = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasAnyAncestor(card)
        return bounds(card) to bounds(region)
    }

    private fun assertRegionFillsCard(expandLabel: Int) {
        val (card, region) = cardAndRegion(expandLabel)
        val inset = FemtoDimens.CardPaddingCompact.value * context.resources.displayMetrics.density
        assertEquals(
            listOf(card.left + inset, card.right - inset, card.bottom - inset),
            listOf(region.left, region.right, region.bottom),
        )
        assertTrue(region.height > 0f)
    }

    private fun assertTopRowFillsItsCards() {
        setDashboard()

        assertRegionFillsCard(R.string.calendar_expand)
        assertRegionFillsCard(R.string.weather_expand)
        assertEquals(
            cardAndRegion(R.string.calendar_expand).first.height,
            cardAndRegion(R.string.weather_expand).first.height,
        )
    }

    // The head unit: the cards in a column on the driver's side.
    @Test
    @Config(qualifiers = "w853dp-h512dp-mdpi")
    fun `the forecast and the agenda fill their cards on the head unit`() = assertTopRowFillsItsCards()

    // A portrait phone: the cards in the bottom band.
    @Test
    @Config(qualifiers = "w412dp-h915dp-mdpi")
    fun `the forecast and the agenda fill their cards in portrait`() = assertTopRowFillsItsCards()
}
