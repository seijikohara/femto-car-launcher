package io.github.seijikohara.femto.ui.locale

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.geocoding.ShortAddress
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.testfixtures.drawnInRightToLeftLayout
import io.github.seijikohara.femto.testfixtures.fakeLastPlayedState
import io.github.seijikohara.femto.testfixtures.fakeLastPlayedTrack
import io.github.seijikohara.femto.testfixtures.fakeTripState
import io.github.seijikohara.femto.testfixtures.textLayout
import io.github.seijikohara.femto.ui.destination.components.SavedPlaceDisplayRow
import io.github.seijikohara.femto.ui.home.components.EventTitleRow
import io.github.seijikohara.femto.ui.home.components.MusicCard
import io.github.seijikohara.femto.ui.home.components.SpeedOverlay
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Text the app does not write keeps its own order in a right-to-left layout. A `Text` that shows only such text lets
 * the text's first strong letter decide its direction, so a Latin title keeps a leading bracket, a trailing slash or a
 * trailing house number where it was typed; where the app sets the text into a sentence of its own, the text sits in a
 * first-strong isolate (U+2068 ... U+2069). The fixtures are made up.
 */
@RunWith(RobolectricTestRunner::class)
class UserTextBidiTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `an event title keeps its leading bracket in a right-to-left layout`() {
        rightToLeft {
            EventTitleRow(
                title = EVENT_TITLE,
                color = 0,
                showColorBar = false,
                style = MaterialTheme.typography.bodyLarge,
                textColor = Color.Unspecified,
            )
        }

        assertEquals(EVENT_TITLE, rule.onNodeWithText(EVENT_TITLE).drawnInRightToLeftLayout())
    }

    // The title keeps its own order, but its alignment follows the layout, so it lines up with the time, the colour bar
    // and the location beside and under it.
    @Test
    fun `an event title aligns to the right edge of its column in a right-to-left layout`() {
        rightToLeft {
            EventTitleRow(
                title = EVENT_TITLE,
                color = 0,
                showColorBar = false,
                style = MaterialTheme.typography.bodyLarge,
                textColor = Color.Unspecified,
                modifier = Modifier.width(320.dp),
            )
        }

        val layout = rule.onNodeWithText(EVENT_TITLE).textLayout()
        assertEquals(
            layout.size.width.toFloat(),
            layout.getLineRight(0),
            absoluteTolerance = 1f,
            "line ${layout.getLineLeft(0)}..${layout.getLineRight(0)}",
        )
    }

    @Test
    fun `a track title keeps its trailing slash, and the resume label isolates it, in a right-to-left layout`() {
        rightToLeft { musicCard(fakeLastPlayedState(fakeLastPlayedTrack(title = TRACK_TITLE))) }

        assertEquals(
            TRACK_TITLE,
            rule.onNodeWithText(TRACK_TITLE, useUnmergedTree = true).drawnInRightToLeftLayout(),
        )
        rule.onNode(hasContentDescription(isolated(TRACK_TITLE), substring = true)).assertExists()
    }

    @Test
    fun `an address line keeps its house number before the street in a right-to-left layout`() {
        rightToLeft { speedOverlay(ShortAddress(locality = "North", region = null, line = ADDRESS_LINE)) }

        assertEquals(
            ADDRESS_LINE,
            rule.onNodeWithText(ADDRESS_LINE, useUnmergedTree = true).drawnInRightToLeftLayout(),
        )
    }

    @Test
    fun `an address joined from its names isolates each name in a right-to-left layout`() {
        rightToLeft { speedOverlay(ShortAddress(locality = STREET, region = "North")) }

        val shown = "${isolated(STREET)}, ${isolated("North")}"
        val node = rule.onNodeWithText(shown, useUnmergedTree = true)
        assertEquals(listOf(shown), node.fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text })
        assertTrue(node.drawnInRightToLeftLayout().endsWith(STREET), "drawn ${node.drawnInRightToLeftLayout()}")
    }

    @Test
    fun `a saved place keeps its order in a right-to-left layout, and its labels isolate it`() {
        rightToLeft {
            SavedPlaceDisplayRow(
                place = SavedPlace(
                    id = 1,
                    label = ADDRESS_LINE,
                    target = PlaceTarget.Query(ADDRESS_LINE),
                    name = EVENT_TITLE,
                ),
                editable = true,
                navigable = true,
                routable = true,
                onNavigate = {},
                onRoute = {},
                onRenameStart = {},
                onDelete = {},
            )
        }

        assertEquals(EVENT_TITLE, rule.onNodeWithText(EVENT_TITLE, useUnmergedTree = true).drawnInRightToLeftLayout())
        assertEquals(ADDRESS_LINE, rule.onNodeWithText(ADDRESS_LINE, useUnmergedTree = true).drawnInRightToLeftLayout())
        rule.onAllNodes(hasContentDescription(isolated(EVENT_TITLE), substring = true)).fetchSemanticsNodes().let {
            assertEquals(3, it.size, "labels naming the place isolated")
        }
    }

    @Composable
    private fun musicCard(state: MusicCardState) =
        MusicCard(
            state = state,
            onCommand = {},
            onConnect = {},
            onLaunchSource = {},
            onExpand = {},
            onPlay = {},
            onResume = {},
            modifier = Modifier.width(320.dp),
        )

    @Composable
    private fun speedOverlay(address: ShortAddress) =
        SpeedOverlay(
            location = null,
            address = address,
            tripState = fakeTripState(),
            speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
            is24Hour = true,
            onReset = {},
        )

    private fun rightToLeft(content: @Composable () -> Unit) {
        rule.setContent {
            FemtoTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { Column { content() } }
            }
        }
        rule.waitForIdle()
    }

    private companion object {
        // The text in a first-strong isolate, spelled out rather than through the helper under test.
        fun isolated(text: String): String = "\u2068$text\u2069"

        // A title that opens with a bracket: right to left, the bracket would move to the title's end.
        const val EVENT_TITLE = "(Draft) Review"

        // A title that ends with a slash: right to left, the slash would move to the title's start.
        const val TRACK_TITLE = "Night Drive /"

        // A street with its house number after it, which keeps its order on its own (the number follows a letter).
        const val STREET = "Main St 5"

        // An address line that opens with its house number: right to left, the number would move after the street.
        const val ADDRESS_LINE = "5 Main St"
    }
}
