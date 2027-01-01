package io.github.seijikohara.femto

import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.seijikohara.femto.data.apps.AppsRepository
import io.github.seijikohara.femto.data.display.AssistantLaunchSetting
import io.github.seijikohara.femto.data.display.ClockSetting
import io.github.seijikohara.femto.data.display.DisplayPreferences
import io.github.seijikohara.femto.data.display.DisplaySettings
import io.github.seijikohara.femto.data.display.FullscreenSetting
import io.github.seijikohara.femto.data.display.ThemeMode
import io.github.seijikohara.femto.data.dock.DockPreferences
import io.github.seijikohara.femto.data.fonts.FontRepository
import io.github.seijikohara.femto.data.system.SystemPermissionSignals
import io.github.seijikohara.femto.data.update.dismissUpdateNotification
import io.github.seijikohara.femto.ui.common.FullscreenHost
import io.github.seijikohara.femto.ui.home.DashboardSettings
import io.github.seijikohara.femto.ui.home.HomeEvent
import io.github.seijikohara.femto.ui.home.HomeRoute
import io.github.seijikohara.femto.ui.home.components.DockConfig
import io.github.seijikohara.femto.ui.home.components.toGlassConfig
import io.github.seijikohara.femto.ui.home.components.toMapConfig
import io.github.seijikohara.femto.ui.home.components.toPanelVisibility
import io.github.seijikohara.femto.ui.host.LauncherSheetHost
import io.github.seijikohara.femto.ui.host.LauncherSheetsState
import io.github.seijikohara.femto.ui.host.StayHomeOnBack
import io.github.seijikohara.femto.ui.host.SystemOrientationEffect
import io.github.seijikohara.femto.ui.host.SystemWindowEffects
import io.github.seijikohara.femto.ui.launch.ExternalIntents
import io.github.seijikohara.femto.ui.locale.resolved
import io.github.seijikohara.femto.ui.settings.SettingsDestinations
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.buildFontFamily
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity :
    GrantWatchingActivity(),
    FullscreenHost {
    // The fullscreen choice applied to this window (SystemWindowEffects writes
    // it), which the dialogs this activity hosts follow.
    override var fullscreen by mutableStateOf(false)

    private val appsRepository by lazy { AppsRepository(this) }
    private val displayPreferences by lazy { DisplayPreferences(this) }
    private val dockPreferences by lazy { DockPreferences(this) }
    private val fontRepository by lazy { FontRepository.get(this) }
    private val intents by lazy { ExternalIntents(this) }

    // Backs the splash keep-on-screen condition: stays false while the settings
    // gate in setContent renders nothing, so the splash covers those empty frames
    // instead of lifting onto the bare window background. Main-thread only (a
    // SideEffect writes it, the splash's pre-draw check reads it), so a plain
    // field suffices.
    private var settingsReady = false

    // Second leg of the splash gate: the chosen font face swaps in when its
    // disk resolve (or download) lands, and a swap after the first frame
    // remeasures text and visibly reflows every panel. Set once the first
    // FontRepository resolution pass settles, or FONT_SPLASH_TIMEOUT_MS
    // passes — whichever comes first. Main-thread only, like settingsReady.
    private var fontsReady = false

    // Whether the startup request for the dashboard permissions still waits for
    // its result. The notification ask waits for it (BackgroundRangingController):
    // Android answers a request made meanwhile without a dialog. Main-thread only.
    private var dashboardRequestInFlight = false

    // Emit on the process-wide refresh signal so permission-gated flows (e.g.
    // the Bluetooth dock indicator) re-read after a late runtime grant.
    private val permissionsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            dashboardRequestInFlight = false
            SystemPermissionSignals.refreshes.tryEmit(Unit)
        }

    // The trip notification's own launcher: its empty result re-arms the ask
    // instead of refreshing (see onNotificationAskResult).
    private val notificationLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            onNotificationAskResult(it)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Without this the splash dismisses on the first drawn frame — which the
        // settings gate in setContent leaves intentionally empty — flashing the
        // bare window background until the first DataStore emission lands. The
        // fonts leg holds it until the theme's typeface is the real one, so the
        // dashboard lays out once instead of visibly reflowing on the font swap.
        splash.setKeepOnScreenCondition { !(settingsReady && fontsReady) }
        lifecycleScope.launch {
            // A cached or system face settles in tens of milliseconds; the
            // timeout only bites on a cold cache over a slow network, where the
            // late swap is the lesser evil against holding the cold start.
            withTimeoutOrNull(FONT_SPLASH_TIMEOUT_MS) { fontRepository.resolvedOnce.first { it } }
            fontsReady = true
        }
        enableEdgeToEdge()
        requestRuntimePermissions(permissionsLauncher) { dashboardRequestInFlight = true }
        BackgroundRangingController(this, notificationLauncher, { dashboardRequestInFlight })
            .observeBackgroundRanging()
        setContent {
            // First, so every handler the dashboard composes goes before it; above the
            // settings gate below, so it also covers the splash.
            StayHomeOnBack()
            // User display settings override the locale/system defaults; the theme
            // + font feed FemtoTheme, the units + clock feed the dashboard.
            // Null-initial (like `orientation` below) so the dashboard gate can wait
            // for the first persisted values instead of compositing a default tree.
            val display by displayPreferences.settings.collectAsStateWithLifecycle(
                initialValue = null,
            )
            val context = LocalContext.current
Button(
    onClick = {
        val intent = context.packageManager.getLaunchIntentForPackage(
            "com.andrerinas.headunitrevived"
        )
        if (intent != null) {
            context.startActivity(intent)
        }
    }
) {
    Text("Open Headunit")
}
            // The resolved Google Fonts faces (or system default) drive the theme;
            // they swap in reactively when a freshly chosen family finishes downloading.
            val resolvedFonts by fontRepository.resolved.collectAsStateWithLifecycle()
            val fontFamily = remember(resolvedFonts) { buildFontFamily(resolvedFonts.latin, resolvedFonts.cjk) }
            // A forced-portrait choice rotates the (naturally landscape)
            // panel, which recreates the Activity; the first composition
            // after that recreation would briefly apply the AUTO default,
            // request a rotation back, then rotate again when the persisted
            // choice arrives — relaunching the Activity every ~1 s forever
            // (reproduced on the 800x480 head-unit emulator). A null initial
            // value skips the apply until the persisted choice lands; in the
            // meantime the recreated Activity keeps the requestedOrientation
            // its previous instance set, so the orientation never flaps.
            val orientation by remember {
                displayPreferences.settings.map { it.orientation }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = null)
            SystemOrientationEffect(orientation)
            // The dock's nav/status order + hidden sets, sourced from their own
            // DataStore (not DisplaySettings — mirrors DrawerPreferences' separate
            // store) and threaded down like `display` above. Null-initial and gated
            // with `display` below.
            val dockConfig by remember {
                combine(
                    dockPreferences.navOrder,
                    dockPreferences.navHidden,
                    dockPreferences.statusOrder,
                    dockPreferences.statusHidden,
                ) { navOrder, navHidden, statusOrder, statusHidden ->
                    DockConfig(navOrder, navHidden, statusOrder, statusHidden)
                }
            }.collectAsStateWithLifecycle(initialValue = null)
            // Gate the whole dashboard on the first persisted DisplaySettings and
            // DockConfig. On recreation the retained HomeViewModel replays a location
            // immediately, so composing one frame with DisplaySettings.Default would
            // build the map WebView on the OSM backend with a blank token, then re-key
            // off it and rebuild once the real backend/credentials land — and
            // DockConfig() would flash the factory dock order for that frame. Render
            // nothing until both arrive; the splash stays visible over these empty
            // frames via the keep-on-screen condition in onCreate. `orientation`
            // above shares only the null-initial collect — it skips its apply
            // effect, whereas this gate skips composing the tree at all.
            val settings = display ?: return@setContent
            val dock = dockConfig ?: return@setContent
            // Composition passed the gate, so real settings render this frame —
            // let the splash lift. SideEffect so only an applied composition
            // publishes readiness; one-way, never reset.
            SideEffect { settingsReady = true }
            val darkTheme =
                when (settings.themeMode) {
                    ThemeMode.SYSTEM -> isSystemInDarkTheme()
                    ThemeMode.LIGHT -> false
                    ThemeMode.DARK -> true
                }
            SystemWindowEffects(
                fullscreen = settings.fullscreen,
                keepScreenOn = settings.keepScreenOn,
                darkTheme = darkTheme,
            )
            FemtoTheme(
                fontFamily = fontFamily,
                accent = settings.accentColor,
                uiScale = settings.uiScale,
                darkTheme = darkTheme,
                fontBaseSizeSp = settings.fontBaseSizeSp,
                fontWeightStep = settings.fontWeightStep,
                fontLetterSpacingCentiEm = settings.fontLetterSpacingCentiEm,
                motionTier = settings.motionTier,
            ) {
                val sheets = rememberSaveable(saver = LauncherSheetsState.Saver) { LauncherSheetsState() }
                // The modal sheets and the update prompt render in their own windows,
                // which do not inherit the Activity's immersive flags; pass the
                // fullscreen choice so each re-applies it to its window (see
                // ImmersiveSheetEffect). The app launcher is no longer a sheet — it
                // is a maximize panel inside the dashboard (see DashboardOverlays /
                // AppsPanelRoute).
                val fullscreen = settings.fullscreen == FullscreenSetting.ON
                // No keys: the lambdas capture only the state holders above, which
                // live as long as this remember, and this activity's own methods.
                val settingsDestinations =
                    remember {
                        SettingsDestinations(
                            openNotificationAccess = { intents.openNotificationListenerSettings() },
                            openSystemSettings = { intents.openSystemSettings() },
                            openFontPicker = { sheets.fontPickerSlot = it },
                            openOfflineRegions = { sheets.showOfflineRegions = true },
                            openRoutingData = { sheets.showRoutingData = true },
                            openDiagnostics = { sheets.showDiagnostics = true },
                            openLicenses = { sheets.showLicenses = true },
                            openDocument = { intents.openDocument(it) },
                        )
                    }
                HomeRoute(
                    // Built each composition, not remembered (see DashboardSettings).
                    settings =
                        DashboardSettings(
                            is24Hour = resolveIs24Hour(settings.clock),
                            showClockSeconds = settings.showClockSeconds,
                            dockPosition = settings.dockPosition,
                            dockWidth = settings.dockWidth,
                            dock = dock,
                            driverSide = settings.driverSide,
                            speedUnit = settings.speedUnit.resolved(),
                            temperatureUnit = settings.temperatureUnit.resolved(),
                            map = settings.toMapConfig(),
                            panels = settings.toPanelVisibility(),
                            calendarDateOnly = settings.calendarDateOnly,
                            musicShowAlbum = settings.musicShowAlbum,
                            musicShowArt = settings.musicShowArt,
                            glass = settings.toGlassConfig(),
                            fullscreen = fullscreen,
                        ),
                    onEvent = { event ->
                        handleHomeEvent(
                            event = event,
                            display = settings,
                            setShowAssistant = { sheets.showAssistant = it },
                            openSettings = { startUpdate ->
                                sheets.settingsStartsUpdate = startUpdate
                                sheets.showSettings = true
                            },
                            setShowLicenses = { sheets.showLicenses = it },
                        )
                    },
                    // A place another app sent opens the destination panel in the
                    // dashboard; every sheet is a window above it, so all close.
                    onReceivePlace = { sheets.closeAll() },
                    sheetOpen = sheets.anyOpen,
                )
                LauncherSheetHost(
                    state = sheets,
                    destinations = settingsDestinations,
                    intents = intents,
                    fullscreen = fullscreen,
                )
            }
        }
    }

    // Back on screen, by a notification tap, Home or a relaunch Android allowed:
    // the "Updated to …" notification has done its job. onResume, not onCreate,
    // because a return that reuses the running launcher resumes it without
    // creating it; the call is one cancel, so a cold start stays lean.
    override fun onResume() {
        super.onResume()
        dismissUpdateNotification()
    }

    private fun handleHomeEvent(
        event: HomeEvent,
        display: DisplaySettings,
        setShowAssistant: (Boolean) -> Unit,
        openSettings: (startUpdate: Boolean) -> Unit,
        setShowLicenses: (Boolean) -> Unit,
    ) {
        when (event) {
            is HomeEvent.LaunchComponent -> {
                appsRepository.launch(event.component)
            }

            is HomeEvent.LaunchAppCategory -> {
                intents.launchAppCategory(event.intentCategory)
            }

            HomeEvent.LaunchDialer -> {
                intents.launchDialer()
            }

            is HomeEvent.LaunchGeo -> {
                intents.launchGeo(event.latitude, event.longitude)
            }

            is HomeEvent.LaunchDestination -> {
                intents.launchDestination(event.target, event.label)
            }

            HomeEvent.OpenNotificationListenerSettings -> {
                intents.openNotificationListenerSettings()
            }

            // The one way the dashboard opens settings: the dock's Settings
            // button, and the update prompt's "Update" with startUpdate.
            is HomeEvent.OpenInAppSettings -> {
                openSettings(event.startUpdate)
            }

            HomeEvent.OpenLicenses -> {
                setShowLicenses(true)
            }

            HomeEvent.OpenAssistant -> {
                // SYSTEM hands off to the default assistant's overlay; the sheet
                // is the fallback when none resolves (e.g. no assistant installed).
                if (display.assistantLaunch != AssistantLaunchSetting.SYSTEM || !intents.launchSystemAssistant()) {
                    setShowAssistant(true)
                }
            }
        }
    }

    private fun resolveIs24Hour(clock: ClockSetting): Boolean =
        when (clock) {
            ClockSetting.AUTO -> DateFormat.is24HourFormat(this)
            ClockSetting.TWELVE_HOUR -> false
            ClockSetting.TWENTY_FOUR_HOUR -> true
        }
}

// The one log tag of the launcher's Activity code, shared by the helpers split
// out of MainActivity so their lines keep the tag they always had.
internal const val MAIN_ACTIVITY_TAG = "MainActivity"

// Upper bound on how long the splash may wait for the first font resolution
// (see the fontsReady field). Far above a disk resolve, far below a painful
// cold start.
private const val FONT_SPLASH_TIMEOUT_MS = 1_500L
