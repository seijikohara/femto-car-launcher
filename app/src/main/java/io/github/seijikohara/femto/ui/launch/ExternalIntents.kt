package io.github.seijikohara.femto.ui.launch

import android.app.Activity
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.net.toUri
import io.github.seijikohara.femto.BuildConfig
import io.github.seijikohara.femto.MAIN_ACTIVITY_TAG
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.common.survivingActivityStart
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.places.destinationIntent
import io.github.seijikohara.femto.data.places.geoCentreUri
import io.github.seijikohara.femto.data.places.geoLaunchIntentOrNull
import io.github.seijikohara.femto.data.places.geoViewIntent
import io.github.seijikohara.femto.data.update.UpdateChannel
import io.github.seijikohara.femto.data.update.releasePageUrl
import io.github.seijikohara.femto.ui.assistant.AssistantOption
import io.github.seijikohara.femto.ui.settings.SettingsDocument

/**
 * Start the other apps, system screens and web pages the launcher hands off
 * to. Every start goes through [activity], the launcher's own Activity, as it
 * did when these helpers were members of that Activity, so each intent keeps
 * exactly the flags it sets here.
 */
internal class ExternalIntents(
    private val activity: Activity,
) {
    /**
     * Launch the device's default assistant (`ACTION_ASSIST`). Assistants such
     * as the stock voice assistant render as an overlay above the dashboard, so
     * the launcher stays visible underneath and needs no in-app UI. Returns
     * false when no assistant resolves (e.g. a head unit without one) so the
     * caller falls back to the in-launcher voice sheet.
     */
    fun launchSystemAssistant(): Boolean =
        assistantIntent(AssistantOption.ASSISTANT).let { intent ->
            activity.packageManager.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0)) != null &&
                tryStart(intent)
        }

    // Fire the intent matching the user's elected assistant option. No package is
    // hard-coded, so each action defers to whichever app the user has elected and
    // works across markets and OEM assistants. A missing handler is a silent
    // no-op (tryStart swallows ActivityNotFoundException).
    fun launchAssistantOption(option: AssistantOption) {
        tryStart(assistantIntent(option))
    }

    private fun assistantIntent(option: AssistantOption): Intent {
        val action =
            when (option) {
                AssistantOption.ASSISTANT -> Intent.ACTION_ASSIST
                AssistantOption.VOICE_COMMAND -> Intent.ACTION_VOICE_COMMAND
                AssistantOption.VOICE_SEARCH -> Intent.ACTION_WEB_SEARCH
            }
        return Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    // Dispatch a phrase the user spoke into the in-launcher voice surface. The
    // capture happened in-process (no system-assistant hand-off); the action is a
    // plain web search so it resolves across markets and OEMs. A missing handler
    // is a silent no-op (tryStart swallows ActivityNotFoundException).
    fun submitVoiceQuery(query: String) {
        val intent =
            Intent(Intent.ACTION_WEB_SEARCH)
                .putExtra(SearchManager.QUERY, query)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        tryStart(intent)
    }

    fun openSystemSettings() {
        val intent =
            Intent(Settings.ACTION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        tryStart(intent)
    }

    fun openDocument(document: SettingsDocument) {
        val url =
            when (document) {
                SettingsDocument.PRIVACY_POLICY -> PRIVACY_POLICY_URL
                SettingsDocument.TERMS -> TERMS_URL
                SettingsDocument.GOOGLE_MAPS_PLATFORM_TERMS -> GOOGLE_MAPS_PLATFORM_TERMS_URL
                SettingsDocument.RELEASE_PAGE -> ReleasePageUrl
            }
        val intent =
            Intent(Intent.ACTION_VIEW, url.toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // A tap on a link row that starts nothing must say so: a head unit
        // without a browser otherwise gave no sign at all. Settings has no
        // message surface of its own, so the message is a toast.
        if (!tryStart(intent)) {
            Toast.makeText(activity, R.string.open_link_no_app, Toast.LENGTH_SHORT).show()
        }
    }

    fun launchAppCategory(category: String) {
        // makeMainSelectorActivity defers picker to whichever app the user has
        // elected as the default for the given semantic category — works
        // across markets without a hard-coded package list.
        val intent =
            Intent
                .makeMainSelectorActivity(Intent.ACTION_MAIN, category)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        tryStart(intent)
    }

    // ACTION_DIAL opens the dial pad of whichever phone app the device uses,
    // with no number filled in, and needs no permission. Many head units have
    // no telephony and so no phone app: there the contacts app, where this
    // button led before, is the closest thing to one.
    fun launchDialer() {
        if (!tryStart(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) {
            launchAppCategory(Intent.CATEGORY_APP_CONTACTS)
        }
    }

    // A bare geo: URI lets whichever maps app the user has elected resolve the
    // position; no provider or package is hard-coded. The launcher takes geo:
    // itself (ReceiveDestinationActivity), so the start goes through
    // geoLaunchIntentOrNull, which never resolves it back to the launcher.
    fun launchGeo(
        latitude: Double,
        longitude: Double,
    ) {
        activity
            .geoLaunchIntentOrNull(geoViewIntent(geoCentreUri(latitude, longitude, MAPS_ZOOM_LEVEL)))
            ?.let(::tryStart)
    }

    // The destination panel's hand-off: the same package-agnostic geo: start
    // as launchGeo, carrying a query or a labelled point (destinationIntent).
    // The panel already says so when no app takes it (hasDestinationHandler);
    // a handler removed between that check and the tap leaves a no-op here.
    // tryStart logs only the action and the exception class
    // (launchFailureLogLine), because the platform's exception message embeds
    // the Intent and its destination.
    fun launchDestination(
        target: PlaceTarget,
        label: String,
    ) {
        activity.geoLaunchIntentOrNull(destinationIntent(target, label))?.let(::tryStart)
    }

    fun openNotificationListenerSettings() {
        val intent =
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        tryStart(intent)
    }

    /**
     * Start [intent], returning whether an activity handled it. Fire-and-forget
     * callers ignore the result. The two failures a HOME launcher must survive
     * are swallowed as a silent no-op rather than a dead-click crash:
     * [ActivityNotFoundException] (the head unit has no app for the target) and
     * [SecurityException] (the target activity is non-exported or
     * permission-guarded — common on OEM head units). Other failures propagate.
     * The log line names only the target and the exception class
     * ([launchFailureLogLine]): the Intent may carry a destination.
     */
    fun tryStart(intent: Intent): Boolean =
        survivingActivityStart(
            log = { e ->
                when (e) {
                    is ActivityNotFoundException -> {
                        Log.w(MAIN_ACTIVITY_TAG, launchFailureLogLine("no handler for", intent, e))
                    }

                    else -> {
                        Log.w(MAIN_ACTIVITY_TAG, launchFailureLogLine("not permitted to launch", intent, e))
                    }
                }
            },
        ) { activity.startActivity(intent) }
}

/**
 * Return the WARN line for a launch [failure]: [prefix], the target (component
 * or action), and the exception's class name only. Never the message or the
 * throwable: ActivityNotFoundException's message embeds the Intent, whose data
 * keeps an opaque `geo:` URI's coordinates, query and label, and the
 * diagnostics report collects the app's WARN lines into a report the user
 * shares.
 */
internal fun launchFailureLogLine(
    prefix: String,
    intent: Intent,
    failure: Exception,
): String = "$prefix ${intent.component?.flattenToShortString() ?: intent.action}: ${failure.javaClass.simpleName}"

// Street-level zoom for the geo: handoff — close enough to read nearby roads
// without dropping below neighbourhood context.
private const val MAPS_ZOOM_LEVEL = 15

// The project's own documents, rendered on GitHub: the privacy policy
// (Settings -> System -> Privacy policy) and the application's terms of service
// (Settings -> System -> Terms), which carry the notices Google Maps Platform
// requires of a Customer Application's terms.
private const val PRIVACY_POLICY_URL = "https://github.com/seijikohara/femto-car-launcher/blob/main/PRIVACY.md"
private const val TERMS_URL = "https://github.com/seijikohara/femto-car-launcher/blob/main/TERMS.md"

// Google's own Maps Platform terms, linked from the API-key row so the person
// who attaches a billing account can read the restrictions that bind their use
// of the key before entering it.
private const val GOOGLE_MAPS_PLATFORM_TERMS_URL = "https://cloud.google.com/maps-platform/terms"

// This build's channel's latest release page (Settings -> Updates -> Open release
// page), derived from the feed the updater reads so that a fork or a test feed
// sends the manual path to the same releases as the in-app one. A getter, not a
// stored value: a stored top-level value would be computed when this file's
// class first loads, and the getter waits for the tap.
private val ReleasePageUrl: String
    get() = releasePageUrl(BuildConfig.UPDATE_FEED_BASE_URL, UpdateChannel.ofThisBuildOrNull)
