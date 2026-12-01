package io.github.seijikohara.femto.ui.home

import android.content.ComponentName
import io.github.seijikohara.femto.data.music.MusicCommand
import io.github.seijikohara.femto.data.routing.ActiveRoute
import io.github.seijikohara.femto.data.routing.NavigationSettings
import io.github.seijikohara.femto.data.routing.RouteFix
import io.github.seijikohara.femto.data.update.UpdateSettings
import io.github.seijikohara.femto.data.update.UpdateState
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

// HomeViewModel's dependencies, grouped by the part of the dashboard that reads them, so the factory and the tests
// pass four ports instead of one long parameter list. Each port holds the instances its caller built, once: a port
// never builds a flow of its own.

/** What the update offer (DashboardUpdateOffer) reads and records. */
internal class UpdatePort(
    // The updater's state; drives the dock's update badge and the update prompt.
    // Defaults to a build that never checks, so previews and tests that do not
    // exercise either are unaffected.
    val state: Flow<UpdateState> = flowOf(UpdateState.Disabled),
    // The updater's store: the prompt reads which build it has asked about
    // (UpdateSettings.promptedVersionCode) and records each answer, and both
    // the prompt and the dock's dot leave a skipped build alone.
    val settings: Flow<UpdateSettings> = flowOf(UpdateSettings.Default),
    val record: suspend (Int) -> Unit = {},
)

/** What the music card commands, resumes and draws its spectrum from. */
internal class MusicPort(
    val send: (MusicCommand) -> Unit = {},
    val resumeLastSession: () -> Unit = {},
    // The resume chain for the track that played last (MediaResumer.resume),
    // true when it started playback. Run in viewModelScope so clearing the
    // dashboard cancels it and its browser connection goes with it.
    val resumeLastPlayed: suspend (packageName: String) -> Boolean = { false },
    val resolveSource: (String) -> ComponentName? = { null },
    val spectrumEnabled: Flow<Boolean> = flowOf(false),
    val spectrumBandsFor: (Flow<Boolean>) -> Flow<FloatArray?> = { flowOf(null) },
)

/** What the route follow (DashboardRouteFollow) and the route's actions read and call. */
internal class RoutePort(
    // The active route (ActiveRouteStore) and whether this build and map backend
    // offer routing (routingAvailableFlow). Default to none and off, so previews
    // and tests that do not exercise routing show none of it.
    val active: Flow<ActiveRoute?> = flowOf(null),
    val available: Flow<Boolean> = flowOf(false),
    val clear: () -> Unit = {},
    // Where the follow reports that the vehicle left the route of a session, and
    // that it is back on it (the Rerouter).
    val onLeftRoute: (session: Long, fix: RouteFix) -> Unit = { _, _ -> },
    val onBackOnRoute: (session: Long) -> Unit = {},
    // The route choice card's two actions on the store: a candidate becomes the
    // route followed, and the card closes keeping the route chosen.
    val select: (session: Long, index: Int) -> Unit = { _, _ -> },
    val closeChoice: (session: Long) -> Unit = {},
    // The time of each live GPS fix, taken as the trip meter takes fixes, for
    // the route kept across a restart (RoutePersistence): its last-driven
    // stamp and its check at the first fix, which also runs with no route on
    // the map. Defaults to nowhere, so previews and tests are unaffected.
    val onGpsFix: (timeEpochMs: Long) -> Unit = {},
    // The Navigation settings the dashboard reads (Settings → Navigation):
    // which time the speed readout's route row shows, whether the map draws
    // the vehicle on the route line while it drives along it, and what the
    // turn card shows. Defaults to the settings' defaults.
    val navigationSettings: Flow<NavigationSettings> = flowOf(NavigationSettings.Default),
    // The write behind the turn card's control: the Spoken prompts setting.
    val setSpokenPrompts: suspend (Boolean) -> Unit = {},
    // True while the speaker cannot speak (TurnSpeaker's status is Unavailable), which takes the control for the
    // spoken prompts off the turn card; the default speaks. Where routing is off the factory passes the default, so
    // the speaker is never created there.
    val voiceUnavailable: Flow<Boolean> = flowOf(false),
)

/** What the spoken turn prompts (TurnVoice) say, in which unit, and through which engine. */
internal class TurnVoicePort(
    // The sentence a turn prompt speaks, in the unit it is spoken in; the
    // factory reads the app's string resources. The default is empty, as the
    // default callbacks below never speak it.
    val text: (TurnPrompt, SpeedUnit) -> String = { _, _ -> "" },
    // The spoken turn prompts (TurnSpeaker): open the engine for the route
    // now followed, speak a prompt (with the label diagnostics keep of it),
    // and close it again. Default to nothing, so previews and tests that do
    // not exercise voice never reach an engine.
    val open: () -> Unit = {},
    val speak: (text: String, label: String) -> Unit = { _, _ -> },
    val close: () -> Unit = {},
    // The speed unit the spoken distances use, resolved from the display
    // settings the way the dashboard resolves it.
    val speedUnit: Flow<SpeedUnit> = flowOf(SpeedUnit.KILOMETERS_PER_HOUR),
)
