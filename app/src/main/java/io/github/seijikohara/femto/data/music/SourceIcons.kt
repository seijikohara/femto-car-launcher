package io.github.seijikohara.femto.data.music

import android.content.Context
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

private const val TAG = "SourceIcons"

internal class SourceIcons(
    private val context: Context,
) {
    // Source-app icons keyed by package. A decoded icon is resolved once per
    // package: it is stable for the process lifetime, while the session flow
    // re-emits on every playback tick. A failed resolution stores null, which
    // getOrPut reads as absent, so a package whose icon cannot be decoded is
    // tried again on every call. The icon-resolution map runs on the Default
    // pool, where a collector restart can land on a different thread
    // mid-resolution, so all access is synchronized (see sourceIconOf). A plain
    // map under a monitor is used instead of ConcurrentHashMap because a failed
    // resolution stores null and ConcurrentHashMap forbids null values.
    private val sourceIconCache = mutableMapOf<String, ImageBitmap?>()

    /**
     * Resolve a source package's launcher icon, cached once decoded because it
     * is stable for the process lifetime and the session flow re-emits on every
     * playback tick. Returns null when the package has no resolvable icon
     * (uninstalled / restricted), in which case the card shows a generic launch
     * glyph; that failure is not remembered, and the next call tries again.
     */
    internal fun sourceIconOf(packageName: String): ImageBitmap? =
        // The monitor spans the decode so two concurrent first lookups of the
        // same package resolve once; the decode is small (96 px) and runs at
        // most once per package that has an icon, so the hold time is negligible.
        synchronized(sourceIconCache) {
            sourceIconCache.getOrPut(packageName) {
                runCatching {
                    context.packageManager
                        .getApplicationIcon(packageName)
                        .toBitmap(width = SOURCE_ICON_PIXELS, height = SOURCE_ICON_PIXELS)
                        .asImageBitmap()
                }.onFailure {
                    // getOrPut treats a stored null as absent, so a failed decode runs again on every call; the
                    // package is a key only after its first failure, which keeps this to one line per package.
                    if (packageName !in sourceIconCache) {
                        Log.w(TAG, "source icon not decoded for $packageName: ${it.javaClass.simpleName}")
                    }
                }.getOrNull()
            }
        }

    private companion object {
        // The card draws the source icon small (~28 dp); 96 px keeps it crisp on
        // high-density head units without decoding a full-size adaptive icon.
        const val SOURCE_ICON_PIXELS = 96
    }
}
