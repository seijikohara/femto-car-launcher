package io.github.seijikohara.femto.data.music

import android.content.Context
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

private const val TAG = "SourceIcons"

// The card draws the source icon small (~28 dp); 96 px keeps it crisp on
// high-density head units without decoding a full-size adaptive icon.
private const val SOURCE_ICON_PIXELS = 96

/**
 * Source-app icons keyed by package, each decoded at most once until [forget], a failed decode included: the session
 * flow re-emits on every playback tick, and an icon changes only when its package does. [decode] reads the icon of a
 * package and throws when it cannot.
 */
internal class SourceIcons(
    context: Context,
    decode: (packageName: String) -> ImageBitmap = { packageName ->
        context.packageManager
            .getApplicationIcon(packageName)
            .toBitmap(width = SOURCE_ICON_PIXELS, height = SOURCE_ICON_PIXELS)
            .asImageBitmap()
    },
) {
    private val icons =
        PackageMemo { packageName ->
            runCatching { decode(packageName) }
                .onFailure { Log.w(TAG, "source icon not decoded for $packageName: ${it.javaClass.simpleName}") }
                .getOrNull()
        }

    /**
     * Return a source package's launcher icon, or null when the package has no resolvable icon (uninstalled /
     * restricted), in which case the card shows a generic launch glyph. A failure is remembered like an icon, so the
     * decode and its warn line run once per package until [forget].
     */
    internal fun sourceIconOf(packageName: String): ImageBitmap? = icons.valueOrNull(packageName)

    /**
     * Drop every decoded icon and failure, so each package decodes again on its next read (when the card's collection
     * starts, and after a package change).
     */
    internal fun forget() = icons.forget()
}
