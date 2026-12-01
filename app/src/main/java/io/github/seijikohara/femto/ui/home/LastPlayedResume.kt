package io.github.seijikohara.femto.ui.home

import io.github.seijikohara.femto.data.music.MusicCardState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The music card's resume of the track that played last: [overlay] marks the card's offer as resuming while an
 * attempt runs, and [start] runs one attempt in [scope]. Built once per [HomeViewModel], so one attempt runs at a
 * time across collection restarts.
 */
internal class LastPlayedResume(
    // The resume chain for the track that played last; see HomeViewModel's resumeLastPlayed.
    private val resumeLastPlayed: suspend (packageName: String) -> Boolean,
    private val scope: CoroutineScope,
) {
    // The app whose last played track a resume attempt is bringing back, or
    // null. One attempt at a time: a tap while one runs does nothing.
    private val resumingPackage = MutableStateFlow<String?>(null)

    // The music card's state as the dashboard last received it, mirrored as
    // it passes into uiState. A resume attempt waits on this alone for the
    // card to show the playback: a wait on uiState would subscribe to it and,
    // with the dashboard left, restart every dashboard source for the wait.
    private val cardMusic = MutableStateFlow(HomeUiState.Initial.musicState)

    // The card's state from [source] as the dashboard shows it, mirrored into cardMusic as it passes.
    fun overlay(source: Flow<MusicCardState>): Flow<MusicCardState> =
        source
            .onEach { cardMusic.value = it }
            .combine(resumingPackage) { music, resuming -> music.resumingIn(resuming) }

    // Resume the track the card offers from [packageName], unless an attempt
    // already runs. The card must still offer that app: a tap that lands after
    // a live session took the card would otherwise wake a second app over it.
    // The flag clears however the attempt ends, cancellation included, so the
    // button is usable again whenever the card still offers the track. [shown]
    // is the card's state on the dashboard now (HomeViewModel.uiState).
    fun start(
        packageName: String,
        shown: MusicCardState,
    ) {
        val offered = shown.offeredPackageOrNull() == packageName
        if (offered && resumingPackage.compareAndSet(null, packageName)) {
            scope.launch {
                try {
                    if (resumeLastPlayed(packageName)) awaitCardLeaves(packageName)
                } finally {
                    resumingPackage.value = null
                }
            }
        }
    }

    // The attempt sees the app play before the card does: the card's state
    // takes its own way (the session watch, the store, back to the main
    // thread). Until the card stops offering the track the button stays
    // pending, so a tap in between cannot send prepare() and play() again to
    // an app already playing, which an older app answers by reloading the
    // track. Bounded, in case the card never hears of the playback, as when
    // the dashboard is no longer collecting: the wait reads the card's mirror
    // (cardMusic) and subscribes to nothing.
    private suspend fun awaitCardLeaves(packageName: String) {
        withTimeoutOrNull(RESUME_SETTLE_GRACE_MS) {
            cardMusic.first { it.offeredPackageOrNull() != packageName }
        }
    }
}

/**
 * How long, after an attempt started playback, the resume button stays pending at most while the card has not yet
 * switched from the last played track to the live session. The switch normally takes well under a second; internal
 * so tests probe both sides.
 */
internal const val RESUME_SETTLE_GRACE_MS = 3_000L

// The app whose last played track the card offers, or null.
private fun MusicCardState.offeredPackageOrNull(): String? = (this as? MusicCardState.LastPlayed)?.track?.packageName

// The card's last played track from [packageName], marked as resuming while an attempt for it runs; any other state
// passes unchanged.
private fun MusicCardState.resumingIn(packageName: String?): MusicCardState =
    (this as? MusicCardState.LastPlayed)
        ?.takeIf { it.track.packageName == packageName }
        ?.copy(resuming = true)
        ?: this
