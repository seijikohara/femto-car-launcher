package io.github.seijikohara.femto.ui.fontpicker

import io.github.seijikohara.femto.data.fonts.CatalogState
import io.github.seijikohara.femto.data.fonts.FontSlot
import io.github.seijikohara.femto.data.fonts.FontSource
import io.github.seijikohara.femto.data.fonts.GoogleFontFamily
import io.github.seijikohara.femto.data.fonts.SystemFontFamily

/** Catalog load state for the picker list. */
internal enum class PickerStatus {
    LOADING,
    READY,
    ERROR,
}

/**
 * State for the font picker. [families] (Google Fonts) and [systemFonts]
 * (installed on the device) are both already filtered to the [slot]
 * (CJK-capable only, for the fallback slot) and the current [query]; the
 * separate "system default" entry is rendered by the screen, not listed here.
 */
internal data class FontPickerUiState(
    val slot: FontSlot,
    val query: String = "",
    val selectedSource: FontSource = FontSource.SystemDefault,
    val families: List<GoogleFontFamily> = emptyList(),
    val systemFonts: List<SystemFontFamily> = emptyList(),
    val downloading: Set<String> = emptySet(),
    val downloadFailed: Set<String> = emptySet(),
    val status: PickerStatus = PickerStatus.LOADING,
)

/** User intents from the picker. */
internal sealed interface FontPickerAction {
    data class Search(
        val query: String,
    ) : FontPickerAction

    /** Choose a font source for the slot; [FontSource.SystemDefault] restores the system font. */
    data class Choose(
        val source: FontSource,
    ) : FontPickerAction
}

internal fun filterCatalog(
    catalog: CatalogState,
    slot: FontSlot,
    currentQuery: String,
): Pair<List<GoogleFontFamily>, PickerStatus> =
    when (catalog) {
        CatalogState.Idle, CatalogState.Loading -> {
            emptyList<GoogleFontFamily>() to PickerStatus.LOADING
        }

        CatalogState.Error -> {
            emptyList<GoogleFontFamily>() to PickerStatus.ERROR
        }

        is CatalogState.Loaded -> {
            val trimmed = currentQuery.trim()
            val families =
                catalog.families.filter { family ->
                    family.fits(slot) && (trimmed.isEmpty() || family.family.contains(trimmed, ignoreCase = true))
                }
            families to PickerStatus.READY
        }
    }

internal fun filterSystemFonts(
    all: List<SystemFontFamily>,
    slot: FontSlot,
    currentQuery: String,
): List<SystemFontFamily> {
    val trimmed = currentQuery.trim()
    return all.filter { family ->
        family.fits(slot) && (trimmed.isEmpty() || family.familyName.contains(trimmed, ignoreCase = true))
    }
}
