package io.github.seijikohara.femto.data.music

import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

internal class SourceIcons(
    private val context: Context,
) {
    // Source-app icons keyed by package. Resolved once per package: the icon is
    // stable for the process lifetime, while the session flow re-emits on every
    // playback tick. The icon-resolution map runs on the Default pool, where a
    // collector restart can land on a different thread mid-resolution, so all
    // access is synchronized (see sourceIconOf). A plain map under a monitor is
    // used instead of ConcurrentHashMap because a failed resolution stores null
    // and ConcurrentHashMap forbids null values.
    private val sourceIconCache = mutableMapOf<String, ImageBitmap?>()

    /**
     * Resolve a source package's launcher icon, cached because it is stable for
     * the process lifetime and the session flow re-emits on every playback tick.
     * Returns null when the package has no resolvable icon (uninstalled /
     * restricted), in which case the card shows a generic launch glyph.
     */
    internal fun sourceIconOf(packageName: String): ImageBitmap? =
        // The monitor spans the decode so two concurrent first lookups of the
        // same package resolve once; the decode is small (96 px) and runs at
        // most once per package, so the hold time is negligible.
        synchronized(sourceIconCache) {
            sourceIconCache.getOrPut(packageName) {
                runCatching {
                    context.packageManager
                        .getApplicationIcon(packageName)
                        .toBitmap(width = SOURCE_ICON_PIXELS, height = SOURCE_ICON_PIXELS)
                        .asImageBitmap()
                }.getOrNull()
            }
        }

    private companion object {
        // The card draws the source icon small (~28 dp); 96 px keeps it crisp on
        // high-density head units without decoding a full-size adaptive icon.
        const val SOURCE_ICON_PIXELS = 96
    }
}
