package io.github.seijikohara.femto.ui.home

import io.github.seijikohara.femto.data.common.catchAsDefault
import io.github.seijikohara.femto.data.location.VehicleMotion
import io.github.seijikohara.femto.data.location.withParkedDwell
import io.github.seijikohara.femto.data.update.UpdateManifest
import io.github.seijikohara.femto.data.update.UpdateSettings
import io.github.seijikohara.femto.data.update.UpdateState
import io.github.seijikohara.femto.data.update.offersUpdate
import io.github.seijikohara.femto.data.update.promptedFor
import io.github.seijikohara.femto.data.update.skipped
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The dashboard's update offer: the dock's update dot ([badge]), the update prompt before
 * [HomeViewModel.updatePrompt] shares it ([prompt]), and the prompt's answer ([answer]). Built once per view model,
 * so the answers given in this process outlast a collection restart. Both flows stay cold; [answer] records in
 * [scope].
 */
internal class DashboardUpdateOffer(
    updateStateFlow: Flow<UpdateState>,
    updateSettingsFlow: Flow<UpdateSettings>,
    vehicleMotion: Flow<VehicleMotion>,
    private val recordUpdatePrompted: suspend (Int) -> Unit,
    private val scope: CoroutineScope,
) {
    // The builds the update prompt has been answered about in this process. The
    // prompt closes on the answer itself, not on the store's write: a slow disk
    // would hold it open after the tap, and a full or damaged one would never
    // close it (the updater keeps its daily gate in memory for the same
    // reason). The store carries the answers to later processes.
    private val answeredVersionCodes = MutableStateFlow(emptySet<Int>())

    // The dock's update dot: an update is on offer and a live GPS fix shows the
    // vehicle parked (fail-closed; see VehicleMotion). The motion is judged as
    // each GPS fix or trip update arrives, never as other cards update, and a
    // parked verdict ages out once no fix follows (vehicleMotionFlow), so the
    // dot goes when the receiver goes quiet. Seeded with "no dot": the
    // updater resolves off the main thread when first collected
    // (UpdateRepository.observe), and the dashboard's combine emits only once
    // every source has, so an unseeded slot would hold the whole dashboard back.
    // A skipped build raises no dot; a broken store fails open, as the
    // prompt's read does.
    val badge: Flow<Boolean> =
        combine(
            updateStateFlow,
            updateSettingsFlow.catchAsDefault(HOME_VIEW_MODEL_TAG, "update badge settings", UpdateSettings.Default),
            vehicleMotion,
        ) { state, settings, motion -> state.offersUpdate(settings) && motion == VehicleMotion.PARKED }
            .onStart { emit(false) }
            .distinctUntilChanged()
            .catchAsDefault(HOME_VIEW_MODEL_TAG, "update badge", false)

    // What HomeViewModel.updatePrompt shares; its KDoc says when an offer asks.
    val prompt: Flow<UpdateManifest?> =
        combine(
            updateStateFlow,
            // Caught on its own, and failing open: a broken store may ask again
            // after a restart, while the answers kept in this process hold.
            updateSettingsFlow.catchAsDefault(HOME_VIEW_MODEL_TAG, "update settings", UpdateSettings.Default),
            answeredVersionCodes,
            vehicleMotion.withParkedDwell(UPDATE_PROMPT_PARKED_DWELL_MS),
        ) { state, settings, answered, reading ->
            state.promptableOfferOrNull()?.takeIf { offer ->
                reading.parkedThroughDwell &&
                    offer.versionCode !in answered &&
                    !settings.promptedFor(offer.versionCode) &&
                    !settings.skipped(offer.versionCode)
            }
        }.distinctUntilChanged()
            .catchAsDefault(HOME_VIEW_MODEL_TAG, "update prompt", null)

    // Either answer settles the prompt for build [versionCode]: it closes at
    // once, and never asks about the build again, in this process or a later one.
    fun answer(versionCode: Int) {
        answeredVersionCodes.update { it + versionCode }
        scope.launch { recordUpdatePrompted(versionCode) }
    }
}

/**
 * How long the vehicle must read PARKED without a break before the
 * dashboard's update prompt asks. Most traffic-light stops are shorter, and a
 * car parked at its destination stays longer, so the prompt meets a driver who
 * has arrived rather than one about to pull away. The dock's dot does not wait.
 *
 * A known consequence: with the location "minimum distance" setting above 0,
 * fixes stop while the car stands still, PARKED ages out after
 * LOCATION_STALE_THRESHOLD_MS, and the prompt never reaches the dwell. The dot
 * (while fixes last) and Settings still offer the update. Internal so tests
 * probe both sides of the dwell.
 */
internal const val UPDATE_PROMPT_PARKED_DWELL_MS = 60_000L

// The offer the update prompt may ask about: one still waiting for the user's
// first step, to download it or to install the verified file. An update under
// way has already been acted on, and a failed one is Settings' to explain.
private fun UpdateState.promptableOfferOrNull(): UpdateManifest? =
    when (this) {
        is UpdateState.Available -> manifest
        is UpdateState.Ready -> manifest
        else -> null
    }
