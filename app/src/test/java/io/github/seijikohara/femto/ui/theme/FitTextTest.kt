package io.github.seijikohara.femto.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * FitText contract: the font shrinks within `minFontSize .. style.fontSize` to
 * fit the available width, and never drops below the floor — it ellipsizes at the
 * floor instead of shrinking past it. Uses [calendarWeekday] (20sp, floor 16sp)
 * as the exemplar style.
 *
 * Native graphics, so the text is measured with real font metrics, as on a device.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FitTextTest {
    @get:Rule
    val rule = createComposeRule()

    // Resolved on-screen font size (sp) FitText settled on for [text] in [widthDp].
    private fun resolvedSpFor(
        text: String,
        widthDp: Int,
    ): Float {
        var resolvedSp = -1f
        rule.setContent {
            FemtoTheme {
                Box(modifier = Modifier.width(widthDp.dp)) {
                    FitText(
                        text = text,
                        style = MaterialTheme.typography.calendarWeekday(),
                        onTextLayout = { resolvedSp = it.layoutInput.style.fontSize.value },
                    )
                }
            }
        }
        rule.waitForIdle()
        return resolvedSp
    }

    @Test
    fun keepsTheDesignSizeWhenItFits() {
        // A short weekday in an ample box renders at the full 20sp design size.
        assertTrue(resolvedSpFor("Mon", widthDp = 300) >= 20f)
    }

    @Test
    fun shrinksToFitButNeverBelowTheFloor() {
        val narrow = resolvedSpFor("Wednesday", widthDp = 70)
        assertTrue(narrow < 20f, "expected shrink below the 20sp design size, got ${narrow}sp")
        assertTrue(
            narrow >= FemtoDimens.MinBodyTextSize.value,
            "auto-size dropped below the ${FemtoDimens.MinBodyTextSize} floor: ${narrow}sp",
        )
    }

    @Test
    fun rendersASizeGivenAsItsOwnFloorExactly() {
        // Auto-size steps in pixels, so a size given only as the maximum can land
        // one step below: 8.75 sp renders 8.5 sp at a density of 1.2, and 12 sp
        // renders 11.75 sp at 1.4. The shared forecast label size relies on the
        // floor equal to the size rendering exactly that size.
        val sizesByDensity =
            mapOf(
                1.2f to listOf(8.75f, 10f, 11.75f),
                1.4f to listOf(8.5f, 9f, 10.25f, 11.75f, 12f),
            )
        val rendered = mutableMapOf<Pair<Float, Float>, Float>()
        rule.setContent {
            Column {
                sizesByDensity.forEach { (density, sizes) ->
                    CompositionLocalProvider(LocalDensity provides Density(density, 1f)) {
                        sizes.forEach { size ->
                            FitText(
                                text = "12 PM",
                                style = TextStyle(fontSize = size.sp),
                                minFontSize = size.sp,
                                onTextLayout = { rendered[density to size] = it.layoutInput.style.fontSize.value },
                            )
                        }
                    }
                }
            }
        }
        rule.waitForIdle()

        assertEquals(sizesByDensity.values.sumOf { it.size }, rendered.size)
        rendered.forEach { (key, size) ->
            val (density, wanted) = key
            assertEquals(wanted, size, absoluteTolerance = 0.001f, message = "${wanted}sp at density $density")
        }
    }
}
