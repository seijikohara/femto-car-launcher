package io.github.seijikohara.femto

import android.Manifest
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.text.format.DateFormat
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.seijikohara.femto.data.apps.AppsRepository
import io.github.seijikohara.femto.data.common.hasBluetoothConnectPermission
import io.github.seijikohara.femto.data.common.hasPostNotificationsPermission
import io.github.seijikohara.femto.data.common.hasReadCalendarPermission
import io.github.seijikohara.femto.data.common.hasReadPhoneStatePermission
import io.github.seijikohara.femto.data.display.AssistantLaunchSetting
import io.github.seijikohara.femto.data.display.ClockSetting
import io.github.seijikohara.femto.data.display.DisplayPreferences
import io.github.seijikohara.femto.data.display.DisplaySettings
import io.github.seijikohara.femto.data.display.FullscreenSetting
import io.github.seijikohara.femto.data.display.OrientationSetting
import io.github.seijikohara.femto.data.display.ThemeMode
import io.github.seijikohara.femto.data.dock.DockPreferences
import io.github.seijikohara.femto.data.fonts.FontRepository
import io.github.seijikohara.femto.data.fonts.FontSlot
import io.github.seijikohara.femto.data.location.LocationGraph
import io.github.seijikohara.femto.data.location.hasFineLocationPermission
import io.github.seijikohara.femto.data.location.hasLocationPermission
import io.github.seijikohara.femto.data.system.SystemPermissionSignals
import io.github.seijikohara.femto.data.update.dismissUpdateNotification
import io.github.seijikohara.femto.ui.assistant.AssistantSheet
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.ModalSheetHost
import io.github.seijikohara.femto.ui.common.hideSystemBarsTransiently
import io.github.seijikohara.femto.ui.diagnostics.DiagnosticsSheet
import io.github.seijikohara.femto.ui.fontpicker.FontPickerSheet
import io.github.seijikohara.femto.ui.home.DashboardSettings
import io.github.seijikohara.femto.ui.home.HomeEvent
import io.github.seijikohara.femto.ui.home.HomeRoute
import io.github.seijikohara.femto.ui.home.components.DockConfig
import io.github.seijikohara.femto.ui.home.components.MapConfig
import io.github.seijikohara.femto.ui.home.components.PanelVisibility
import io.github.seijikohara.femto.ui.launch.ExternalIntents
import io.github.seijikohara.femto.ui.licenses.LicensesSheet
import io.github.seijikohara.femto.ui.locale.resolved
import io.github.seijikohara.femto.ui.offlinemap.OfflineRegionsSheet
import io.github.seijikohara.femto.ui.routingdata.RoutingDataSheet
import io.github.seijikohara.femto.ui.settings.SettingsDestinations
import io.github.seijikohara.femto.ui.settings.SettingsSheet
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.buildFontFamily
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    private val appsRepository by lazy { AppsRepository(this) }
    private val displayPreferences by lazy { DisplayPreferences(this) }
    private val dockPreferences by lazy { DockPreferences(this) }
    private val fontRepository by lazy { FontRepository.get(this) }
    private val intents by lazy { ExternalIntents(this) }

    // Cache the latest fullscreen choice so [onWindowFocusChanged] can re-hide the
    // system bars when focus returns from another Activity. The Compose
    // LaunchedEffect only fires on a setting change, not on a focus regain, so the
    // bars would otherwise stay visible after returning from an external app.
    private var fullscreenSetting = FullscreenSetting.OFF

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

    // Emit on the process-wide refresh signal so permission-gated flows (e.g.
    // the Bluetooth dock indicator) re-read after a late runtime grant.
    private val permissionsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            SystemPermissionSignals.refreshes.tryEmit(Unit)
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
        requestRuntimePermissions()
        observeBackgroundRanging()
        setContent {
            // User display settings override the locale/system defaults; the theme
            // + font feed FemtoTheme, the units + clock feed the dashboard.
            // Null-initial (like `orientation` below) so the dashboard gate can wait
            // for the first persisted values instead of compositing a default tree.
            val display by displayPreferences.settings.collectAsStateWithLifecycle(
                initialValue = null,
            )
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
            LaunchedEffect(orientation) {
                orientation?.let { applyOrientation(it) }
            }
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
            // Drive the system bars from the persisted fullscreen choice. This
            // fires only on a setting change; onWindowFocusChanged handles the
            // focus-regain case from the cached copy set here.
            LaunchedEffect(settings.fullscreen) {
                fullscreenSetting = settings.fullscreen
                applyFullscreen(settings.fullscreen)
            }
            LaunchedEffect(settings.keepScreenOn) {
                applyKeepScreenOn(settings.keepScreenOn)
            }
            LaunchedEffect(darkTheme) {
                applyBarIconContrast(darkTheme)
            }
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
                // The dashboard stays composed; the assistant and settings are
                // bottom-sheet overlays that slide up over it. The app launcher is a
                // maximize panel inside the dashboard, not a sheet.
                var showAssistant by rememberSaveable { mutableStateOf(false) }
                var showSettings by rememberSaveable { mutableStateOf(false) }
                // Whether the open settings sheet came from the update prompt's
                // "Update": it opens on Updates and starts the one-tap update
                // there. Kept out of the saved state, so a recreated activity
                // reopens the sheet without starting the update a second time.
                var settingsStartsUpdate by remember { mutableStateOf(false) }
                // The modal sheets and the update prompt render in their own windows,
                // which do not inherit the Activity's immersive flags; pass the
                // fullscreen choice so each re-applies it to its window (see
                // ImmersiveSheetEffect). The app launcher is no longer a sheet — it
                // is a maximize panel inside the dashboard (see DashboardOverlays /
                // AppsPanelRoute).
                val fullscreen = settings.fullscreen == FullscreenSetting.ON
                // The font picker opens over settings for one slot at a time; null = closed.
                var fontPickerSlot by rememberSaveable { mutableStateOf<FontSlot?>(null) }
                // The saved map regions open over settings, like the font picker.
                var showOfflineRegions by rememberSaveable { mutableStateOf(false) }
                // The routing data opens over settings, like the saved map regions.
                var showRoutingData by rememberSaveable { mutableStateOf(false) }
                // Diagnostics opens over settings, like the font picker.
                var showDiagnostics by rememberSaveable { mutableStateOf(false) }
                // The open-source licenses sheet opens over settings, like diagnostics.
                var showLicenses by rememberSaveable { mutableStateOf(false) }
                // No keys: the lambdas capture only the state holders above, which
                // live as long as this remember, and this activity's own methods.
                val settingsDestinations =
                    remember {
                        SettingsDestinations(
                            openNotificationAccess = { intents.openNotificationListenerSettings() },
                            openSystemSettings = { intents.openSystemSettings() },
                            openFontPicker = { fontPickerSlot = it },
                            openOfflineRegions = { showOfflineRegions = true },
                            openRoutingData = { showRoutingData = true },
                            openDiagnostics = { showDiagnostics = true },
                            openLicenses = { showLicenses = true },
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
                            map =
                                MapConfig(
                                    style = settings.mapStyle,
                                    schemeLight = settings.mapSchemeLight,
                                    schemeDark = settings.mapSchemeDark,
                                    tiltDeg = settings.mapTiltDeg,
                                    zoom = settings.mapZoom,
                                    northUp = settings.mapNorthUp,
                                    markerPos = settings.mapMarkerPos,
                                    buildings3d = settings.map3dBuildings,
                                    terrain = settings.mapTerrain,
                                    backend = settings.mapBackend,
                                    googleMapsApiKey = settings.googleMapsApiKey,
                                    googleMapsMapId = settings.googleMapsMapId,
                                    googleMapsRendering = settings.googleMapsRendering,
                                    googleMapsMapType = settings.googleMapsMapType,
                                    googleMapsTraffic = settings.googleMapsTraffic,
                                    tileHostOverride = settings.mapTileHost,
                                    customStyleUrl = settings.mapCustomStyleUrl,
                                ),
                            panels =
                                PanelVisibility(
                                    calendar = settings.showCalendar,
                                    weather = settings.showWeather,
                                    music = settings.showMusic,
                                ),
                            calendarDateOnly = settings.calendarDateOnly,
                            musicShowAlbum = settings.musicShowAlbum,
                            musicShowArt = settings.musicShowArt,
                            glass =
                                GlassConfig(
                                    blurRadius = settings.glassBlurRadius.dp,
                                    tintScale = settings.glassTintScale,
                                    showBorder = settings.glassShowBorder,
                                    shadowEnabled = settings.glassShadowEnabled,
                                    shadowIntensity = settings.glassShadowIntensity,
                                    shadowSize = settings.glassShadowSizeDp.dp,
                                ),
                            fullscreen = fullscreen,
                        ),
                    onEvent = { event ->
                        handleHomeEvent(
                            event = event,
                            display = settings,
                            setShowAssistant = { showAssistant = it },
                            openSettings = { startUpdate ->
                                settingsStartsUpdate = startUpdate
                                showSettings = true
                            },
                            setShowLicenses = { showLicenses = it },
                        )
                    },
                    // A place another app sent opens the destination panel in the
                    // dashboard; every sheet is a window above it, so all close.
                    onReceivePlace = {
                        showAssistant = false
                        showSettings = false
                        fontPickerSlot = null
                        showOfflineRegions = false
                        showRoutingData = false
                        showDiagnostics = false
                        showLicenses = false
                    },
                    sheetOpen =
                        showAssistant ||
                            showSettings ||
                            fontPickerSlot != null ||
                            showOfflineRegions ||
                            showRoutingData ||
                            showDiagnostics ||
                            showLicenses,
                )
                // Every sheet is hosted at the platform density so adjusting UI scale
                // or font size cannot rebuild the open sheet's window — see
                // ModalSheetHost.
                ModalSheetHost {
                    if (showAssistant) {
                        AssistantSheet(
                            onLaunchOption = { option ->
                                intents.launchAssistantOption(option)
                                showAssistant = false
                            },
                            onSubmitQuery = { query ->
                                intents.submitVoiceQuery(query)
                                showAssistant = false
                            },
                            onDismiss = { showAssistant = false },
                            fullscreen = fullscreen,
                        )
                    }
                    if (showSettings) {
                        SettingsSheet(
                            destinations = settingsDestinations,
                            onDismiss = { showSettings = false },
                            fullscreen = fullscreen,
                            startUpdate = settingsStartsUpdate,
                        )
                    }
                    fontPickerSlot?.let { slot ->
                        FontPickerSheet(
                            slot = slot,
                            onDismiss = { fontPickerSlot = null },
                            fullscreen = fullscreen,
                        )
                    }
                    if (showOfflineRegions) {
                        OfflineRegionsSheet(
                            onDismiss = { showOfflineRegions = false },
                            fullscreen = fullscreen,
                        )
                    }
                    if (showRoutingData) {
                        RoutingDataSheet(
                            onDismiss = { showRoutingData = false },
                            fullscreen = fullscreen,
                        )
                    }
                    if (showDiagnostics) {
                        DiagnosticsSheet(
                            onDismiss = { showDiagnostics = false },
                            fullscreen = fullscreen,
                        )
                    }
                    if (showLicenses) {
                        LicensesSheet(
                            onDismiss = { showLicenses = false },
                            fullscreen = fullscreen,
                        )
                    }
                }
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

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Returning from another Activity (e.g. an external app) restores the
        // system bars even when fullscreen is on. Re-hide them once focus returns.
        if (hasFocus && fullscreenSetting == FullscreenSetting.ON) {
            applyFullscreen(FullscreenSetting.ON)
        }
    }

    // Hide or show both the status and navigation bars per the fullscreen choice.
    // ON uses the transient-swipe behaviour so the bars reappear on a swipe and
    // auto-hide again, matching an immersive-sticky launcher experience.
    private fun applyFullscreen(setting: FullscreenSetting) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        when (setting) {
            FullscreenSetting.ON -> controller.hideSystemBarsTransiently()
            FullscreenSetting.OFF -> controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Dark or light icons in the status / navigation bars, driven from the theme
    // the app actually composed.
    //
    // enableEdgeToEdge() resolves this once, at Activity creation, from the system
    // configuration — which is wrong twice over. It ignores a user ThemeMode
    // override (forcing DARK on a light system left dark icons on a dark bar), and
    // since uiMode is now handled without a relaunch (see AndroidManifest), a
    // system flip would otherwise leave the icons on the theme they started with.
    private fun applyBarIconContrast(darkTheme: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }

    // Keep the panel lit while the launcher is foreground. Unlike the system bars
    // this survives focus changes, so it needs no onWindowFocusChanged re-apply.
    private fun applyKeepScreenOn(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // SENSOR_* variants (not the plain LANDSCAPE/PORTRAIT) so a forced axis still
    // follows 180-degree flips — some head units are mounted inverted.
    private fun applyOrientation(setting: OrientationSetting) {
        requestedOrientation =
            when (setting) {
                OrientationSetting.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                OrientationSetting.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                OrientationSetting.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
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

    /**
     * Request the runtime permissions the dashboard surfaces depend on. This is
     * the launcher's only location-request path; [permissionsLauncher]'s callback
     * feeds [SystemPermissionSignals.refreshes] so permission-gated flows re-read
     * once a grant lands.
     *
     * Each permission is requested only if not already granted. The minSdk-33 floor
     * makes BLUETOOTH_CONNECT and READ_PHONE_STATE unconditional runtime grants.
     */
    private fun requestRuntimePermissions() {
        val needed =
            buildList {
                // API 31+ ignores a request that contains FINE without COARSE, so the
                // pair must always travel together for the dialog to appear.
                if (!hasFineLocationPermission()) {
                    add(Manifest.permission.ACCESS_FINE_LOCATION)
                    add(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
                if (!hasReadCalendarPermission()) add(Manifest.permission.READ_CALENDAR)
                if (!hasReadPhoneStatePermission()) add(Manifest.permission.READ_PHONE_STATE)
                if (!hasBluetoothConnectPermission()) add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        if (needed.isNotEmpty()) permissionsLauncher.launch(needed.toTypedArray())
    }

    /**
     * Start or stop the background-ranging foreground service to track the
     * persisted opt-in toggle. The collection runs only in the STARTED state, so
     * the service is always *started* from the foreground (Android forbids a
     * background foreground-service start); when the launcher backgrounds the
     * collection pauses without stopping a running service, which is the point —
     * the trip keeps accruing behind a navigation app. Returning to the
     * foreground re-asserts the toggle, restarting tracking after any
     * out-of-process stop.
     */
    private fun observeBackgroundRanging() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                LocationGraph.get(this@MainActivity).backgroundRangingEnabled.collect { enabled ->
                    // A location-typed foreground service throws on Android 14+ if
                    // started without a location grant, so gate on it. The toggle
                    // then takes effect on the next foreground once the user grants
                    // location, rather than crashing the launcher here.
                    if (enabled && hasLocationPermission()) {
                        ensurePostNotificationsPermission()
                        startBackgroundRanging()
                    } else if (!enabled) {
                        TripTrackingService.stop(this@MainActivity)
                    }
                }
            }
        }
    }

    // The platform can still reject a foreground-service start in rare timing
    // windows (e.g. a race with the app leaving the foreground); a failed start
    // must degrade to no background tracking, never crash the launcher.
    private fun startBackgroundRanging() {
        runCatching { TripTrackingService.start(this) }
            .onFailure { Log.w(TAG, "background ranging service start rejected", it) }
    }

    // The foreground service runs without it, but the ongoing trip notification
    // only shows once granted. Request at the opt-in point, never at startup.
    // POST_NOTIFICATIONS is a runtime grant at the minSdk-33 floor, so no
    // SDK_INT guard is needed.
    private fun ensurePostNotificationsPermission() {
        if (!hasPostNotificationsPermission()) {
            permissionsLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }
}

// The one log tag of the launcher's Activity code, shared by the helpers split
// out of MainActivity so their lines keep the tag they always had.
internal const val TAG = "MainActivity"

// Upper bound on how long the splash may wait for the first font resolution
// (see the fontsReady field). Far above a disk resolve, far below a painful
// cold start.
private const val FONT_SPLASH_TIMEOUT_MS = 1_500L
