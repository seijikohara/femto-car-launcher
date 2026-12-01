package io.github.seijikohara.femto.testfixtures

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick

/**
 * The frames that recompose on a committed test-thread write and start its transition: far shorter than any
 * transition of a tier that animates, so an assertion after [commit] lands mid-transition.
 */
internal const val COMMIT_FRAMES = 2

/** Longer than any transition Motion gives: a dissolve, an enter or an exit. */
internal const val TRANSITION_BOUND_MS = 2_000L

/** The compose test clock's frame. */
internal const val TEST_FRAME_MS = 16L

/**
 * Settle with the clock running, then hold it so each assertion picks its frame. No settled frame shows a transition,
 * so a motion test holds the clock to land mid-transition.
 */
internal fun ComposeTestRule.settleAndHoldClock() {
    waitForIdle()
    mainClock.autoAdvance = false
}

/**
 * Run [change], then the frames that recompose on it and start its transition. With the clock held, nothing else
 * flushes a test-thread snapshot write to the recomposer, so the apply notification is sent explicitly. The clock must
 * already be held: this neither holds nor releases it.
 */
internal fun ComposeTestRule.commit(change: () -> Unit = {}) {
    change()
    Snapshot.sendApplyNotifications()
    repeat(COMMIT_FRAMES) { mainClock.advanceTimeByFrame() }
}

/** Run the held clock past the end of every transition [commit] started. */
internal fun ComposeTestRule.finishTransitions() = mainClock.advanceTimeBy(TRANSITION_BOUND_MS)

/**
 * Run the clock again and wait for idle, so the test ends with no frame pending. `waitForIdle` alone does not run the
 * frames of a held clock, and a pending frame left at a test's end can break later golden captures in the same JVM.
 */
internal fun ComposeTestRule.endIdle() {
    mainClock.autoAdvance = true
    waitForIdle()
}

/**
 * Click the node, then wait for idle, so the test does not end with the click's ripple frame pending. Compose actions
 * synchronise before they act, not after. With the clock held, `waitForIdle` does not run the pending frames: click
 * with `performClick` and end with [endIdle] instead.
 */
internal fun SemanticsNodeInteraction.performClickAndSettle(rule: ComposeTestRule): SemanticsNodeInteraction =
    performClick().also { rule.waitForIdle() }

/**
 * How many nodes [matcher] finds in the unmerged tree: 0 once the element has left the composition. The unmerged tree
 * is what lets a test see both layers of a dissolve; the merged tree folds a clickable card's children into one node.
 */
internal fun SemanticsNodeInteractionsProvider.countOf(matcher: SemanticsMatcher): Int =
    onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().size
