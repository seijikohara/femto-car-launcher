package io.github.seijikohara.femto.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.testfixtures.ShippedLanguage
import io.github.seijikohara.femto.testfixtures.fakeLocation
import io.github.seijikohara.femto.testfixtures.fakeTripState
import io.github.seijikohara.femto.testfixtures.shippedLanguages
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.testfixtures.textLayoutOrNull
import io.github.seijikohara.femto.ui.home.components.CompactScreenPadding
import io.github.seijikohara.femto.ui.home.components.SpeedOverlay
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.floor
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The speed readout on a phone held upright, in every language the app ships: the trip reset keeps its whole tap
 * target, and every metric is shown whole or not at all.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class SpeedOverlayNarrowTest(
    private val language: ShippedLanguage,
) {
    // Outside the Compose rule: the qualifiers must be in place before it starts the host activity.
    @get:Rule(order = 0)
    val qualifiers =
        object : ExternalResource() {
            override fun before() = RuntimeEnvironment.setQualifiers("${language.qualifier}-w412dp-h915dp-mdpi")
        }

    @get:Rule(order = 1)
    val rule = createComposeRule()

    private data class Case(
        val width: Dp,
        val speedUnit: SpeedUnit,
        val is24Hour: Boolean,
    )

    private var case by mutableStateOf(cases.first())

    @Test
    fun the_reset_keeps_its_size_and_no_metric_is_cut() {
        rule.setContent {
            key(case) {
                FemtoTheme {
                    Box(modifier = Modifier.testTag(OVERLAY_TAG).widthIn(max = case.width)) {
                        SpeedOverlay(
                            location = fakeLocation(),
                            address = null,
                            tripState = fakeTripState(startedAtEpochMs = LATE_START_MS),
                            speedUnit = case.speedUnit,
                            is24Hour = case.is24Hour,
                            onReset = {},
                        )
                    }
                }
            }
        }

        cases.forEach { shown ->
            rule.runOnIdle { case = shown }
            rule.waitForIdle()
            val overlay = rule.onNodeWithTag(OVERLAY_TAG, useUnmergedTree = true).fetchSemanticsNode()
            val reset =
                rule.onNodeWithContentDescription(stringRes(R.string.speed_reset_trip)).fetchSemanticsNode().bounds()
            val texts = overlay.placedTexts()

            assertEquals(Size(RESET_TARGET_PX, RESET_TARGET_PX), reset.size, "the reset's tap target, $shown")
            assertEquals(reset, reset.intersect(overlay.bounds()), "the reset inside the readout, $shown")
            assertTrue(texts.isNotEmpty(), "no text on screen, $shown")
            assertEquals(
                emptyList(),
                texts.filter(::isCut).map {
                    it
                        .textLayout()
                        .layoutInput.text.text
                },
                "$shown",
            )
            assertEquals(emptyList(), texts.filter { it.bounds().overlaps(reset) }, "texts under the reset, $shown")
        }
    }

    // A cell the row gives up stays composed, so only a placed text is on screen.
    private fun SemanticsNode.placedTexts(): List<SemanticsNode> =
        listOfNotNull(takeIf { layoutInfo.isPlaced && textLayoutOrNull() != null }) +
            children.flatMap { it.placedTexts() }

    private fun isCut(node: SemanticsNode): Boolean =
        node.size.width < floor(node.textLayout().multiParagraph.maxIntrinsicWidth)

    private fun SemanticsNode.textLayout(): TextLayoutResult = checkNotNull(textLayoutOrNull())

    // The bounds without the clipping the semantics tree applies, which would hide a reset pushed off the readout.
    private fun SemanticsNode.bounds(): Rect = Rect(positionInRoot, size.toSize())

    companion object {
        private const val OVERLAY_TAG = "speedOverlay"

        // At mdpi, where a dp is a pixel.
        private const val RESET_TARGET_PX = 48f

        // Late in the evening, the widest start time on a 12-hour clock.
        private val LATE_START_MS =
            LocalDateTime
                .of(2026, 6, 3, 23, 52)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()

        // The room the dashboard leaves the readout on a phone 360 dp and 412 dp wide.
        private val cases: List<Case> =
            listOf(360.dp, 412.dp).map { it - CompactScreenPadding * 2 }.flatMap { width ->
                listOf(SpeedUnit.KILOMETERS_PER_HOUR, SpeedUnit.MILES_PER_HOUR).flatMap { unit ->
                    listOf(true, false).map { is24Hour -> Case(width, unit, is24Hour) }
                }
            }

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages(): List<Array<Any>> = shippedLanguages().map { arrayOf<Any>(it) }
    }
}
