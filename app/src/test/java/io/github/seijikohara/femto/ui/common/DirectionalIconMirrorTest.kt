package io.github.seijikohara.femto.ui.common

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.MirroredIcons
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.test.assertTrue

/**
 * An arrow that points along the reading order points the other way in a right-to-left layout: drawn right to left,
 * the icon is the left-to-right drawing flipped.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DirectionalIconMirrorTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `the back arrow points the other way in a right-to-left layout`() {
        assertMirrored(listOf { BackButton(onClick = {}) })
    }

    @Test
    fun `every directional icon points the other way in a right-to-left layout`() {
        assertMirrored(
            listOf(
                MirroredIcons.Back,
                MirroredIcons.Forward,
                MirroredIcons.OpenExternal,
                MirroredIcons.SoundOn,
                MirroredIcons.SoundOff,
                MirroredIcons.Queue,
                MirroredIcons.ListLayout,
            ).map { icon ->
                @Composable { IconOf(icon) }
            },
        )
    }

    private fun assertMirrored(contents: List<@Composable () -> Unit>) {
        rule.setContent {
            FemtoTheme {
                // One row per icon, its two directions side by side: a single row of them all would run off the
                // window, and a node outside it captures as nothing.
                Column {
                    contents.forEachIndexed { index, content ->
                        Row {
                            LayoutDirection.entries.forEach { direction ->
                                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                                    Row(modifier = Modifier.testTag(tag(index, direction))) { content() }
                                }
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        contents.indices.forEach { index ->
            val ltr = capture(tag(index, LayoutDirection.Ltr))
            val rtl = capture(tag(index, LayoutDirection.Rtl))
            val flipped = ltr.flippedHorizontally()
            assertTrue(!ltr.looksLike(flipped), "icon $index is symmetric, so the check proves nothing")
            assertTrue(rtl.looksLike(flipped), "icon $index drawn right to left is not its flip")
        }
    }

    private fun tag(
        index: Int,
        direction: LayoutDirection,
    ) = "$index-$direction"

    private fun capture(tag: String): Bitmap = rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()

    // The same picture but for antialiasing: a mirrored path lands on the pixel grid a hair differently, which moves an
    // edge pixel's channels by one step.
    private fun Bitmap.looksLike(other: Bitmap): Boolean =
        width == other.width &&
            height == other.height &&
            (0 until width).all { x ->
                (0 until height).all { y ->
                    CHANNEL_SHIFTS.all { shift ->
                        abs((getPixel(x, y) ushr shift and 0xFF) - (other.getPixel(x, y) ushr shift and 0xFF)) <=
                            ANTIALIASING_TOLERANCE
                    }
                }
            }

    private fun Bitmap.flippedHorizontally(): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { flipped ->
            (0 until width).forEach { x ->
                (0 until height).forEach { y -> flipped.setPixel(width - 1 - x, y, getPixel(x, y)) }
            }
        }

    @Composable
    private fun IconOf(icon: ImageVector) =
        FemtoIcon(imageVector = icon, contentDescription = null, modifier = Modifier.size(FemtoDimens.MinTouchTarget))

    private companion object {
        val CHANNEL_SHIFTS = listOf(0, 8, 16, 24)
        const val ANTIALIASING_TOLERANCE = 2
    }
}
