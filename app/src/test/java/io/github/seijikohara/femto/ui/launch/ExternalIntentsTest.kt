package io.github.seijikohara.femto.ui.launch

import android.app.Activity
import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.util.Log
import io.github.seijikohara.femto.BuildConfig
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.update.UpdateChannel
import io.github.seijikohara.femto.data.update.releasePageUrl
import io.github.seijikohara.femto.testfixtures.TokyoStation
import io.github.seijikohara.femto.testfixtures.installGeoMapsApp
import io.github.seijikohara.femto.ui.assistant.AssistantOption
import io.github.seijikohara.femto.ui.settings.SettingsDocument
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowToast
import kotlin.test.assertEquals

/**
 * Pin the intent each hand-off starts: its action, categories, data, type,
 * flags, target and the extras that carry meaning. Every start leaves from the
 * Activity it was given, so the intent Robolectric records is the one the
 * launcher sends.
 */
@RunWith(RobolectricTestRunner::class)
class ExternalIntentsTest {
    private val activity: Activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val intents = ExternalIntents(activity)

    @Test
    fun `the system assistant starts ACTION_ASSIST in a new task when one resolves`() {
        installActivity(
            ComponentName("com.example.assistant", "com.example.assistant.AssistActivity"),
            Intent.ACTION_ASSIST,
        )

        val launched = intents.launchSystemAssistant()

        assertEquals(
            listOf(true, StartedIntent(Intent.ACTION_ASSIST, flags = Intent.FLAG_ACTIVITY_NEW_TASK)),
            listOf(launched, nextStarted()),
        )
    }

    @Test
    fun `the system assistant starts nothing and reports so when none resolves`() {
        val launched = intents.launchSystemAssistant()

        assertEquals(listOf(false, null), listOf(launched, nextStarted()))
    }

    @Test
    fun `each assistant option starts its own action in a new task`() {
        val started =
            AssistantOption.entries.map { option ->
                intents.launchAssistantOption(option)
                nextStarted()
            }

        assertEquals(
            listOf(Intent.ACTION_ASSIST, Intent.ACTION_VOICE_COMMAND, Intent.ACTION_WEB_SEARCH).map { action ->
                StartedIntent(action, flags = Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            started,
        )
    }

    @Test
    fun `a voice query starts a web search for the spoken words in a new task`() {
        intents.submitVoiceQuery("coffee near me")

        assertEquals(
            StartedIntent(
                Intent.ACTION_WEB_SEARCH,
                flags = Intent.FLAG_ACTIVITY_NEW_TASK,
                extraKeys = setOf(SearchManager.QUERY),
                searchQuery = "coffee near me",
            ),
            nextStarted(),
        )
    }

    @Test
    fun `the system settings open in a new task`() {
        intents.openSystemSettings()

        assertEquals(StartedIntent(Settings.ACTION_SETTINGS, flags = Intent.FLAG_ACTIVITY_NEW_TASK), nextStarted())
    }

    @Test
    fun `each document opens its page in a new task`() {
        val started =
            SettingsDocument.entries.map { document ->
                intents.openDocument(document)
                nextStarted()
            }

        assertEquals(
            listOf(
                "https://github.com/seijikohara/femto-car-launcher/blob/main/PRIVACY.md",
                "https://github.com/seijikohara/femto-car-launcher/blob/main/TERMS.md",
                "https://cloud.google.com/maps-platform/terms",
                releasePageUrl(BuildConfig.UPDATE_FEED_BASE_URL, UpdateChannel.ofThisBuildOrNull),
            ).map { url -> StartedIntent(Intent.ACTION_VIEW, data = url, flags = Intent.FLAG_ACTIVITY_NEW_TASK) },
            started,
        )
    }

    @Test
    fun `an app category starts the main selector for that category in a new task`() {
        intents.launchAppCategory(Intent.CATEGORY_APP_MUSIC)

        assertEquals(appCategoryStart(Intent.CATEGORY_APP_MUSIC), nextStarted())
    }

    @Test
    fun `the dialer starts ACTION_DIAL with no number in a new task and nothing else`() {
        intents.launchDialer()

        assertEquals(
            listOf(StartedIntent(Intent.ACTION_DIAL, flags = Intent.FLAG_ACTIVITY_NEW_TASK), null),
            listOf(nextStarted(), nextStarted()),
        )
    }

    @Test
    fun `without a phone app the dialer opens the contacts app instead`() {
        shadowOf(activity.application).checkActivities(true)
        installActivity(
            ComponentName("com.example.contacts", "com.example.contacts.ContactsActivity"),
            Intent.ACTION_MAIN,
            Intent.CATEGORY_APP_CONTACTS,
        )

        intents.launchDialer()

        assertEquals(appCategoryStart(Intent.CATEGORY_APP_CONTACTS), nextStarted())
    }

    @Test
    fun `a position opens in the one maps app at street level in a new task`() {
        val maps = activity.installGeoMapsApp()

        intents.launchGeo(latitude = 35.681236, longitude = 139.767125)

        assertEquals(
            StartedIntent(
                Intent.ACTION_VIEW,
                data = "geo:35.681236,139.767125?z=15",
                flags = Intent.FLAG_ACTIVITY_NEW_TASK,
                component = maps.flattenToString(),
            ),
            nextStarted(),
        )
    }

    @Test
    fun `a position with no maps app but the launcher starts nothing`() {
        intents.launchGeo(latitude = 35.681236, longitude = 139.767125)

        assertEquals(null, nextStarted())
    }

    @Test
    fun `a destination opens in the one maps app with its label in a new task`() {
        val maps = activity.installGeoMapsApp()

        intents.launchDestination(TokyoStation, label = "Home")

        assertEquals(
            StartedIntent(
                Intent.ACTION_VIEW,
                data = "geo:35.681236,139.767125?q=35.681236,139.767125(Home)",
                flags = Intent.FLAG_ACTIVITY_NEW_TASK,
                component = maps.flattenToString(),
            ),
            nextStarted(),
        )
    }

    @Test
    fun `a destination with no maps app but the launcher starts nothing`() {
        intents.launchDestination(PlaceTarget.Query("Airport"), label = "")

        assertEquals(null, nextStarted())
    }

    @Test
    fun `the notification access settings open in a new task`() {
        intents.openNotificationListenerSettings()

        assertEquals(
            StartedIntent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, flags = Intent.FLAG_ACTIVITY_NEW_TASK),
            nextStarted(),
        )
    }

    @Test
    fun `a start the platform accepts reports success and starts the intent unchanged`() {
        val started = intents.tryStart(Intent(UNRESOLVED_ACTION))

        assertEquals(listOf(true, StartedIntent(UNRESOLVED_ACTION, flags = 0)), listOf(started, nextStarted()))
    }

    @Test
    fun `a start nothing resolves reports failure and logs the action and the exception class`() {
        shadowOf(activity.application).checkActivities(true)

        val started = intents.tryStart(Intent(UNRESOLVED_ACTION))

        assertEquals(
            listOf(false, null, listOf(Log.WARN to "no handler for $UNRESOLVED_ACTION: ActivityNotFoundException")),
            listOf(started, nextStarted(), ShadowLog.getLogsForTag("MainActivity").map { it.type to it.msg }),
        )
    }

    // With no browser installed, the release page row only logged a warning.
    @Test
    fun `a document no app can open says so`() {
        shadowOf(activity.application).checkActivities(true)

        intents.openDocument(SettingsDocument.RELEASE_PAGE)

        assertEquals(activity.getString(R.string.open_link_no_app), ShadowToast.getTextOfLatestToast())
    }

    private fun nextStarted(): StartedIntent? = shadowOf(activity).nextStartedActivity?.let(::StartedIntent)

    private fun appCategoryStart(category: String): StartedIntent =
        StartedIntent(
            Intent.ACTION_MAIN,
            categories = setOf(Intent.CATEGORY_LAUNCHER),
            flags = Intent.FLAG_ACTIVITY_NEW_TASK,
            selector = StartedIntent(Intent.ACTION_MAIN, categories = setOf(category), flags = 0),
        )

    private fun installActivity(
        component: ComponentName,
        action: String,
        vararg categories: String,
    ) {
        shadowOf(activity.packageManager).run {
            addActivityIfNotPresent(component)
            addIntentFilterForActivity(
                component,
                IntentFilter(action).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    categories.forEach(::addCategory)
                },
            )
        }
    }

    /** The parts of a started intent the launcher sets, comparable in one assertion. */
    private data class StartedIntent(
        val action: String?,
        val categories: Set<String>? = null,
        val data: String? = null,
        val type: String? = null,
        val flags: Int,
        val packageName: String? = null,
        val component: String? = null,
        val extraKeys: Set<String>? = null,
        val searchQuery: String? = null,
        val selector: StartedIntent? = null,
    ) {
        constructor(intent: Intent) : this(
            action = intent.action,
            categories = intent.categories,
            data = intent.dataString,
            type = intent.type,
            flags = intent.flags,
            packageName = intent.`package`,
            component = intent.component?.flattenToString(),
            extraKeys = intent.extras?.keySet(),
            searchQuery = intent.getStringExtra(SearchManager.QUERY),
            selector = intent.selector?.let(::StartedIntent),
        )
    }
}

// An action no activity in the test's package manager takes. Robolectric still
// accepts its start unless checkActivities is on, which the failure test sets.
private const val UNRESOLVED_ACTION = "io.github.seijikohara.femto.test.NO_SUCH_ACTION"
