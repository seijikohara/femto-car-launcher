package io.github.seijikohara.femto.testfixtures

import io.github.seijikohara.femto.data.fonts.FontCatalogSource
import io.github.seijikohara.femto.data.fonts.FontFaceStore
import io.github.seijikohara.femto.data.fonts.FontRepository
import io.github.seijikohara.femto.data.fonts.FontSelectionStore
import io.github.seijikohara.femto.data.fonts.GoogleFontFamily
import io.github.seijikohara.femto.data.fonts.SystemFontSource
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import java.io.File

/** A device with no installed fonts, for tests that do not care about them. */
internal val NoInstalledFonts = SystemFontSource { emptyList() }

/**
 * A [FontRepository] over fakes, living in the test's background scope with its file work on the test scheduler, so
 * the scheduler drives every step. [catalogFile] is where the catalog is kept on disk; [catalog] is what the network
 * answers (null: unreachable).
 */
internal fun TestScope.fontRepository(
    catalogFile: File,
    cache: FontFaceStore = FakeFontFaceStore(),
    preferences: FontSelectionStore = FakeFontSelectionStore(),
    systemFontSource: SystemFontSource = NoInstalledFonts,
    catalog: List<GoogleFontFamily>? = null,
): FontRepository =
    FontRepository(
        api = FontCatalogSource { catalog },
        cache = cache,
        preferences = preferences,
        systemFontSource = systemFontSource,
        catalogFile = catalogFile,
        scope = backgroundScope,
        ioDispatcher = StandardTestDispatcher(testScheduler),
    )
