package io.github.seijikohara.femto.ui.host

import android.app.Application
import android.app.role.RoleManager
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowRoleManager
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pins who takes the system back at the dashboard: the launcher itself while it
 * is the default home app, the platform otherwise, and an open panel before either.
 */
@RunWith(RobolectricTestRunner::class)
class StayHomeOnBackTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val app: Application = ApplicationProvider.getApplicationContext()

    private val backIsTaken: Boolean
        get() = rule.runOnIdle { rule.activity.onBackPressedDispatcher.hasEnabledCallbacks() }

    @Test
    fun `back stays with the launcher while it is the home app`() {
        holdHomeRole()
        rule.setContent { StayHomeOnBack() }

        assertTrue(backIsTaken)
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        assertFalse(rule.activity.isFinishing)
    }

    @Test
    fun `back goes to the platform while another app is the home app`() {
        rule.setContent { StayHomeOnBack() }

        assertFalse(backIsTaken)
    }

    // The user picks the home app in Android's settings, so the launcher is stopped meanwhile.
    @Test
    fun `a change of the home app counts from the next return to the launcher`() {
        rule.setContent { StayHomeOnBack() }
        assertFalse(backIsTaken)

        whileStopped { holdHomeRole() }
        assertTrue(backIsTaken)

        whileStopped { dropHomeRole() }
        assertFalse(backIsTaken)
    }

    @Test
    fun `a panel composed after it takes back first, also after a return to the launcher`() {
        holdHomeRole()
        var closed = 0
        rule.setContent {
            StayHomeOnBack()
            BackHandler { closed++ }
        }

        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(1, closed)

        whileStopped { }
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(2, closed)
    }

    private fun whileStopped(change: () -> Unit) {
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        change()
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitForIdle()
    }

    private fun holdHomeRole() =
        ShadowRoleManager.addRoleHolder(RoleManager.ROLE_HOME, app.packageName, Process.myUserHandle())

    private fun dropHomeRole() =
        ShadowRoleManager.removeRoleHolder(RoleManager.ROLE_HOME, app.packageName, Process.myUserHandle())
}
