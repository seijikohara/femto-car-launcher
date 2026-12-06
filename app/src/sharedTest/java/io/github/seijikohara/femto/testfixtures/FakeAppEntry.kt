package io.github.seijikohara.femto.testfixtures

import android.content.ComponentName
import android.graphics.Bitmap
import io.github.seijikohara.femto.data.apps.AppEntry

/**
 * Build an [AppEntry] for tests with a 1x1 placeholder icon.
 *
 * The icon never renders meaningfully at 1x1 — tests assert on the
 * label and the resolved [ComponentName], not on pixels — so the
 * smallest valid [Bitmap] keeps allocation negligible per entry.
 *
 * Shared across both test source sets (`sharedTest`): the instrumented
 * Compose tests run it on a device, and the JVM ViewModel test runs it
 * under Robolectric, which is why [AppEntry]'s real [Bitmap] resolves
 * there without a device.
 */
internal fun fakeAppEntry(
    packageName: String = "com.example.app",
    className: String = ".MainActivity",
    label: String = "Example",
): AppEntry =
    AppEntry(
        componentName = ComponentName(packageName, className),
        label = label,
        icon = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888),
    )

// The three entries below are functions, not top-level vals: each holds a Bitmap
// that AppEntry compares by identity, so every test needs its own.

/** A "Maps" entry of package `com.maps`. */
internal fun fakeMapsApp(): AppEntry = fakeAppEntry(packageName = "com.maps", className = ".Main", label = "Maps")

/** A "Music" entry of package `com.music`. */
internal fun fakeMusicApp(): AppEntry = fakeAppEntry(packageName = "com.music", className = ".Main", label = "Music")

/** A "Phone" entry of package `com.phone`. */
internal fun fakePhoneApp(): AppEntry = fakeAppEntry(packageName = "com.phone", className = ".Main", label = "Phone")
