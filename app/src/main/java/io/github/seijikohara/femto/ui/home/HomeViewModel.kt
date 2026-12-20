package io.github.seijikohara.femto.ui.home

import android.content.Intent
import android.location.Location
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.seijikohara.femto.BuildConfig
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.apps.AppsRepository
import io.github.seijikohara.femto.data.calendar.CalendarPreferences
import io.github.seijikohara.femto.data.calendar.CalendarRepository
import io.github.seijikohara.femto.data.calendar.CalendarSnapshot
import io.github.seijikohara.femto.data.clock.ClockRepository
import io.github.seijikohara.femto.data.common.HttpClients
import io.github.seijikohara.femto.data.common.WhileUiSubscribed
import io.github.seijikohara.femto.data.common.WhileUiSubscribedFresh
import io.github.seijikohara.femto.data.common.catchAsDefault
import io.github.seijikohara.femto.data.common.femtoUserAgent
import io.github.seijikohara.femto.data.display.DisplayPreferences
import io.github.seijikohara.femto.data.display.DisplaySettingsStore
import io.github.seijikohara.femto.data.dock.DockPreferences
import io.github.seijikohara.femto.data.dock.DockSettingsStore
import io.github.seijikohara.femto.data.geocoding.NominatimApi
import io.github.seijikohara.femto.data.geocoding.NominatimReverseGeocoder
import io.github.seijikohara.femto.data.geocoding.PlatformReverseGeocoder
import io.github.seijikohara.femto.data.geocoding.ReverseGeocoder
import io.github.seijikohara.femto.data.geocoding.ReverseGeocoderRepository
import io.github.seijikohara.femto.data.geocoding.ShortAddress
import io.github.seijikohara.femto.data.infopanel.InfoPanelGraph
import io.github.seijikohara.femto.data.infopanel.InfoPanelSnapshot
import io.github.seijikohara.femto.data.location.LocationGraph
import io.github.seijikohara.femto.data.location.TripState
import io.github.seijikohara.femto.data.location.VehicleMotion
import io.github.seijikohara.femto.data.location.arrivedStale
import io.github.seijikohara.femto.data.location.hasLocationPermission
import io.github.seijikohara.femto.data.location.isGpsFix
import io.github.seijikohara.femto.data.location.vehicleMotionFlow
import io.github.seijikohara.femto.data.music.AudioSpectrumRepository
import io.github.seijikohara.femto.data.music.LastPlayedKeeper
import io.github.seijikohara.femto.data.music.MediaResumer
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.music.MusicSessionRepository
import io.github.seijikohara.femto.data.music.PlatformResumePort
import io.github.seijikohara.femto.data.music.ResumeOutcome
import io.github.seijikohara.femto.data.places.ReceivedPlace
import io.github.seijikohara.femto.data.places.ReceivedPlaceInbox
import io.github.seijikohara.femto.data.routing.ActiveRouteStore
import io.github.seijikohara.femto.data.routing.NavigationPreferences
import io.github.seijikohara.femto.data.routing.Rerouter
import io.github.seijikohara.femto.data.routing.RoutePersistence
import io.github.seijikohara.femto.data.routing.routingAvailableFlow
import io.github.seijikohara.femto.data.system.SystemStatus
import io.github.seijikohara.femto.data.system.SystemStatusRepository
import io.github.seijikohara.femto.data.update.UpdateManifest
import io.github.seijikohara.femto.data.update.UpdatePreferences
import io.github.seijikohara.femto.data.update.UpdateRepository
import io.github.seijikohara.femto.data.voice.TurnSpeaker
import io.github.seijikohara.femto.data.weather.MetNorwayApi
import io.github.seijikohara.femto.data.weather.WeatherRepository
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.ui.common.application
import io.github.seijikohara.femto.ui.home.components.AppsBarShortcut
import io.github.seijikohara.femto.ui.locale.resolved
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// The dashboard's log tag, shared by the holders HomeViewModel builds.
internal const val HOME_VIEW_MODEL_TAG = "HomeViewModel"

// The connectivity reading the dashboard assumes before the first one arrives
// (see HomeViewModel.online).
private const val ASSUMED_ONLINE = true

internal class HomeViewModel(
    private val locationFlow: Flow<Location?>,
    private val addressFlow: Flow<ShortAddress?>,
    private val weatherFlow: Flow<WeatherSnapshot?>,
    private val musicStateFlow: Flow<MusicCardState>,
    private val calendarFlow: Flow<CalendarSnapshot?>,
    // The info card's sources (InfoPanelGraph.snapshotFlow), already paced for drawing.
    private val infoPanelFlow: Flow<InfoPanelSnapshot>,
    private val systemStatusFlow: Flow<SystemStatus>,
    private val tripStateFlow: Flow<TripState>,
    // Whether location is granted, read when the location source sends no fix:
    // it tells the map's grant prompt from its wait for a first fix.
    private val locationGranted: () -> Boolean,
    // The stores behind the dashboard's own controls: the map's zoom and north-up, and the dock's layout. Written in
    // viewModelScope, which an activity recreation does not cancel, so a change tapped just before one is kept.
    private val displayStore: DisplaySettingsStore,
    private val dockStore: DockSettingsStore,
    // Whether the default network has validated internet
    // (SystemStatusRepository.onlineFlow); backs [online].
    private val onlineFlow: Flow<Boolean>,
    updatePort: UpdatePort,
    // The boot clock the motion gate judges a fix's age against; tests pin it,
    // because Robolectric's clock starts at zero.
    // The factory relies on this default: production judges fixes against the device's real boot clock.
    private val nowElapsedRealtimeNanos: () -> Long = SystemClock::elapsedRealtimeNanos,
    private val musicPort: MusicPort,
    private val resetTrip: () -> Unit,
    private val routePort: RoutePort,
    // Where the active route's progress is worked out; tests pin it to their
    // scheduler.
    // The factory relies on this default: production follows the route on Dispatchers.Default, off the main thread.
    routeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    // Where a place another app sent waits for the dashboard.
    private val receivedPlaces: ReceivedPlaceInbox,
    turnVoicePort: TurnVoicePort,
) : ViewModel() {
    // The music card's resume of the track that played last (in coreSignals below, and the card's tap).
    private val lastPlayedResume = LastPlayedResume(musicPort.resumeLastPlayed, viewModelScope)

    // The motion verdict as each fix or trip update arrives (vehicleMotionFlow),
    // for the update dot, the update prompt and the route choice card; each
    // reader collects it afresh.
    private val vehicleMotion: Flow<VehicleMotion> =
        vehicleMotionFlow(locationFlow, tripStateFlow, nowElapsedRealtimeNanos)

    // The update dot (in coreSignals below), the update prompt, and the prompt's answer.
    private val updateOffer =
        DashboardUpdateOffer(
            updateStateFlow = updatePort.state,
            updateSettingsFlow = updatePort.settings,
            vehicleMotion = vehicleMotion,
            recordUpdatePrompted = updatePort.record,
            scope = viewModelScope,
        )

    // Kotlin's typed combine overloads cover at most 5 flows. Stage the nine
    // sources through a typed intermediate (CoreSignals) so the compiler enforces
    // arity and per-slot types end-to-end: a future reorder fails to compile
    // instead of silently mismapping a positional values[i] cast.
    //
    // Each source is caught individually: an uncaught exception in any one flow
    // (e.g. a SecurityException when a permission is revoked between check and
    // register) would otherwise cancel the shared combine and crash the HOME
    // process. Catching per source degrades only that card to its initial value;
    // the location and the music, whose initial value is "not known yet", degrade
    // to no fix (a grant prompt only when location is not granted) and to no
    // access instead, since a failed source will not speak later.
    //
    // The fixes reach onGpsFix from this collection, the dashboard's own: the
    // route keeper adds no location request and hears nothing once the
    // dashboard stops collecting.
    private val coreSignals: Flow<CoreSignals> =
        combine(
            locationFlow
                .onEach { fix ->
                    fix
                        ?.takeIf { it.isGpsFix() && !it.arrivedStale(nowElapsedRealtimeNanos()) }
                        ?.let { routePort.onGpsFix(it.time) }
                }.catchAsDefault(HOME_VIEW_MODEL_TAG, "location", null)
                .map { it.toLocationReading(locationGranted) },
            addressFlow.catchAsDefault(HOME_VIEW_MODEL_TAG, "address", HomeUiState.Initial.address),
            weatherFlow.catchAsDefault(HOME_VIEW_MODEL_TAG, "weather", HomeUiState.Initial.weather),
            // The card's last played track shows its attempt as resuming.
            musicStateFlow
                .catchAsDefault(HOME_VIEW_MODEL_TAG, "music", MusicCardState.NeedsPermission)
                .let(lastPlayedResume::overlay),
            updateOffer.badge,
        ) { locationReading, address, weather, music, badge ->
            CoreSignals(locationReading, address, weather, music, badge)
        }

    // The active route followed along each fix, the choice card's auto-close, and what shapes the route.
    private val routeFollow =
        DashboardRouteFollow(
            locationFlow = locationFlow,
            tripStateFlow = tripStateFlow,
            activeRouteFlow = routePort.active,
            routingAvailable = routePort.available,
            onLeftRoute = routePort.onLeftRoute,
            onBackOnRoute = routePort.onBackOnRoute,
            closeRouteChoice = routePort.closeChoice,
            routeDispatcher = routeDispatcher,
            navigationSettingsFlow = routePort.navigationSettings,
            voiceUnavailableFlow = routePort.voiceUnavailable,
            speedUnitFlow = turnVoicePort.speedUnit,
            vehicleMotion = vehicleMotion,
        )

    // Voice rides on the one collection of the route follow below, the one uiState makes: a second collection of
    // activeRoute would run the follow twice and report every off-route event twice.
    private val turnVoice = TurnVoice(turnVoicePort.open, turnVoicePort.speak, turnVoicePort.close, turnVoicePort.text)

    val uiState: StateFlow<HomeUiState> =
        combine(
            coreSignals,
            // Paired, as the typed combine takes at most five flows.
            combine(
                calendarFlow.catchAsDefault(HOME_VIEW_MODEL_TAG, "calendar", HomeUiState.Initial.calendar),
                infoPanelFlow.catchAsDefault(HOME_VIEW_MODEL_TAG, "info panel", HomeUiState.Initial.info),
                ::Pair,
            ),
            systemStatusFlow.catchAsDefault(HOME_VIEW_MODEL_TAG, "system status", HomeUiState.Initial.systemStatus),
            tripStateFlow.catchAsDefault(HOME_VIEW_MODEL_TAG, "trip state", HomeUiState.Initial.tripState),
            routeFollow.frames
                .map { (route, offered, input, unit) ->
                    val shown = route?.withSettings(input)
                    turnVoice.step(route, shown?.turnCard, input, unit)
                    shown to offered
                }
                // The dashboard leaving ends the collection, and the engine goes with it.
                .onCompletion { turnVoice.close() },
        ) { core, (calendar, info), systemStatus, tripState, (route, offered) ->
            HomeUiState(
                locationReading = core.locationReading,
                address = core.address,
                weather = core.weather,
                musicState = core.music,
                calendar = calendar,
                systemStatus = systemStatus,
                tripState = tripState,
                updateBadge = core.updateBadge,
                activeRoute = route,
                routingAvailable = offered,
                info = info,
            )
        }.stateIn(viewModelScope, WhileUiSubscribed, HomeUiState.Initial)

    /**
     * Whether the default network has validated internet, for the live map's
     * offline->online reload (WebMapView). Its own state, apart from [uiState]:
     * the combine emits only once every source has, so after a return the
     * reading would reach the map only when the slowest source spoke again,
     * seconds after the page the return reload built, which a late
     * offline->online edge then reloads a second time. Starts online, so a
     * dashboard that has not heard yet never shows the map a false
     * offline->online edge.
     */
    val online: StateFlow<Boolean> =
        onlineFlow
            .catchAsDefault(HOME_VIEW_MODEL_TAG, "connectivity", ASSUMED_ONLINE)
            .stateIn(viewModelScope, WhileUiSubscribed, ASSUMED_ONLINE)

    /**
     * The build the dashboard's update prompt asks about, or null: an offer
     * waiting for its first step (to download, or to install the verified
     * file), once a live GPS fix has shown the vehicle parked for
     * [UPDATE_PROMPT_PARKED_DWELL_MS] without a break (fail-closed; see
     * VehicleMotion), that the prompt has not asked about, the Updates
     * section has not shown (promptedFor, or an answer earlier in this
     * process), and the user has not skipped (skipped). A verdict that
     * leaves PARKED closes it at once, unrecorded, to ask again after the
     * next full dwell.
     *
     * Its own state, apart from [uiState], and shared with
     * [WhileUiSubscribedFresh]: a dashboard that comes back, even a second
     * later, starts from no prompt and judges the motion afresh, so leaving
     * the dashboard, or a rotation, starts the dwell over. Held in [uiState],
     * the prompt it left would show again until every dashboard source had
     * spoken, even while the vehicle moves.
     */
    val updatePrompt: StateFlow<UpdateManifest?> =
        updateOffer.prompt
            .stateIn(viewModelScope, WhileUiSubscribedFresh, null)

    // Spectrum levels for the music card's spectrum background, or null while
    // the visualization is off / unavailable. Kept OUT of HomeUiState: the
    // capture ticks at ~20 Hz and routing it through uiState would recompose
    // the whole dashboard per tick; as a separate stream only the spectrum
    // canvas observes it (side-channel precedent: events below). "Is playing"
    // derives from the shared uiState rather than a second collector on the
    // cold MusicSessionRepository flow, which would double-register its
    // MediaSessionManager listeners.
    val audioSpectrum: StateFlow<FloatArray?> =
        musicPort
            .spectrumBandsFor(
                combine(musicPort.spectrumEnabled, uiState) { enabled, state ->
                    enabled && (state.musicState as? MusicCardState.Playing)?.nowPlaying?.isPlaying == true
                }.distinctUntilChanged(),
            ).stateIn(viewModelScope, WhileUiSubscribed, null)

    /**
     * A place another app sent (the share sheet or a `geo:` link), waiting for
     * the destination panel, or null. A state rather than an [events] entry:
     * on a cold start through a share the place arrives before the dashboard
     * is composed, and an event with no collector would be lost. The panel
     * reports the place taken ([HomeAction.ReceivedPlaceHandled]), which
     * empties the inbox, so a recreated dashboard opens nothing again.
     */
    val receivedPlace: StateFlow<ReceivedPlace?> = receivedPlaces.pending

    // extraBufferCapacity = 1 lets a single tryEmit succeed without a live collector,
    // matching the semantics of a one-shot navigation request that is dropped if the
    // host is already detached (e.g. during configuration change).
    private val mutableEvents = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<HomeEvent> = mutableEvents.asSharedFlow()

    fun onAction(action: HomeAction) {
        when (action) {
            HomeAction.OpenAppDrawer -> {
                // Opens the apps maximize panel, handled at the dashboard overlay
                // layer (DashboardScaffold intercepts this action before it reaches
                // here). Kept in the sealed action so the dock's APPS nav spec can
                // dispatch it; a no-op if it ever reaches the ViewModel.
            }

            HomeAction.OpenMaps -> {
                // Carry the latest fix so the maps app opens at the user's
                // position; fall back to the category launcher (maps home) when
                // no location has arrived yet.
                mutableEvents.tryEmit(
                    uiState.value.location
                        ?.let { HomeEvent.LaunchGeo(it.latitude, it.longitude) }
                        ?: HomeEvent.LaunchAppCategory(Intent.CATEGORY_APP_MAPS),
                )
            }

            HomeAction.OpenDestinations -> {
                // Opens the destination panel at the dashboard overlay layer
                // (DashboardScaffold intercepts it, like OpenAppDrawer); a no-op
                // if it ever reaches the ViewModel.
            }

            is HomeAction.Navigate -> {
                mutableEvents.tryEmit(HomeEvent.LaunchDestination(action.target, action.label))
            }

            is HomeAction.ReceivedPlaceHandled -> {
                receivedPlaces.handled(action.place)
            }

            is HomeAction.Shortcut -> {
                mutableEvents.tryEmit(
                    when (action.target) {
                        AppsBarShortcut.Phone -> HomeEvent.LaunchDialer
                        AppsBarShortcut.Music -> HomeEvent.LaunchAppCategory(Intent.CATEGORY_APP_MUSIC)
                    },
                )
            }

            HomeAction.ConnectMusicPlayer -> {
                mutableEvents.tryEmit(HomeEvent.OpenNotificationListenerSettings)
            }

            is HomeAction.LaunchMusicSource -> {
                // Resolve to the source app's launcher activity and reuse the app
                // grid's launch path. A package with no launchable activity (a
                // background-only media service) resolves to null and no-ops —
                // logged so the deliberate dead tap stays diagnosable in the field.
                musicPort
                    .resolveSource(action.packageName)
                    ?.let { mutableEvents.tryEmit(HomeEvent.LaunchComponent(it)) }
                    ?: Log.d(HOME_VIEW_MODEL_TAG, "no launcher activity for ${action.packageName}; ignoring tap")
            }

            is HomeAction.Music -> {
                musicPort.send(action.command)
            }

            HomeAction.PlayDefaultMusic -> {
                // Best-effort resume first, then unconditionally launch the
                // default music app: there is no callback confirming whether the
                // media key actually resumed a session, so the launch fallback
                // always fires too, guaranteeing the tap visibly responds.
                musicPort.resumeLastSession()
                mutableEvents.tryEmit(HomeEvent.LaunchAppCategory(Intent.CATEGORY_APP_MUSIC))
            }

            is HomeAction.ResumeLastPlayed -> {
                lastPlayedResume.start(action.packageName, uiState.value.musicState)
            }

            HomeAction.OpenBrowser -> {
                mutableEvents.tryEmit(HomeEvent.LaunchAppCategory(Intent.CATEGORY_APP_BROWSER))
            }

            HomeAction.OpenCalendar -> {
                mutableEvents.tryEmit(HomeEvent.LaunchAppCategory(Intent.CATEGORY_APP_CALENDAR))
            }

            HomeAction.OpenWeather -> {
                // CATEGORY_APP_WEATHER ships exactly at the minSdk (API 33).
                // Devices without a weather app declaring the category no-op
                // gracefully via the host's ExternalIntents#tryStart.
                mutableEvents.tryEmit(HomeEvent.LaunchAppCategory(Intent.CATEGORY_APP_WEATHER))
            }

            is HomeAction.AdjustMapZoom -> {
                // Atomic in the store: rapid taps must not recompute from the
                // composition's display snapshot and lose steps.
                viewModelScope.launch { displayStore.adjustMapZoom(action.delta) }
            }

            HomeAction.ToggleMapNorthUp -> {
                viewModelScope.launch { displayStore.toggleMapNorthUp() }
            }

            HomeAction.OpenSettings -> {
                mutableEvents.tryEmit(HomeEvent.OpenInAppSettings())
            }

            is HomeAction.UpdateLater -> {
                updateOffer.answer(action.versionCode)
            }

            is HomeAction.UpdateNow -> {
                updateOffer.answer(action.versionCode)
                mutableEvents.tryEmit(HomeEvent.OpenInAppSettings(startUpdate = true))
            }

            HomeAction.OpenLicenses -> {
                mutableEvents.tryEmit(HomeEvent.OpenLicenses)
            }

            HomeAction.OpenAssistant -> {
                mutableEvents.tryEmit(HomeEvent.OpenAssistant)
            }

            HomeAction.ResetTrip -> {
                resetTrip()
            }

            HomeAction.ClearRoute -> {
                routePort.clear()
            }

            // The opposite of what the card shows now, and nothing where it shows no control.
            HomeAction.ToggleSpokenPrompts -> {
                uiState.value.activeRoute
                    ?.turnCard
                    ?.spoken
                    ?.let { shown -> viewModelScope.launch { routePort.setSpokenPrompts(!shown) } }
            }

            // The card on screen names its session, so a tap that lands after a
            // new route has started changes nothing of it.
            is HomeAction.SelectRouteCandidate -> {
                uiState.value.activeRoute
                    ?.choice
                    ?.let { routePort.select(it.session, action.index) }
            }

            HomeAction.CloseRouteChoice -> {
                uiState.value.activeRoute
                    ?.choice
                    ?.let { routePort.closeChoice(it.session) }
            }

            is HomeAction.SetDockNavOrder -> {
                viewModelScope.launch { dockStore.setNavOrder(action.order) }
            }

            is HomeAction.HideDockNav -> {
                viewModelScope.launch { dockStore.toggleNavHidden(action.id) }
            }

            is HomeAction.MoveDockStatus -> {
                viewModelScope.launch { dockStore.moveStatus(action.id, action.direction) }
            }

            is HomeAction.HideDockStatus -> {
                viewModelScope.launch { dockStore.toggleStatusHidden(action.id) }
            }

            HomeAction.ResetDock -> {
                viewModelScope.launch { dockStore.resetToDefaults() }
            }
        }
    }
}

// File-private holder that groups the first five slots (four sources and the
// update badge) so the two-stage combine stays within Kotlin's typed
// (max-arity-5) combine overloads.
private data class CoreSignals(
    val locationReading: LocationReading,
    val address: ShortAddress?,
    val weather: WeatherSnapshot?,
    val music: MusicCardState,
    val updateBadge: Boolean,
)

internal val HomeViewModelFactory: ViewModelProvider.Factory =
    viewModelFactory {
        initializer {
            val application = application()
            // The location pipeline (GPS registration + trip accumulators) is an
            // app-scoped singleton so the dashboard and the background-ranging
            // foreground service share one registration and one running total.
            val locationGraph = LocationGraph.get(application)
            val locationFlow = locationGraph.locationFlow()
            val clock = ClockRepository(application)
            val clockFlow = clock.tickFlow()
            // Share one OkHttpClient across the weather and geocoding APIs so the
            // connection pool and dispatcher are reused instead of duplicated. The
            // disk cache turns on standard HTTP caching for both: api.met.no's terms
            // require honouring Expires and revalidating with If-Modified-Since, and
            // OkHttp enforces exactly that against the cache — including across
            // process restarts, so a boot-time relaunch reuses a still-fresh entry
            // instead of re-fetching.
            val httpClient = HttpClients.cached(application)
            // Default to the on-device platform geocoder: free, no ToS surface, and
            // degrades gracefully where no backend exists. A self-hosted
            // Nominatim-compatible host is opt-in via GEOCODER_BASE_URL (empty by
            // default — the public Nominatim endpoint is not ToS-compliant to ship).
            val reverseGeocoder: ReverseGeocoder =
                BuildConfig.GEOCODER_BASE_URL
                    .takeIf { it.isNotBlank() }
                    ?.let { baseUrl ->
                        NominatimReverseGeocoder(
                            NominatimApi(
                                client = httpClient,
                                baseUrl = baseUrl,
                                userAgent = femtoUserAgent,
                                // languageProvider defaults to the device locale, read per request.
                                apiKey = BuildConfig.GEOCODER_API_KEY.takeIf { it.isNotBlank() },
                            ),
                        )
                    } ?: PlatformReverseGeocoder(application)
            val geocoder = ReverseGeocoderRepository(locationFlow, reverseGeocoder)
            val weatherApi =
                MetNorwayApi(
                    client = httpClient,
                    baseUrl = BuildConfig.WEATHER_BASE_URL,
                    userAgent = femtoUserAgent,
                )
            val weather = WeatherRepository(weatherApi, locationFlow, clockFlow)
            // One keeper for the card's memory and the resume chain, so an app the
            // chain finds gone is forgotten in the store the card reads.
            val lastPlayed = LastPlayedKeeper.of(application)
            val music = MusicSessionRepository(application, lastPlayed)
            val resumer = MediaResumer(port = PlatformResumePort(application), forget = lastPlayed::forget)
            val audioSpectrum = AudioSpectrumRepository(application)
            val calendarPreferences = CalendarPreferences(application)
            val calendar = CalendarRepository(application, clockFlow, calendarPreferences.hiddenCalendarIds)
            val systemStatus = SystemStatusRepository(application, locationFlow)
            val apps = AppsRepository(application)
            val displayPreferences = DisplayPreferences(application)
            val updatePreferences = UpdatePreferences(application)
            val routingEnabled = application.resources.getBoolean(R.bool.routing_enabled)
            // Started here, beside the rerouter's wiring, once per process: the
            // route the last process left on the map comes back, or its files go,
            // off the main thread while the dashboard opens. A build without
            // routing only deletes what an earlier build left.
            val routeKeeper = RoutePersistence.get(application).apply { start(enabled = routingEnabled) }
            val navigationPreferences = NavigationPreferences(application)
            val navigationSettings = navigationPreferences.settings
            HomeViewModel(
                locationFlow = locationFlow,
                addressFlow = geocoder.addressFlow(),
                weatherFlow = weather.snapshotFlow(),
                musicStateFlow = music.stateFlow(),
                calendarFlow = calendar.snapshotFlow(),
                infoPanelFlow = InfoPanelGraph.get(application).snapshotFlow(),
                systemStatusFlow = systemStatus.statusFlow(),
                tripStateFlow = locationGraph.tripState,
                locationGranted = application::hasLocationPermission,
                displayStore = displayPreferences,
                dockStore = DockPreferences(application),
                onlineFlow = systemStatus.onlineFlow(),
                updatePort =
                    UpdatePort(
                        // The first collection here is what starts the updater and its daily
                        // check: the dashboard subscribes once onCreate has returned, and
                        // observe() resolves the updater off the main thread, so neither the
                        // cold start nor the first frame waits for it.
                        state = UpdateRepository.observe(application) { it.state },
                        settings = updatePreferences.settings,
                        record = updatePreferences::recordPrompted,
                    ),
                musicPort =
                    MusicPort(
                        send = music::send,
                        resumeLastSession = music::dispatchPlayMediaKey,
                        resumeLastPlayed = { packageName -> resumer.resume(packageName) is ResumeOutcome.Started },
                        resolveSource = apps::launcherComponentFor,
                        spectrumEnabled =
                            displayPreferences.settings
                                .map { it.musicSpectrum }
                                .distinctUntilChanged(),
                        spectrumBandsFor = audioSpectrum::bandsFlow,
                    ),
                resetTrip = locationGraph::resetTrip,
                routePort =
                    RoutePort(
                        active = ActiveRouteStore.shared.active,
                        available =
                            routingAvailableFlow(
                                enabled = routingEnabled,
                                settings = displayPreferences.settings,
                            ),
                        clear = ActiveRouteStore.shared::clear,
                        // Resolved at the first report, which only an active route can make,
                        // so a build without routing never creates the rerouter or the
                        // routing stack behind it.
                        onLeftRoute = { session, fix -> Rerouter.get(application).onLeftRoute(session, fix) },
                        onBackOnRoute = { session -> Rerouter.get(application).onBackOnRoute(session) },
                        select = { session, index -> ActiveRouteStore.shared.select(session, index) },
                        closeChoice = { session -> ActiveRouteStore.shared.closeChoice(session) },
                        onGpsFix = routeKeeper::onGpsFix,
                        navigationSettings = navigationSettings,
                        setSpokenPrompts = navigationPreferences::setSpokenPrompts,
                        // Only in a build with routing, so any other never creates the speaker.
                        voiceUnavailable =
                            if (routingEnabled) {
                                TurnSpeaker.get(application).cannotSpeak
                            } else {
                                flowOf(false)
                            },
                    ),
                receivedPlaces = ReceivedPlaceInbox.shared,
                turnVoicePort =
                    TurnVoicePort(
                        text = { prompt, unit -> prompt.text(application.resources, unit) },
                        // Resolved at the first call, which only a followed route with voice on can make, so a build
                        // without routing never creates the speaker.
                        open = { TurnSpeaker.get(application).open() },
                        speak = { text, label -> TurnSpeaker.get(application).say(text, label) },
                        close = { TurnSpeaker.get(application).close() },
                        speedUnit = displayPreferences.settings.map { it.speedUnit.resolved() }.distinctUntilChanged(),
                    ),
            )
        }
    }
