package io.github.seijikohara.femto.ui.common

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * A dismissed sheet drops what the user was doing (the assistant's open
 * microphone, the font picker's query); a rotation with the sheet open must
 * keep it, because the sheet comes straight back on the same view model.
 */
@RunWith(RobolectricTestRunner::class)
class OnDismissalTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `runs when the caller is dismissed`() {
        var shown by mutableStateOf(true)
        var runs = 0
        rule.setContent {
            if (shown) OnDismissal { runs++ }
        }
        rule.waitForIdle()

        shown = false
        rule.waitForIdle()

        assertEquals(1, runs)
    }

    @Test
    fun `does not run when the activity is recreated`() {
        var runs = 0
        rule.setContent { OnDismissal { runs++ } }
        rule.waitForIdle()

        rule.activityRule.scenario.recreate()
        rule.waitForIdle()

        assertEquals(0, runs)
    }
}
