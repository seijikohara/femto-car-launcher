package io.github.seijikohara.femto.testfixtures

import org.junit.rules.ExternalResource

/**
 * Give each window the size its view asked for, as the window manager on a device does, for the tests inside this rule.
 *
 * By default Robolectric's window session gives a `WRAP_CONTENT` window, such as a dialog's, the whole display as its
 * frame. The frame then never matches the dialog's measured size, so every traversal measures the dialog twice: at the
 * platform's preferred dialog width, then at the display width. A text field that stores a new layout result whenever
 * its constraints change, and reads that result when it places its text (the value-based `BasicTextField` under
 * `OutlinedTextField`), then asks for a new layout on every traversal, and Compose never goes idle once a dialog holding
 * one is open. With the requested size the frame matches the measured size, the constraints settle, and the dialog
 * idles as it does on a device.
 *
 * Declare it outside the Compose rule, so the dialogs open when the Compose rule tears down still get their requested
 * size: `@get:Rule(order = 0)` here and `@get:Rule(order = 1)` on the Compose rule.
 */
class RequestedWindowSizeRule : ExternalResource() {
    private var previousValue: String? = null

    override fun before() {
        previousValue = System.setProperty(USE_REQUESTED_SIZE_PROPERTY, "true")
    }

    override fun after() {
        when (val previous = previousValue) {
            null -> System.clearProperty(USE_REQUESTED_SIZE_PROPERTY)
            else -> System.setProperty(USE_REQUESTED_SIZE_PROPERTY, previous)
        }
    }
}

// Robolectric's ShadowWindowManagerGlobal reads this property on every window relayout.
private const val USE_REQUESTED_SIZE_PROPERTY = "robolectric.windowManager.useRequestedSize"
