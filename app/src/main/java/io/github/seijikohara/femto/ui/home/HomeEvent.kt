package io.github.seijikohara.femto.ui.home

import android.content.ComponentName
import io.github.seijikohara.femto.data.places.PlaceTarget

/**
 * One-shot side-effect signals emitted by [HomeViewModel] for the host to act on.
 *
 * Events are distinct from [HomeAction] (input) and [HomeUiState] (output): they
 * carry transient navigation / system-call requests that must not be replayed
 * on configuration change. Subscribers collect them via a `SharedFlow` so the
 * latest value is not retained.
 */
internal sealed interface HomeEvent {
    /** Launch a known launcher activity (typically picked from the app drawer or a home shortcut). */
    data class LaunchComponent(
        val component: ComponentName,
    ) : HomeEvent

    /**
     * Launch whichever app is registered for an
     * [android.content.Intent] selector category (e.g. `CATEGORY_APP_MAPS`).
     * Categories let the launcher defer to whichever app is installed and
     * elected by the user, rather than hard-coding a package.
     */
    data class LaunchAppCategory(
        val intentCategory: String,
    ) : HomeEvent

    /**
     * Open the dial pad of whichever phone app the device uses. No selector
     * category names a phone app, so this is its own event: the host sends
     * `ACTION_DIAL`, and falls back to the contacts app on a unit that has no
     * phone app (many head units have no telephony).
     */
    data object LaunchDialer : HomeEvent

    /**
     * Open whichever maps app handles a `geo:` URI, centred on the given
     * coordinates. The event carries only the position; the host builds the
     * package-agnostic `geo:` intent so the user's elected maps app resolves it,
     * rather than hard-coding a provider or scheme.
     */
    data class LaunchGeo(
        val latitude: Double,
        val longitude: Double,
    ) : HomeEvent

    /**
     * Hand a destination to whichever app handles `geo:`. Like [LaunchGeo], the
     * event carries only the destination; the host builds the URI through
     * `geoHandoffUri`, so no provider is hard-coded.
     */
    data class LaunchDestination(
        val target: PlaceTarget,
        val label: String,
    ) : HomeEvent

    /** Open the system "Notification listener access" settings so the user can grant our NLS. */
    data object OpenNotificationListenerSettings : HomeEvent

    /**
     * Open the in-app settings screen (units, theme, font, system links). With
     * [startUpdate] (the update prompt's "Update") it opens on the Updates
     * category and starts the one-tap update there.
     */
    data class OpenInAppSettings(
        val startUpdate: Boolean = false,
    ) : HomeEvent

    /**
     * Open the in-app licences and credits screen. The map and weather credits
     * route here rather than to a browser: it keeps a driving surface inside the
     * app, and the screen carries every data source's licence and link.
     */
    data object OpenLicenses : HomeEvent

    /**
     * Open the assistant. The host resolves the user's assistant-launch setting:
     * the system assistant overlay, or the in-launcher voice sheet.
     */
    data object OpenAssistant : HomeEvent
}
