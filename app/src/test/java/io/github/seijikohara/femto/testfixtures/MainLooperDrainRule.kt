package io.github.seijikohara.femto.testfixtures

import android.os.Looper
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf

/**
 * Run the main looper's pending messages after the Compose rule inside this one has torn down.
 *
 * Content still animating when a test ends (a marquee, an indeterminate indicator, a focused text field's cursor) is
 * cancelled only in the v2 Compose rule's teardown. The rule's queued dispatcher runs the cancellation's state writes
 * after the main looper's last drain, and those writes post a dispatch of the process-wide `AndroidUiDispatcher.Main`
 * to the main looper. Robolectric drops that message between tests, and the dispatcher never posts again while it
 * counts one as pending. Every later test in the same sandbox then gets no apply notifications for its test-thread
 * snapshot writes, and a test that holds the clock sees those writes frames late.
 *
 * Declare it outside the Compose rule: `@get:Rule(order = 0)` here and `@get:Rule(order = 1)` on the Compose rule.
 */
class MainLooperDrainRule : ExternalResource() {
    override fun after() {
        shadowOf(Looper.getMainLooper()).idle()
    }
}
