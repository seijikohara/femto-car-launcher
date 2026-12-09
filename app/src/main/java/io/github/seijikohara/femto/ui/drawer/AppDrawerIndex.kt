package io.github.seijikohara.femto.ui.drawer

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** Bucket for a label with no leading letter (digits, symbols, emoji). */
internal const val NON_LETTER_SECTION_KEY = "#"

/**
 * The drawer's alphabet for [locale], the language the app's resources resolve
 * in: the order the apps sort in and the letter section each one falls in. Both
 * come from one collator, so each section's apps sit together and the rail's
 * letter reaches all of them. A plain `lowercase()` sort disagreed with the
 * language's letters: Turkish keeps "I" and "İ" apart, so `Ibis Paint`, `imo`,
 * `Instagram`, `İş Bankası` would alternate the two sections.
 *
 * Not thread-safe (a [Collator] is not): build and use it on the main thread.
 */
internal class DrawerAlphabet(
    private val locale: Locale,
) {
    // Secondary strength: case never orders two labels, but an accent still does
    // after the letters themselves.
    private val order = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }

    // Primary strength: whether two letters are one letter of the language.
    private val letters = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }

    /** Return [items] in the language's alphabetical order of [labelOf]. */
    fun <T> sorted(
        items: List<T>,
        labelOf: (T) -> String,
    ): List<T> = items.sortedWith(compareBy(order) { labelOf(it) })

    /**
     * Return the section [label] belongs in: its first letter in the language's
     * capitals, or [NON_LETTER_SECTION_KEY]. Mirrors the standard Android
     * launcher fast-scroll index (bucket by leading letter; everything else
     * shares one bucket). A letter the language treats as an accented form of
     * another letter takes that letter's section, because the collator sorts it
     * among that letter's apps: "Éclair" sits between "Ebay" and "Edge" in
     * French, under "E". A letter of its own keeps its section: Turkish "İ"
     * and "Ç", Swedish "Ä".
     */
    fun sectionKeyOf(label: String): String {
        val letter =
            label
                .trim()
                .firstOrNull()
                ?.takeIf { it.isLetter() }
                ?.toString()
                ?.uppercase(locale) ?: return NON_LETTER_SECTION_KEY
        val base =
            Normalizer
                .normalize(letter, Normalizer.Form.NFD)
                .filterNot { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
        return if (base.isNotEmpty() && letters.compare(base, letter) == 0) base else letter
    }
}

/**
 * The flat-list index of the first item in each alphabetical bucket present in
 * [items] (sorted by [DrawerAlphabet.sorted] with the same [alphabet]), keyed by
 * [DrawerAlphabet.sectionKeyOf] and ordered by first appearance. The app
 * grid/list flows continuously with no section-header items breaking it up (a
 * header-per-letter forced a new row at every letter, leaving a car launcher's
 * typically 1-2-app-per-letter list mostly empty space), so a rail letter jumps
 * straight to its first app's own index rather than to a header above it. This
 * one map feeds both the A-Z rail's letter set ([Map.keys]) and its
 * `animateScrollToItem` target ([Map.values]).
 */
internal fun <T> sectionStartIndices(
    items: List<T>,
    alphabet: DrawerAlphabet,
    labelOf: (T) -> String,
): Map<String, Int> {
    val indices = LinkedHashMap<String, Int>()
    items.forEachIndexed { index, item ->
        val key = alphabet.sectionKeyOf(labelOf(item))
        if (key !in indices) indices[key] = index
    }
    return indices
}

// A drag that has not yet moved past the rail's bottom edge should still
// resolve to the last letter, not roll over past it.
private const val ALMOST_ONE = 0.999999f

/**
 * Map a touch/drag offset along the fast-scroll rail to a letter index: the
 * rail scrubs proportionally across its full height rather than requiring the
 * finger to land inside one specific (necessarily small, per
 * AGENTS.md#automotive-overrides) letter row — the standard launcher
 * fast-scroll interaction. Degrades to index 0 for a not-yet-measured
 * (zero-height) rail or an empty letter set.
 */
internal fun letterIndexForOffset(
    offsetY: Float,
    heightPx: Float,
    letterCount: Int,
): Int {
    if (letterCount <= 0 || heightPx <= 0f) return 0
    val fraction = (offsetY / heightPx).coerceIn(0f, ALMOST_ONE)
    return (fraction * letterCount).toInt().coerceIn(0, letterCount - 1)
}
