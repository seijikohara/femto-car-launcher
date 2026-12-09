package io.github.seijikohara.femto.ui.theme

import org.junit.Test
import kotlin.test.assertEquals

class FirstThatFitsTest {
    // Width in pixels of each form, longest first, as a narrow column would see them.
    private val forms = listOf("DECEMBER 2026" to 95, "DEC 2026" to 55, "DEC" to 25)

    private fun chosenIn(width: Int) = firstThatFits(forms) { (_, needed) -> needed <= width }.first

    @Test
    fun the_full_form_wins_when_it_fits() = assertEquals("DECEMBER 2026", chosenIn(width = 120))

    @Test
    fun the_full_form_still_wins_at_exactly_its_width() = assertEquals("DECEMBER 2026", chosenIn(width = 95))

    @Test
    fun the_abbreviated_month_and_year_wins_when_only_it_and_the_month_fit() =
        assertEquals("DEC 2026", chosenIn(width = 63))

    @Test
    fun the_month_alone_wins_when_the_others_do_not_fit() = assertEquals("DEC", chosenIn(width = 30))

    @Test
    fun the_last_form_is_kept_when_none_fits() = assertEquals("DEC", chosenIn(width = 10))
}
