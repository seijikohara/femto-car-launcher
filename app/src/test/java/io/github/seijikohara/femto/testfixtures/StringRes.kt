package io.github.seijikohara.femto.testfixtures

import android.content.Context
import androidx.annotation.StringRes
import androidx.test.core.app.ApplicationProvider

/**
 * Resolve a string resource of the app under Robolectric. Tests look copy up here instead of spelling the English
 * text, so `strings.xml` stays the one home of every label a test asserts on.
 */
internal fun stringRes(
    @StringRes id: Int,
    vararg args: Any,
): String = ApplicationProvider.getApplicationContext<Context>().getString(id, *args)
