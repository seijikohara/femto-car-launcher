package io.github.seijikohara.femto.ui.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.getSystemService
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.seijikohara.femto.data.common.WhileUiSubscribed
import io.github.seijikohara.femto.data.diagnostics.DiagnosticSection
import io.github.seijikohara.femto.data.diagnostics.SectionCollector
import io.github.seijikohara.femto.data.diagnostics.SectionId
import io.github.seijikohara.femto.data.diagnostics.SectionPayload
import io.github.seijikohara.femto.data.diagnostics.diagnosticsCollectors
import io.github.seijikohara.femto.data.diagnostics.musicSectionWithSession
import io.github.seijikohara.femto.data.map.offline.hasTileBenchmarkSamples
import io.github.seijikohara.femto.data.map.offline.readTileBenchmarkSamples
import io.github.seijikohara.femto.data.map.offline.runAndRecordTileBenchmark
import io.github.seijikohara.femto.data.map.offline.tileBenchmarkSamples
import io.github.seijikohara.femto.data.music.DiscardingSessionTrace
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.music.MusicSessionRepository
import io.github.seijikohara.femto.ui.common.application
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "DiagnosticsViewModel"

// How long the Copy button confirms before reverting to its idle label.
internal const val COPY_CONFIRM_MS = 2_000L

/**
 * Owns the Diagnostics screen state: the section registry collected on demand
 * (action-driven, one child coroutine per section so rows stream in as they
 * land) merged with the live music-session state (flow-derived). Dependencies
 * are plain seams so JVM tests drive every transition without Android types.
 */
internal class DiagnosticsViewModel(
    private val collectorsProvider: () -> List<SectionCollector>,
    musicStateFlow: Flow<MusicCardState>,
    private val copyToClipboard: suspend (String) -> Unit,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
    private val tileBenchmarkAvailable: suspend () -> Boolean = { false },
    private val runTileBenchmark: suspend () -> Unit = {},
) : ViewModel() {
    private val payloads = MutableStateFlow(emptyPayloads())
    private val problemsOnly = MutableStateFlow(false)
    private val copyConfirmed = MutableStateFlow(false)
    private val tileBenchmark = MutableStateFlow(TileBenchmarkUi.HIDDEN)
    private var collectionJob: Job? = null
    private var copyJob: Job? = null

    val uiState: StateFlow<DiagnosticsUiState> =
        combine(
            payloads,
            musicStateFlow.catch { e ->
                if (e is CancellationException) throw e
                // Degrade the Session fact, keep the rest of the report usable.
                Log.e(TAG, "music state flow failed", e)
                emit(MusicCardState.NoActiveSession)
            },
            problemsOnly,
            copyConfirmed,
            tileBenchmark,
        ) { collected, music, problems, confirmed, benchmark ->
            DiagnosticsUiState(
                sections =
                    SectionId.entries.map { id ->
                        DiagnosticSection(
                            id = id,
                            payload =
                                if (id == SectionId.MUSIC) {
                                    musicSectionWithSession(collected[id], music)
                                } else {
                                    collected[id]
                                },
                        )
                    },
                problemsOnly = problems,
                copyConfirmed = confirmed,
                tileBenchmark = benchmark,
            )
        }.stateIn(viewModelScope, WhileUiSubscribed, DiagnosticsUiState.Initial)

    init {
        refresh()
        viewModelScope.launch {
            // Evaluated once: the sample tiles are part of the installed APK and cannot appear later.
            if (tileBenchmarkAvailable()) tileBenchmark.value = TileBenchmarkUi.IDLE
        }
    }

    fun onAction(action: DiagnosticsAction) =
        when (action) {
            DiagnosticsAction.Refresh -> refresh()
            DiagnosticsAction.CopyReport -> copyReport()
            DiagnosticsAction.ToggleProblemsOnly -> problemsOnly.update { !it }
            DiagnosticsAction.RunTileBenchmark -> runBenchmark()
            DiagnosticsAction.Reset -> reset()
        }

    private fun reset() {
        problemsOnly.value = false
        refresh()
    }

    private fun refresh() {
        collectionJob?.cancel()
        payloads.value = emptyPayloads()
        collectionJob =
            viewModelScope.launch {
                // Fresh registry per refresh: the production registry's
                // spectrum→logs gate is a single-use CompletableDeferred, so
                // reusing collectors across refreshes would leave it already
                // completed and the log tail would stop waiting on it.
                val collectors = collectorsProvider()
                // One child per section: a slow or wedged collector delays its
                // own row only, and every other section streams in around it.
                collectors.forEach { collector ->
                    launch {
                        val payload = collectOrUnavailable(collector)
                        payloads.update { it + (collector.id to payload) }
                    }
                }
            }
    }

    private fun runBenchmark() {
        // The atomic swap keeps a second tap from starting a parallel run.
        if (!tileBenchmark.compareAndSet(TileBenchmarkUi.IDLE, TileBenchmarkUi.RUNNING)) return
        viewModelScope.launch {
            try {
                runTileBenchmark()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "tile conversion benchmark failed", e)
            } finally {
                tileBenchmark.value = TileBenchmarkUi.IDLE
            }
            // The MAP section reads the recorded outcome only when collected again.
            refresh()
        }
    }

    private fun copyReport() {
        // Cancel any pulse still in flight: without this, two CopyReport
        // actions inside one confirmation window race two coroutines on the
        // same flag, and the first one's trailing `= false` reverts the
        // label right after the second copy re-confirms it.
        copyJob?.cancel()
        copyJob =
            viewModelScope.launch {
                copyToClipboard(diagnosticsReport(uiState.value.sections, nowEpochMs()))
                copyConfirmed.value = true
                delay(COPY_CONFIRM_MS)
                copyConfirmed.value = false
            }
    }

    /**
     * Run one collector, degrading a failure to [SectionPayload.Unavailable]:
     * on the screen that exists to surface failure, the absence itself is the
     * datum — a broken collector must never hide its siblings' findings.
     */
    private suspend fun collectOrUnavailable(collector: SectionCollector): SectionPayload =
        runCatching { collector.collect() }
            .onFailure {
                // runCatching also traps cancellation; rethrow to keep
                // structured concurrency intact (AppDrawerViewModel precedent).
                if (it is CancellationException) throw it
                Log.e(TAG, "${collector.id} collection failed", it)
            }.getOrDefault(SectionPayload.Unavailable)
}

private fun emptyPayloads(): Map<SectionId, SectionPayload?> = SectionId.entries.associateWith { null }

/** Wires the production registry and clipboard. */
internal val DiagnosticsViewModelFactory: ViewModelProvider.Factory =
    viewModelFactory {
        initializer {
            val application = application()
            DiagnosticsViewModel(
                collectorsProvider = { diagnosticsCollectors(application) },
                // This watch feeds only the live Session fact. It must not write
                // the process-wide trace: the dashboard's watch is the one
                // writer, and a second one that held the priority order
                // differently for a moment would alternate snapshots and push
                // the history this screen shows out of the bounded record.
                musicStateFlow = MusicSessionRepository(application, trace = DiscardingSessionTrace).stateFlow(),
                copyToClipboard = { text ->
                    // The platform clipboard expects main-thread writes.
                    withContext(Dispatchers.Main) {
                        application
                            .getSystemService<ClipboardManager>()
                            ?.setPrimaryClip(ClipData.newPlainText("Femto diagnostics", text))
                    }
                },
                tileBenchmarkAvailable = {
                    withContext(Dispatchers.IO) { hasTileBenchmarkSamples(application.assets::list) }
                },
                runTileBenchmark = {
                    withContext(Dispatchers.Default) {
                        runAndRecordTileBenchmark(
                            loadSamples = { readTileBenchmarkSamples { tileBenchmarkSamples(application.assets) } },
                            cores = Runtime.getRuntime().availableProcessors(),
                            elapsedRealtimeMs = SystemClock::elapsedRealtime,
                        )
                    }
                },
            )
        }
    }
