package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.calendar.monthLabelFallbacks
import io.github.seijikohara.femto.data.calendar.monthYearLabel
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.fakeCalendarSnapshot
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.testfixtures.textLayout
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.util.Locale
import kotlin.test.assertEquals

/**
 * The calendar draws its capitals by the rules of the language its text is written in. In Turkish a dotted "i" takes
 * a dotted capital "İ"; the root locale's rules draw a dotless "I", which reads as another letter. The month label
 * follows the locale its snapshot was built in, and the panel's header follows the app's resources.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "tr-" + DashboardGeometries.HEAD_UNIT_853X512)
class CalendarLetterCaseTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `the card draws a Turkish month with a dotted capital i`() {
        rule.setContent {
            FemtoTheme {
                CalendarCard(snapshot = OCTOBER, is24Hour = true, onExpand = {}, modifier = Modifier.width(360.dp))
            }
        }
        rule.waitForIdle()

        val drawn = rule
            .onNode(hasTestTag(CALENDAR_MONTH_TAG), useUnmergedTree = true)
            .textLayout()
            .layoutInput.text
        assertEquals("EKİM 2026", drawn.text)
    }

    @Test
    fun `the panel draws a Turkish header with a dotted capital i`() {
        rule.setContent {
            FemtoTheme {
                CalendarPanel(snapshot = OCTOBER, is24Hour = true, onOpenExternal = {}, onClose = {})
            }
        }
        rule.waitForIdle()

        // "Takvim", the calendar's title in Turkish.
        rule.onNodeWithText(stringRes(R.string.calendar_title).uppercase(TURKISH)).assertExists()
    }

    private companion object {
        val TURKISH: Locale = Locale.forLanguageTag("tr")
        val TODAY: LocalDate = LocalDate.of(2026, 10, 1)
        val OCTOBER =
            fakeCalendarSnapshot(
                today = TODAY,
                locale = TURKISH,
                monthLabel = monthYearLabel(TODAY, TURKISH),
                monthLabelFallbacks = monthLabelFallbacks(TODAY, TURKISH),
            )
    }
}
