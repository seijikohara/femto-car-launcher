package io.github.seijikohara.femto.ui.theme

import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.LayoutList
import com.composables.icons.lucide.ListMusic
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Volume2
import com.composables.icons.lucide.VolumeX

/**
 * App-wide icon with a lighter stroke. The Lucide set bakes a fixed 2.0 stroke
 * into every [ImageVector] with no runtime override, so [FemtoIcon] rebuilds the
 * vector at [FEMTO_ICON_STROKE] before handing it to the Material [Icon]. Only
 * stroked paths (Lucide's outline icons) are thinned; filled vectors pass through
 * unchanged. The rebuilt vector is remembered per source, so the copy runs once.
 *
 * Mirrors the [Icon] signature so it is a drop-in replacement at the call sites.
 */
@Composable
internal fun FemtoIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val thinned = remember(imageVector) { imageVector.withStrokeWidth(FEMTO_ICON_STROKE) }
    Icon(imageVector = thinned, contentDescription = contentDescription, modifier = modifier, tint = tint)
}

/**
 * The icons whose arrow or lead points along the reading order, auto-mirrored ([autoMirrored]) so they point the other
 * way in a right-to-left layout. The set follows the meanings Material mirrors in its own AutoMirrored icons: back,
 * forward, open in new, the volume icons, the music queue and the list view. An arrow that points at a physical
 * direction (a turn, the compass, the map controls) or at time (the media transport's skip arrows) is drawn as it is
 * and has no place here, nor has an icon whose Material counterpart stays put (refresh, replay, route, search).
 */
internal object MirroredIcons {
    /** Back: the arrow that leaves a screen or a search. */
    val Back: ImageVector = Lucide.ArrowLeft.autoMirrored()

    /** Forward: the chevron on a row that opens a screen deeper in. */
    val Forward: ImageVector = Lucide.ChevronRight.autoMirrored()

    /** Open elsewhere: the arrow out of a box on an action that opens another app or page. */
    val OpenExternal: ImageVector = Lucide.ExternalLink.autoMirrored()

    /** Sound on: the speaker with its waves running ahead of it (Material's VolumeUp). */
    val SoundOn: ImageVector = Lucide.Volume2.autoMirrored()

    /** Sound off: the speaker with a cross ahead of it (Material's VolumeOff). */
    val SoundOff: ImageVector = Lucide.VolumeX.autoMirrored()

    /** Queue: the list of tracks with the note at its end (Material's QueueMusic). */
    val Queue: ImageVector = Lucide.ListMusic.autoMirrored()

    /** List layout: the rows that lead with their item (Material's ViewList). */
    val ListLayout: ImageVector = Lucide.LayoutList.autoMirrored()
}

/**
 * Return this icon marked auto-mirrored, which [Icon] draws flipped in a right-to-left layout: the Material
 * `Icons.AutoMirrored` treatment for the Lucide set, which ships no mirrored variants.
 */
internal fun ImageVector.autoMirrored(): ImageVector = rebuilt(strokeWidth = null, autoMirror = true)

// Lucide ships at a 2.0 stroke; 1.5 reads lighter while staying legible on a dim
// head unit. One knob for the whole app's icon weight.
private const val FEMTO_ICON_STROKE = 1.5f

// Rebuild [this] with [width] as the stroke width on every stroked path, leaving
// filled paths (no stroke) untouched.
private fun ImageVector.withStrokeWidth(width: Float): ImageVector =
    rebuilt(strokeWidth = width, autoMirror = autoMirror)

// Copy [this] with [autoMirror], and with [strokeWidth] on every stroked path unless it is null. ImageVector is
// immutable, so the node tree is copied through a fresh Builder.
private fun ImageVector.rebuilt(
    strokeWidth: Float?,
    autoMirror: Boolean,
): ImageVector =
    ImageVector
        .Builder(
            name = name,
            defaultWidth = defaultWidth,
            defaultHeight = defaultHeight,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            tintColor = tintColor,
            tintBlendMode = tintBlendMode,
            autoMirror = autoMirror,
        ).addThinnedNodes(root, strokeWidth)
        .build()

private fun ImageVector.Builder.addThinnedNodes(
    group: VectorGroup,
    width: Float?,
): ImageVector.Builder {
    group.forEach { node ->
        when (node) {
            is VectorPath -> {
                addPath(
                    pathData = node.pathData,
                    pathFillType = node.pathFillType,
                    name = node.name,
                    fill = node.fill,
                    fillAlpha = node.fillAlpha,
                    stroke = node.stroke,
                    strokeAlpha = node.strokeAlpha,
                    // Only restroke outline icons; a filled path carries no stroke.
                    strokeLineWidth = width?.takeIf { node.stroke != null } ?: node.strokeLineWidth,
                    strokeLineCap = node.strokeLineCap,
                    strokeLineJoin = node.strokeLineJoin,
                    strokeLineMiter = node.strokeLineMiter,
                    trimPathStart = node.trimPathStart,
                    trimPathEnd = node.trimPathEnd,
                    trimPathOffset = node.trimPathOffset,
                )
            }

            is VectorGroup -> {
                // Push the group, copy its children thinned, then pop — the Builder
                // exposes the addGroup / clearGroup stack, not a group {} DSL.
                addGroup(
                    name = node.name,
                    rotate = node.rotation,
                    pivotX = node.pivotX,
                    pivotY = node.pivotY,
                    scaleX = node.scaleX,
                    scaleY = node.scaleY,
                    translationX = node.translationX,
                    translationY = node.translationY,
                    clipPathData = node.clipPathData,
                )
                addThinnedNodes(node, width)
                clearGroup()
            }
        }
    }
    return this
}
