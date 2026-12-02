@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package io.github.seijikohara.femto.data.fonts

import android.content.Context
import android.util.Log
import io.github.seijikohara.femto.BuildConfig
import io.github.seijikohara.femto.data.common.HttpClients
import io.github.seijikohara.femto.data.common.LenientJson
import io.github.seijikohara.femto.data.common.ProcessSingleton
import io.github.seijikohara.femto.data.common.runCatchingUnlessCancelled
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

private const val TAG = "FontRepository"

/** The downloaded faces backing the current selection; null slots are system. */
internal data class ResolvedFonts(
    val latin: CachedFont? = null,
    val cjk: CachedFont? = null,
) {
    companion object {
        val System = ResolvedFonts()
    }
}

/** What one resolve pass of [FontRepository.resolved] reads; an equal input does not start a new pass. */
private data class ResolveInput(
    val selection: FontSelection,
    val retries: Int,
    val systemFonts: List<SystemFontFamily>,
    val systemFontsLoaded: Boolean,
)

private val FontSelection.readsInstalledFonts: Boolean
    get() = latin is FontSource.SystemFont || cjk is FontSource.SystemFont

/** Catalog availability for the font picker. */
internal sealed interface CatalogState {
    data object Idle : CatalogState

    data object Loading : CatalogState

    data class Loaded(
        val families: List<GoogleFontFamily>,
    ) : CatalogState

    data object Error : CatalogState
}

/** The slice of [GoogleFontsApi] the repository consumes; a seam for JVM tests. */
internal fun interface FontCatalogSource {
    suspend fun catalog(): List<GoogleFontFamily>?
}

/** The slice of [FontCache] the repository consumes; a seam for JVM tests. */
internal interface FontFaceStore {
    fun cachedFontOrNull(family: String): CachedFont?

    suspend fun ensure(family: String): CachedFont?

    fun evictExcept(
        keep: Collection<String>,
        alsoProtect: Collection<String>,
    )
}

/** The slice of [FontPreferences] the repository consumes; a seam for JVM tests. */
internal interface FontSelectionStore {
    val selection: Flow<FontSelection>

    suspend fun setSource(
        slot: FontSlot,
        source: FontSource,
    )

    suspend fun resetToDefaults()
}

/**
 * App-scoped hub for downloadable Google Fonts. Resolves the persisted
 * [FontSelection] into on-disk faces (downloading on demand), evicts the cache
 * of families the user drops, and serves the catalog to the picker.
 *
 * A singleton so [MainActivity]'s theme and the settings picker share one cache
 * and one in-flight download set. Its [scope] lives for the whole process,
 * which suits a launcher that is only ever the foreground home app. The
 * constructor stays injectable for JVM tests; production wiring goes through
 * [get].
 */
internal class FontRepository internal constructor(
    private val api: FontCatalogSource,
    private val cache: FontFaceStore,
    private val preferences: FontSelectionStore,
    private val systemFontSource: SystemFontSource,
    private val catalogFile: File,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
) {
    private val catalogSerializer = ListSerializer(GoogleFontFamily.serializer())

    val selection: StateFlow<FontSelection> =
        preferences.selection.stateIn(scope, SharingStarted.Eagerly, FontSelection.System)

    // Declared before [resolved]: the eagerly started mapLatest below reads these
    // fields, and stateIn(Eagerly) may run the lambda while construction is still
    // in progress.
    private val _downloading = MutableStateFlow<Set<String>>(emptySet())

    /** Families with an in-flight download, so the picker can show progress. */
    val downloading: StateFlow<Set<String>> = _downloading.asStateFlow()

    private val _downloadFailed = MutableStateFlow<Set<String>>(emptySet())

    /**
     * Families whose most recent resolve attempt failed (manifest or download
     * unreachable), so the picker can flag the row and offer a retry. An entry
     * clears when a later resolve succeeds or when the slot moves to another
     * family.
     */
    val downloadFailed: StateFlow<Set<String>> = _downloadFailed.asStateFlow()

    // DataStore skips both the disk write and the re-emission when the chosen
    // family equals the persisted one, so re-tapping a failed family would never
    // reach a new resolve pass. [choose] fires this trigger for unchanged
    // selections to force a fresh pass that retries the download.
    private val retryTrigger = MutableSharedFlow<Unit>()

    // Loaded once at construction, independent of the font picker ever opening —
    // a persisted SystemFont selection must resolve on a cold boot even if the
    // user never revisits the picker. Starts empty; [resolved] below recombines
    // once this populates, so a selection made before enumeration finishes
    // self-heals instead of sticking on the system-font fallback.
    private val _systemFonts = MutableStateFlow<List<SystemFontFamily>>(emptyList())

    /** Installed font families available to the picker, filtered per slot there. */
    val systemFonts: StateFlow<List<SystemFontFamily>> = _systemFonts.asStateFlow()

    // Flips exactly once when enumeration returns — even when it returns an
    // empty list, which the initial [_systemFonts] value cannot be told apart
    // from. Private with no public counterpart, hence no backing-underscore.
    private val systemFontsLoaded = MutableStateFlow(false)

    private val _resolvedOnce = MutableStateFlow(false)

    /**
     * True once a resolution pass has produced a trustworthy first value —
     * success, fallback, and failure alike. [resolved] starts on
     * [ResolvedFonts.System] and a legitimate SystemDefault selection resolves
     * to that same value, so a collector cannot tell "still resolving" apart
     * from "resolved to the system font" by watching [resolved]; the splash
     * keep-on-screen gate needs this explicit signal (see MainActivity).
     */
    val resolvedOnce: StateFlow<Boolean> = _resolvedOnce.asStateFlow()

    init {
        scope.launch {
            // An uncaught failure here would end the process; a failed scan lists no installed fonts
            // instead, and still marks the scan finished so a SystemFont selection settles.
            runCatchingUnlessCancelled(onFailure = { Log.w(TAG, "installed font scan failed; listing none", it) }) {
                _systemFonts.value = withContext(ioDispatcher) { systemFontSource.families() }
            }
            systemFontsLoaded.value = true
        }
    }

    /**
     * The resolved faces, recomputed whenever the selection changes, a retry
     * fires, or, for a SystemFont slot, the installed-font catalog changes.
     * Evicts the now-unused Google Fonts cache first, then resolves each selected
     * slot — so a switch frees the previous download's bytes before fetching the
     * new one. A fast re-selection does not evict under a running download:
     * mapLatest cancels the previous pass, whose download stops and leaves
     * [_downloading], and joins it before the next pass evicts, so that eviction
     * sees no family downloading. Passing [_downloading] as `alsoProtect` is a
     * guard that is kept all the same. System-installed families never enter the
     * Google Fonts cache directory, so eviction never touches them.
     */
    val resolved: StateFlow<ResolvedFonts> =
        combine(
            preferences.selection,
            // Counted, so each retry is a new input that distinctUntilChanged below lets through.
            retryTrigger.scan(0) { retries, _ -> retries + 1 },
            _systemFonts,
            systemFontsLoaded,
        ) { selection, retries, systemFonts, fontsLoaded ->
            // Keyed on what the pass reads, so the scan landing does not restart, and so cancel, a pass
            // that is downloading a Google font. Only a SystemFont slot reads the installed fonts and
            // whether their scan has finished; without one the pass is not pending on the scan either.
            if (selection.readsInstalledFonts) {
                ResolveInput(selection, retries, systemFonts, fontsLoaded)
            } else {
                ResolveInput(selection, retries, systemFonts = emptyList(), systemFontsLoaded = true)
            }
        }.distinctUntilChanged()
            .mapLatest { (selection, _, systemFonts, fontsLoaded) ->
                // Caught per pass, not with a catch operator after mapLatest: that would end the pipeline,
                // and no later choice would resolve until the app restarts. A failed pass shows the system font.
                runCatchingUnlessCancelled(
                    onFailure = { Log.w(TAG, "font resolve pass failed; using the system font", it) },
                ) {
                    // A failed family that is no longer selected has no retry surface;
                    // drop it so the picker does not flag a stale row.
                    _downloadFailed.update { failed -> failed intersect selection.googleFamilies }
                    // Not cancellable: every pass that starts evicts, so the directories
                    // removed depend only on the selections seen, not on whether the
                    // next one arrived before the I/O thread picked this up. mapLatest
                    // joins a cancelled pass before starting the next, so two
                    // evictions never overlap.
                    withContext(ioDispatcher + NonCancellable) {
                        cache.evictExcept(selection.googleFamilies, alsoProtect = _downloading.value)
                    }
                    ResolvedFonts(
                        latin = resolveSlot(selection.latin, systemFonts),
                        cjk = resolveSlot(selection.cjk, systemFonts),
                    )
                }.getOrDefault(ResolvedFonts.System)
                    .also {
                        // Settle only when this pass could resolve every selected slot
                        // for real: a SystemFont slot matched before enumeration lands
                        // falls back now and swaps a moment later — exactly the
                        // post-splash reflow the signal exists to prevent.
                        val systemFontPending = !fontsLoaded && selection.readsInstalledFonts
                        if (!systemFontPending) _resolvedOnce.value = true
                    }
            }.stateIn(scope, SharingStarted.Eagerly, ResolvedFonts.System)

    private val _catalog = MutableStateFlow<CatalogState>(CatalogState.Idle)
    val catalog: StateFlow<CatalogState> = _catalog.asStateFlow()

    /** Persist a slot choice. [FontSource.SystemDefault] restores that slot to the system font. */
    fun choose(
        slot: FontSlot,
        source: FontSource,
    ) {
        scope.launch {
            val unchanged = selection.value.sourceFor(slot) == source
            preferences.setSource(slot, source)
            if (unchanged) retryTrigger.emit(Unit)
        }
    }

    fun resetToDefaults() {
        scope.launch { preferences.resetToDefaults() }
    }

    /** Load the catalog once (disk first for offline use, then refresh). */
    fun ensureCatalog() {
        // CAS from the two launchable states (Idle on first call, Error on
        // retry) so concurrent callers cannot both pass a check-then-set gap
        // and double-launch the fetch.
        val claimed =
            _catalog.compareAndSet(CatalogState.Idle, CatalogState.Loading) ||
                _catalog.compareAndSet(CatalogState.Error, CatalogState.Loading)
        if (!claimed) return
        scope.launch {
            readCatalogDisk()?.let { _catalog.value = CatalogState.Loaded(it) }
            val fresh = api.catalog()
            when {
                fresh != null -> {
                    _catalog.value = CatalogState.Loaded(fresh)
                    writeCatalogDisk(fresh)
                }

                _catalog.value !is CatalogState.Loaded -> {
                    _catalog.value = CatalogState.Error
                }
            }
        }
    }

    private suspend fun resolveSlot(
        source: FontSource,
        systemFonts: List<SystemFontFamily>,
    ): CachedFont? =
        when (source) {
            FontSource.SystemDefault -> null
            is FontSource.GoogleFonts -> resolveGoogleFont(source.family)
            is FontSource.SystemFont -> resolveSystemFont(source.familyName, systemFonts)
        }

    private suspend fun resolveGoogleFont(family: String): CachedFont? {
        withContext(ioDispatcher) { cache.cachedFontOrNull(family) }?.let { font ->
            _downloadFailed.update { it - family }
            return font
        }
        _downloading.update { it + family }
        return try {
            cache.ensure(family).also { font ->
                if (font == null) {
                    Log.w(TAG, "resolve failed for $family; falling back to the system font")
                    _downloadFailed.update { it + family }
                } else {
                    _downloadFailed.update { it - family }
                }
            }
        } finally {
            _downloading.update { it - family }
        }
    }

    // The family's files already live on disk (enumerated by
    // installedFontFamilies): no network, no cache write, no download-progress
    // state. A family that has since disappeared — uninstalled, or not yet
    // enumerated at cold boot (systemFonts still empty) — resolves to null,
    // which falls back to the system font exactly like an unresolvable Google
    // family; [resolved] recombines once enumeration lands, so this is a
    // transient state rather than a stuck one.
    //
    // Non-upright files are dropped with [isUprightFileName] BEFORE the
    // weight map is built: weightFromFileName has no italic token, so
    // "Roboto-Regular.ttf" and "Roboto-Italic.ttf" both guess weight 400, and
    // associateBy (last-write-wins) would let whichever one SystemFonts
    // enumerates last silently win the slot — rendering the whole family
    // slanted under the default FontStyle.Normal. A family with no upright
    // file at all (pathological: italic-only) has nothing left to serve and
    // falls back to null, same as a disappeared family, rather than serving
    // an italic file as if it were upright.
    private fun resolveSystemFont(
        familyName: String,
        systemFonts: List<SystemFontFamily>,
    ): CachedFont? =
        systemFonts
            .firstOrNull { it.familyName == familyName }
            ?.files
            ?.filter { file -> isUprightFileName(file.name) }
            ?.takeIf { it.isNotEmpty() }
            ?.let { uprightFiles ->
                CachedFont.Static(uprightFiles.associateBy { file -> weightFromFileName(file.name) })
            }

    private suspend fun readCatalogDisk(): List<GoogleFontFamily>? =
        withContext(ioDispatcher) {
            runCatching {
                catalogFile
                    .takeIf { it.isFile }
                    ?.readText()
                    ?.let { LenientJson.decodeFromString(catalogSerializer, it) }
            }.onFailure { Log.w(TAG, "catalog disk read failed", it) }
                .getOrNull()
        }

    private suspend fun writeCatalogDisk(families: List<GoogleFontFamily>) =
        withContext(ioDispatcher) {
            runCatching { catalogFile.writeText(LenientJson.encodeToString(catalogSerializer, families)) }
                .onFailure { Log.w(TAG, "catalog disk write failed", it) }
            Unit
        }

    companion object {
        private val holder = ProcessSingleton(::create)

        fun get(context: Context): FontRepository = holder.get(context)

        private fun create(app: Context): FontRepository {
            val ioDispatcher = Dispatchers.IO
            val api =
                GoogleFontsApi(
                    HttpClients.plain,
                    metadataBaseUrl = BuildConfig.FONTS_METADATA_BASE_URL,
                    ioDispatcher = ioDispatcher,
                )
            val cacheRoot = File(app.filesDir, "google_fonts")
            return FontRepository(
                api = FontCatalogSource(api::catalog),
                cache = FontCache(cacheRoot, api, ioDispatcher).asFaceStore(),
                preferences = FontPreferences(app),
                systemFontSource = SystemFontSource { installedFontFamilies() },
                catalogFile = File(app.filesDir, "google_fonts_catalog.json"),
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
                ioDispatcher = ioDispatcher,
            )
        }
    }
}

// Adapters narrowing the concrete collaborators to the seams above. They live
// here (not on the concrete classes) so the data layer's public surface stays
// unchanged while the repository remains constructible from fakes in JVM tests.
// Internal, so a JVM test can also drive the repository over the real cache.
internal fun FontCache.asFaceStore(): FontFaceStore =
    object : FontFaceStore {
        override fun cachedFontOrNull(family: String): CachedFont? = this@asFaceStore.cachedFontOrNull(family)

        override suspend fun ensure(family: String): CachedFont? = this@asFaceStore.ensure(family)

        override fun evictExcept(
            keep: Collection<String>,
            alsoProtect: Collection<String>,
        ) = this@asFaceStore.evictExcept(keep, alsoProtect)
    }
