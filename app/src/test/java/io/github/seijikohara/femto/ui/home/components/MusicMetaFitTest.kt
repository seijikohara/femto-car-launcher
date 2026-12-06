package io.github.seijikohara.femto.ui.home.components

import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.test.assertEquals

/**
 * Drop-order table for [musicMetaSlotsThatFit] at the card's line shapes: an
 * eyebrow (16 px) shorter than the artist and album lines (20 px each), a
 * 28 px title and a 24 px progress row, 4 px between lines and 8 px above the
 * progress row. The full block is 128 px; without the album 104 px; without
 * the album and the eyebrow 84 px; title and progress alone 60 px.
 */
@RunWith(Parameterized::class)
internal class MusicMetaFitTest(
    private val budgetPx: Int,
    private val showAlbum: Boolean,
    private val expected: List<Int>,
) {
    @Test
    fun `keeps the slots that fit in the drop order`() {
        assertEquals(
            expected,
            musicMetaSlotsThatFit(
                heights = intArrayOf(16, 28, 20, 20, 24),
                lineGapPx = 4,
                progressGapPx = 8,
                budgetPx = budgetPx,
                showAlbum = showAlbum,
            ),
        )
    }

    companion object {
        private val ALL = listOf(EYEBROW_SLOT, TITLE_SLOT, ARTIST_SLOT, ALBUM_SLOT, PROGRESS_SLOT)
        private val NO_ALBUM = listOf(EYEBROW_SLOT, TITLE_SLOT, ARTIST_SLOT, PROGRESS_SLOT)
        private val ARTIST_ONLY = listOf(TITLE_SLOT, ARTIST_SLOT, PROGRESS_SLOT)
        private val EYEBROW_ONLY = listOf(EYEBROW_SLOT, TITLE_SLOT, PROGRESS_SLOT)
        private val MANDATORY = listOf(TITLE_SLOT, PROGRESS_SLOT)

        @JvmStatic
        @Parameterized.Parameters(name = "budget={0} showAlbum={1} -> {2}")
        fun cases(): List<Array<Any>> =
            listOf(
                // Unbounded and exact fits keep every line.
                arrayOf(Int.MAX_VALUE, true, ALL),
                arrayOf(128, true, ALL),
                // The album goes first.
                arrayOf(127, true, NO_ALBUM),
                arrayOf(104, true, NO_ALBUM),
                // Then the eyebrow.
                arrayOf(103, true, ARTIST_ONLY),
                arrayOf(84, true, ARTIST_ONLY),
                // Then the artist; the shorter eyebrow still fits in its place.
                arrayOf(83, true, EYEBROW_ONLY),
                arrayOf(80, true, EYEBROW_ONLY),
                // Then the eyebrow too: title and progress alone.
                arrayOf(79, true, MANDATORY),
                // The title and the progress row stay even past the budget.
                arrayOf(10, true, MANDATORY),
                // With the album line off, the album never joins.
                arrayOf(Int.MAX_VALUE, false, NO_ALBUM),
                arrayOf(103, false, ARTIST_ONLY),
            )
    }
}
