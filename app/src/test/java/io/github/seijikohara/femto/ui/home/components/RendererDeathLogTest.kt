package io.github.seijikohara.femto.ui.home.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The crash-loop rule of [RendererDeathLog], with the time passed in: which deaths count, when they stop the
 * rebuilds, and when a give-up may lift. [WebMapViewReloadTest] drives the same rule through a Robolectric WebView.
 */
class RendererDeathLogTest {
    private val log = RendererDeathLog()

    @Test fun `a lone death on screen rebuilds`() {
        assertFalse(log.record(START_MS, onScreen = true))
    }

    @Test fun `a second death on screen inside the window gives up`() {
        log.record(START_MS, onScreen = true)

        assertTrue(log.record(START_MS + 1_000L, onScreen = true))
    }

    @Test fun `a death exactly the window old still counts`() {
        log.record(START_MS, onScreen = true)

        assertTrue(log.record(START_MS + RENDERER_DEATH_WINDOW_MS, onScreen = true))
    }

    @Test fun `a death older than the window no longer counts`() {
        log.record(START_MS, onScreen = true)

        assertFalse(log.record(START_MS + RENDERER_DEATH_WINDOW_MS + 1L, onScreen = true))
    }

    @Test fun `a death behind another app is not recorded`() {
        log.record(START_MS, onScreen = false)

        assertFalse(log.record(START_MS + 1_000L, onScreen = true))
    }

    @Test fun `a death behind another app rebuilds even after one on screen`() {
        log.record(START_MS, onScreen = true)

        assertFalse(log.record(START_MS + 1_000L, onScreen = false))
    }

    @Test fun `a give-up holds until its settle period has passed`() {
        giveUpAt(START_MS)

        assertFalse(log.canLift(START_MS + RENDERER_GIVE_UP_SETTLE_MS - 1L))
    }

    @Test fun `a give-up may lift once its settle period has passed`() {
        giveUpAt(START_MS)

        assertTrue(log.canLift(START_MS + RENDERER_GIVE_UP_SETTLE_MS))
    }

    @Test fun `the settle period runs from the last death, not the first`() {
        log.record(START_MS, onScreen = true)
        log.record(START_MS + 60_000L, onScreen = true)

        assertFalse(log.canLift(START_MS + RENDERER_GIVE_UP_SETTLE_MS))
    }

    @Test fun `after a clear a death on screen is a lone one again`() {
        giveUpAt(START_MS)
        log.clear()

        assertFalse(log.record(START_MS + 1_000L, onScreen = true))
    }

    // Two deaths on screen, the last at [lastDeathMs]: the give-up the tests lift.
    private fun giveUpAt(lastDeathMs: Long) {
        log.record(lastDeathMs - 1_000L, onScreen = true)
        assertTrue("two deaths on screen give up", log.record(lastDeathMs, onScreen = true))
    }

    private companion object {
        // An elapsed-realtime clock well past boot, so no time in a test is negative.
        const val START_MS = 10_000_000L
    }
}
