package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.TurnCardFixtures
import io.github.seijikohara.femto.ui.home.RouteChoiceState
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What the route cards dissolve on, which no settled frame shows: the turn card's content on what it reads (the
 * rounded distance, not the raw one) and never on its form, its speaker on the spoken prompts' state, and the route
 * choice card's tiles on what they show. Mid-dissolve both layers are composed, so a node shows twice in the unmerged
 * tree; the clock is held to land there.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class RouteCardDissolveTest {
    @get:Rule
    val rule = createComposeRule()

    private var turn by mutableStateOf(TurnCardFixtures.turn)
    private var form by mutableStateOf(TurnCardForm.FULL)
    private var choice by mutableStateOf(checkNotNull(DashboardFixtures.routeChoiceState.activeRoute?.choice))
    private var choiceWidth by mutableStateOf(360.dp)

    private fun setTurnCard() =
        settle {
            TurnCard(
                state = turn,
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                form = form,
                modifier = Modifier.width(TurnCardMaxWidth),
            )
        }

    private fun setChoiceCard() =
        settle {
            RouteChoiceCard(
                choice = choice,
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                onSelect = {},
                onClose = {},
                modifier = Modifier.width(choiceWidth),
            )
        }

    // Settle with the clock running, then hold it so each assertion picks its frame.
    private fun settle(content: @Composable () -> Unit) {
        rule.setContent { FemtoTheme { content() } }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    // Commit a test-thread write and run the frames that recompose on it and start a dissolve: far shorter than one.
    private fun commit(change: () -> Unit) {
        change()
        Snapshot.sendApplyNotifications()
        repeat(COMMIT_FRAMES) { rule.mainClock.advanceTimeByFrame() }
    }

    private fun texts(text: String) = rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun tags(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun finishDissolves() = rule.mainClock.advanceTimeBy(DISSOLVE_BOUND_MS)

    @Test
    fun `a distance that reads differently dissolves`() {
        setTurnCard()

        commit { turn = turn.copy(distanceMeters = 250.0) }
        val midDissolve = texts("300") to texts("250")
        finishDissolves()

        assertEquals(listOf(1 to 1, 0 to 1), listOf(midDissolve, texts("300") to texts("250")))
    }

    // 302 m rounds to the same 300 m the card already reads.
    @Test
    fun `a distance that reads the same starts no dissolve`() {
        setTurnCard()

        commit { turn = turn.copy(distanceMeters = 302.0) }

        assertEquals(1 to 1, texts("300") to texts("Turn left"))
    }

    // The compact form lays the same distance out again; keyed on the form, the card would draw it twice.
    @Test
    fun `a form change lays the content out again without a dissolve`() {
        turn = TurnCardFixtures.turnThen
        setTurnCard()

        commit { form = TurnCardForm.COMPACT_THEN }

        assertEquals(1 to 0, texts("300") to texts("Turn left"))
    }

    // The turn after next arriving in a compact placement changes the key and the form together: the outgoing layer,
    // without it, is shorter than the incoming one. Centred, both draw the distance at one height; top-aligned, the
    // two copies sat 4 dp apart for the whole dissolve.
    @Test
    fun `mid-dissolve the layers of a compact card gaining the turn after next draw the distance at one height`() {
        form = TurnCardForm.COMPACT
        setTurnCard()

        commit {
            turn = TurnCardFixtures.turnThen
            form = TurnCardForm.COMPACT_THEN
        }
        val centres =
            rule
                .onAllNodesWithText("300", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .map { it.positionInRoot.y + it.size.height / 2f }

        assertEquals(2, centres.size)
        assertTrue(abs(centres[0] - centres[1]) < 1f, "the distance's vertical centres differ: $centres")
    }

    @Test
    fun `the speaker dissolves when the spoken prompts switch`() {
        turn = TurnCardFixtures.withVoice(TurnCardFixtures.turn, on = true)
        setTurnCard()

        commit { turn = TurnCardFixtures.withVoice(TurnCardFixtures.turn, on = false) }
        val midDissolve = tags(DashboardTags.TURN_CARD_VOICE)
        finishDissolves()

        assertEquals(2 to 1, midDissolve to tags(DashboardTags.TURN_CARD_VOICE))
    }

    @Test
    fun `a tile's selection dissolves`() {
        setChoiceCard()

        commit { choice = choice.copy(selected = (choice.selected + 1) % choice.candidates.size) }
        val midDissolve = texts(FIRST_ROUTE)
        finishDissolves()

        assertEquals(2 to 1, midDissolve to texts(FIRST_ROUTE))
    }

    // The travel time's units follow the tile's width: the dashboard places the card after its first composition, so a
    // width that flips them is layout, not news, and re-formats in place. Keyed on the fitted text, the card dissolved
    // there and a capture caught the outgoing layer.
    @Test
    fun `a width that changes the travel time's units re-formats the tiles without a dissolve`() {
        setChoiceCard()
        val atFullWidth = texts(SHORT_UNITS)

        commit { choiceWidth = RouteChoiceCardMinWidth }

        assertEquals(listOf(1, 0, 1), listOf(atFullWidth, texts(SHORT_UNITS), texts(NARROW_UNITS)))
    }

    @Test
    fun `a slot that finds a route dissolves`() {
        choice = checkNotNull(DashboardFixtures.routeChoiceFindingState.activeRoute?.choice)
        setChoiceCard()
        val found = choice.candidates.size + 1

        commit { choice = choice.withAnotherRoute() }
        val midDissolve = texts(FINDING) to texts("Route $found")
        finishDissolves()

        assertEquals(listOf(1 to 1, 0 to 1), listOf(midDissolve, texts(FINDING) to texts("Route $found")))
    }

    // The search found one more route and ended there.
    private fun RouteChoiceState.withAnotherRoute() =
        copy(
            candidates = candidates + candidates.last().let { it.copy(durationSeconds = it.durationSeconds + 60) },
            finding = false,
        )

    private companion object {
        const val FIRST_ROUTE = "Route 1"
        const val FINDING = "Finding another route…"

        // The third fixture route's travel time in the locale's short units, which fit a tile of the full-width card,
        // and in its narrow ones, which the narrowest card takes.
        const val SHORT_UNITS = "1 hr, 5 min"
        const val NARROW_UNITS = "1h 5m"
        const val COMMIT_FRAMES = 2

        // Longer than any content dissolve (Motion.ContentCrossfade).
        const val DISSOLVE_BOUND_MS = 2_000L
    }
}
