package io.github.seijikohara.femto.testfixtures

import android.app.role.RoleManager
import android.content.Context
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import org.robolectric.shadows.ShadowRoleManager

/** Make the app under test the device's default home app. */
internal fun holdHomeRole() =
    ShadowRoleManager.addRoleHolder(RoleManager.ROLE_HOME, testedPackage, Process.myUserHandle())

/** Take the default home app's role from the app under test. */
internal fun dropHomeRole() =
    ShadowRoleManager.removeRoleHolder(RoleManager.ROLE_HOME, testedPackage, Process.myUserHandle())

private val testedPackage: String
    get() = ApplicationProvider.getApplicationContext<Context>().packageName
