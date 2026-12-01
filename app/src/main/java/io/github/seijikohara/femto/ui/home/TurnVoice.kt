package io.github.seijikohara.femto.ui.home

import io.github.seijikohara.femto.ui.locale.SpeedUnit

/**
 * The dashboard's spoken turn prompts: one per [HomeViewModel], stepped from the one collection of the route follow
 * that [HomeViewModel.uiState] makes, and closed when that collection ends. Built once per view model, so the
 * planner's memory survives a collection restart. The callbacks are the view model's own voice parameters.
 */
internal class TurnVoice(
    private val openTurnVoice: () -> Unit,
    private val speakTurnPrompt: (text: String, label: String) -> Unit,
    private val closeTurnVoice: () -> Unit,
    private val turnPromptText: (TurnPrompt, SpeedUnit) -> String,
) {
    // These two are touched only from the route follow's one collection, one emission after another.
    private var promptMemory = TurnPromptMemory()
    private var voiceOpen = false

    // The follow the engine was last opened for: one opening per follow, since a device that cannot speak would
    // otherwise be asked again at every fix.
    private var openedFollow = -1

    // Run for each emission of the route as the dashboard shows it. Voice is wanted while a route is followed, the
    // stored settings are read (with the speed unit), and both the turn card and its spoken prompts are on; then the
    // engine is opened once for the follow, and a prompt that has come due is spoken. When voice stops being wanted
    // (a setting off, the route gone) after this view model opened the engine, the engine is closed once; the planner's
    // memory stays, so a turn that shows again after a hide is not announced a second time. Nothing is sent while
    // voice was never opened, so a build without routing, and a route that never spoke, never create the speaker.
    fun step(
        route: FollowedRoute?,
        card: TurnCardState?,
        input: NavigationInput?,
        unit: SpeedUnit?,
    ) {
        val stored = input?.settings
        if (route != null && stored != null && unit != null && stored.turnCard && stored.spokenPrompts) {
            if (!voiceOpen || openedFollow != route.followId) {
                voiceOpen = true
                openedFollow = route.followId
                openTurnVoice()
            }
            promptMemory
                .step(route.followId, card, route.speedMetersPerSecond)
                .also { promptMemory = it.memory }
                .prompt
                ?.let { prompt -> speakTurnPrompt(turnPromptText(prompt, unit), prompt.label()) }
        } else if (voiceOpen) {
            voiceOpen = false
            closeTurnVoice()
        }
    }

    // The collection ending: the engine, if this view model opened it, goes with it.
    fun close() {
        if (voiceOpen) {
            voiceOpen = false
            closeTurnVoice()
        }
    }
}
