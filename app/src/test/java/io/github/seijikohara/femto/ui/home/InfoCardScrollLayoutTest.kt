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
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.ui.home.components.CALENDAR_CARD_TAG
import io.github.seijikohara.femto.ui.home.components.DashboardScaffold
import io.github.seijikohara.femto.ui.home.components.GlassConfig
import io.github.seijikohara.femto.ui.home.components.MapConfig
import io.github.seijikohara.femto.ui.home.components.PanelVisibility
import io.github.seijikohara.femto.ui.home.components.WEATHER_CARD_TAG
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
 * and that layer must hand the content the whole card, as the card did before the dissolve: the content fills the
 * card's surface, each scrolling region ends one card inset above the surface's bottom edge and spans its width inside
 * the inset, and the two cards of the top row keep one height. A layer that passed a smaller box or an unbounded height
 * would move the region off those edges. The rows each region shows are held by the dashboard goldens and the
 * screenshot catalog.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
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
                )
            }
        }
        rule.waitForIdle()
    }

    private fun bounds(matcher: SemanticsMatcher): Rect =
        rule.onNode(matcher, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    // The card's surface (outside the dissolve), the content the dissolve's layer holds (the expand target, whose
    // padding sits inside its own bounds) and the scrolling region inside that content.
    private data class CardParts(
        val surface: Rect,
        val content: Rect,
        val region: Rect,
    )

    private fun cardParts(
        cardTag: String,
        expandLabel: Int,
    ): CardParts {
        val content = hasContentDescription(context.getString(expandLabel))
        val region =
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasAnyAncestor(content)
        return CardParts(bounds(hasTestTag(cardTag)), bounds(content), bounds(region))
    }

    // The layer hands the content the whole surface, and the region ends one card inset inside the surface's sides
    // and bottom: measured against the surface, so a layer that shrank the content and the region alike fails too.
    private fun assertRegionFillsCard(parts: CardParts) {
        val inset = FemtoDimens.CardPaddingCompact.value * context.resources.displayMetrics.density
        val (surface, content, region) = parts
        assertEquals(surface, content)
        assertEquals(
            listOf(surface.left + inset, surface.right - inset, surface.bottom - inset),
            listOf(region.left, region.right, region.bottom),
        )
        assertTrue(region.height > 0f)
    }

    private fun assertTopRowFillsItsCards() {
        setDashboard()
        val calendar = cardParts(CALENDAR_CARD_TAG, R.string.calendar_expand)
        val weather = cardParts(WEATHER_CARD_TAG, R.string.weather_expand)

        assertRegionFillsCard(calendar)
        assertRegionFillsCard(weather)
        assertEquals(calendar.surface.height, weather.surface.height)
    }

    // The head unit: the cards in a column on the driver's side.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun `the forecast and the agenda fill their cards on the head unit`() = assertTopRowFillsItsCards()

    // A portrait phone: the cards in the bottom band.
    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun `the forecast and the agenda fill their cards in portrait`() = assertTopRowFillsItsCards()
}
