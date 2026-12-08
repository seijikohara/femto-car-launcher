package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.width
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The hero clock in 12-hour mode reads as every other time on the dashboard: the locale's pattern, no leading zero, and
 * the meridiem word on the side the language puts it ("1:17 PM", "午後1:17"), drawn apart from the digits. The 24-hour
 * form stays as it was.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
class ClockOverlayTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `in english the 12-hour clock puts the meridiem word after the digits`() {
        show(is24Hour = false, showSeconds = false)

        assertWordAfterDigits(digits = "1:17", word = "PM")
    }

    @Test
    fun `in english the 12-hour clock with seconds puts the meridiem word after the digits`() {
        show(is24Hour = false, showSeconds = true)

        assertWordAfterDigits(digits = "1:17:05", word = "PM")
    }

    @Test
    @Config(qualifiers = "+ja")
    fun `in japanese the 12-hour clock puts the meridiem word before the digits`() {
        show(is24Hour = false, showSeconds = false)

        val word = rule.onNodeWithText("午後", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val digits = rule.onNodeWithText("1:17", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(word.right <= digits.left, "the word $word is not before the digits $digits")
    }

    // A screen reader should stop once on the time, not on the word and the digits separately.
    @Test
    fun `the 12-hour clock is one accessibility node holding the digits and the word`() {
        show(is24Hour = false, showSeconds = false)

        rule.onNode(hasText("1:17", substring = true) and hasText("PM", substring = true)).assertExists()
    }

    @Test
    fun `the 24-hour clock shows the zero-padded hour with no meridiem word`() {
        show(is24Hour = true, showSeconds = true)

        rule.onNodeWithText("13:17:05").assertExists()
        rule.onNodeWithText("PM").assertDoesNotExist()
    }

    // The card sizes to its text: without a reserve it would widen as the hour goes from 9 to 10 and change as the
    // word goes from AM to PM.
    @Test
    fun `the 12-hour clock keeps one width through the hours and both words`() {
        val clocks = listOf("09:59:00", "10:00:00", "13:17:05", "22:00:00")
        rule.setContent {
            FemtoTheme {
                Column {
                    clocks.forEach { time ->
                        ClockOverlay(
                            is24Hour = false,
                            showSeconds = false,
                            clock = Clock.fixed(Instant.parse("2026-05-01T${time}Z"), ZoneOffset.UTC),
                            modifier = Modifier.testTag(time),
                        )
                    }
                }
            }
        }
        rule.waitForIdle()

        val widths = clocks.associateWith { rule.onNodeWithTag(it).getUnclippedBoundsInRoot().width }
        assertEquals(1, widths.values.toSet().size, "the clock changes width: $widths")
    }

    private fun assertWordAfterDigits(
        digits: String,
        word: String,
    ) {
        val digitsBounds = rule.onNodeWithText(digits, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val wordBounds = rule.onNodeWithText(word, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(digitsBounds.right <= wordBounds.left, "the word $wordBounds is not after the digits $digitsBounds")
    }

    private fun show(
        is24Hour: Boolean,
        showSeconds: Boolean,
    ) {
        rule.setContent {
            FemtoTheme {
                ClockOverlay(is24Hour = is24Hour, showSeconds = showSeconds, clock = AFTERNOON)
            }
        }
        rule.waitForIdle()
    }

    private companion object {
        val AFTERNOON: Clock = Clock.fixed(Instant.parse("2026-05-01T13:17:05Z"), ZoneOffset.UTC)
    }
}
