package io.github.seijikohara.femto.ui.fontpicker

import io.github.seijikohara.femto.data.fonts.CatalogState
import io.github.seijikohara.femto.data.fonts.FontSlot
import io.github.seijikohara.femto.data.fonts.GoogleFontFamily
import io.github.seijikohara.femto.data.fonts.SystemFontFamily
import org.junit.Test
import kotlin.test.assertEquals

class FontPickerFilterTest {
    @Test
    fun `filterCatalog trims the query before matching`() =
        assertEquals(
            listOf("Noto Sans JP") to PickerStatus.READY,
            filterCatalog(
                CatalogState.Loaded(listOf(GoogleFontFamily("Inter"), GoogleFontFamily("Noto Sans JP"))),
                FontSlot.LATIN,
                "  noto ",
            ).let { (families, status) -> families.map { it.family } to status },
        )

    @Test
    fun `filterSystemFonts trims the query before matching`() =
        assertEquals(
            listOf("Noto Serif"),
            filterSystemFonts(
                listOf(
                    SystemFontFamily("Roboto", emptyList(), supportsLatin = true, supportsCjk = false),
                    SystemFontFamily("Noto Serif", emptyList(), supportsLatin = true, supportsCjk = false),
                ),
                FontSlot.LATIN,
                "  noto ",
            ).map { it.familyName },
        )
}
