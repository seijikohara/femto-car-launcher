package io.github.seijikohara.femto.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * A sheet's reset must run when the sheet opens, but a rotation with the sheet
 * open must not run it again: that would throw away the user's half-typed query
 * or the licence they were reading.
 */
@RunWith(RobolectricTestRunner::class)
class OncePerOpeningTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `runs once per opening and not again after a recreation`() {
        var open by mutableStateOf(true)
        var runs = 0
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            if (open) OncePerOpening { runs++ }
        }
        rule.waitForIdle()
        val afterFirstOpening = runs

        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        val afterRecreation = runs

        open = false
        rule.waitForIdle()
        open = true
        rule.waitForIdle()

        assertEquals(listOf(1, 1, 2), listOf(afterFirstOpening, afterRecreation, runs))
    }
}
