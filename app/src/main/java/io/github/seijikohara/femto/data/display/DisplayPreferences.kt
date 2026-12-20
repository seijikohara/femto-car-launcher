package io.github.seijikohara.femto.data.display

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.seijikohara.femto.data.common.catchIoAsDefaults
import io.github.seijikohara.femto.data.common.editOrLog
import io.github.seijikohara.femto.data.common.resetOnCorruption
import io.github.seijikohara.femto.data.common.toEnumOr
import io.github.seijikohara.femto.data.fonts.FontPreferences
import io.github.seijikohara.femto.data.map.offline.OfflineStorageLimit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val TAG = "DisplayPreferences"

// Internal (not private): DisplayPreferencesTest reads the raw persisted key
// set off this same DataStore instance to validate ALL_KEYS against reality,
// rather than against another hand-typed set.
internal val Context.displayDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "display_preferences",
    corruptionHandler = resetOnCorruption(TAG),
    produceMigrations = { listOf(RetiredMapboxKeysMigration) },
)

/**
 * Read/write surface for [DisplaySettings]. [DisplayPreferences] is the
 * DataStore-backed production implementation; tests substitute an in-memory fake
 * so the view-model can be exercised without real DataStore IO.
 */
internal interface DisplaySettingsStore {
    val settings: Flow<DisplaySettings>

    suspend fun setThemeMode(value: ThemeMode)

    suspend fun setAccentColor(value: AccentColor)

    suspend fun setUiScale(value: UiScale)

    suspend fun setSpeedUnit(value: SpeedUnitSetting)

    suspend fun setTemperatureUnit(value: TemperatureUnitSetting)

    suspend fun setClock(value: ClockSetting)

    suspend fun setShowClockSeconds(value: Boolean)

    suspend fun setFullscreen(value: FullscreenSetting)

    suspend fun setDockPosition(value: DockPosition)

    suspend fun setDockWidth(value: DockWidth)

    suspend fun setDriverSide(value: DriverSide)

    suspend fun setMotionTier(value: MotionTier)

    suspend fun setOrientation(value: OrientationSetting)

    suspend fun setKeepScreenOn(value: Boolean)

    suspend fun setAssistantLaunch(value: AssistantLaunchSetting)

    suspend fun setMapStyle(value: MapStyleSetting)

    suspend fun setMapSchemeLight(value: MapColorScheme)

    suspend fun setMapSchemeDark(value: MapColorScheme)

    suspend fun setMapTilt(value: Int)

    suspend fun setMapZoom(value: Int)

    /**
     * Step the persisted map zoom by [delta], clamped to
     * [MIN_MAP_ZOOM]..[MAX_MAP_ZOOM] — the same bounds the settings slider
     * uses, so the on-map buttons and the slider stay in lock-step. Atomic
     * read-modify-write: rapid taps must not recompute from a stale UI
     * snapshot and lose steps.
     */
    suspend fun adjustMapZoom(delta: Int)

    suspend fun setMapNorthUp(value: Boolean)

    /** Flip north-up ⇄ heading-up atomically (the on-map compass tap). */
    suspend fun toggleMapNorthUp()

    suspend fun setMapMarkerPos(value: Int)

    suspend fun setMap3dBuildings(value: Boolean)

    suspend fun setMapTerrain(value: Boolean)

    suspend fun setGlassBlurRadius(value: Int)

    suspend fun setGlassTintScale(value: Int)

    suspend fun setGlassShowBorder(value: Boolean)

    suspend fun setGlassShadowEnabled(value: Boolean)

    suspend fun setGlassShadowIntensity(value: Int)

    suspend fun setGlassShadowSizeDp(value: Int)

    suspend fun setFontBaseSizeSp(value: Int)

    suspend fun setFontWeightStep(value: Int)

    suspend fun setFontLetterSpacingCentiEm(value: Int)

    suspend fun setShowCalendar(value: Boolean)

    suspend fun setShowWeather(value: Boolean)

    suspend fun setShowMusic(value: Boolean)

    suspend fun setShowInfo(value: Boolean)

    suspend fun setInfoSlot(value: InfoCardSlot)

    suspend fun setCalendarDateOnly(value: Boolean)

    suspend fun setMusicSpectrum(value: Boolean)

    suspend fun setMusicShowAlbum(value: Boolean)

    suspend fun setMusicShowArt(value: Boolean)

    suspend fun setMapBackend(value: MapBackend)

    suspend fun setGoogleMapsApiKey(value: String)

    suspend fun setGoogleMapsMapId(value: String)

    suspend fun setGoogleMapsRendering(value: GoogleMapsRendering)

    suspend fun setGoogleMapsMapType(value: GoogleMapType)

    suspend fun setGoogleMapsTraffic(value: Boolean)

    suspend fun setMapTileHost(value: String)

    suspend fun setMapCustomStyleUrl(value: String)

    suspend fun setOfflineStorageLimit(limit: OfflineStorageLimit)

    /**
     * Remove exactly [keys] so their read falls back to [DisplaySettings.Default]
     * for those fields only, leaving every other persisted field untouched.
     * Every settings reset drives this once, with the union of the reset
     * sections' [SettingsSectionId.displayKeys] less
     * [SettingsSectionId.ENTERED_VALUE_KEYS], plus
     * [SettingsSectionId.ENTERED_VALUE_RESET_KEYS] when the reset asks to delete
     * the entered values.
     */
    suspend fun resetKeys(keys: Set<Preferences.Key<*>>)
}

/**
 * DataStore-backed accessor for [DisplaySettings].
 *
 * Each enum is stored by name and decoded defensively (an unknown / renamed
 * value falls back to the auto default) so a downgrade or a renamed entry never
 * crashes the read path. Modelled on [FontPreferences].
 */
internal class DisplayPreferences(
    private val context: Context,
) : DisplaySettingsStore {
    override val settings: Flow<DisplaySettings> =
        context.displayDataStore.data
            .catchIoAsDefaults(TAG)
            .map { prefs ->
                val d = DisplaySettings.Default
                DisplaySettings(
                    themeMode = prefs[THEME_KEY].toEnumOr(d.themeMode),
                    accentColor = prefs[ACCENT_KEY].toEnumOr(d.accentColor),
                    uiScale = prefs[UI_SCALE_KEY].toEnumOr(d.uiScale),
                    speedUnit = prefs[SPEED_KEY].toEnumOr(d.speedUnit),
                    temperatureUnit = prefs[TEMPERATURE_KEY].toEnumOr(d.temperatureUnit),
                    clock = prefs[CLOCK_KEY].toEnumOr(d.clock),
                    showClockSeconds = prefs[SHOW_CLOCK_SECONDS_KEY] ?: d.showClockSeconds,
                    fullscreen = prefs[FULLSCREEN_KEY].toEnumOr(d.fullscreen),
                    dockPosition = prefs[DOCK_POSITION_KEY].toEnumOr(d.dockPosition),
                    dockWidth = prefs[DOCK_WIDTH_KEY].toEnumOr(d.dockWidth),
                    driverSide = prefs[DRIVER_SIDE_KEY].toEnumOr(d.driverSide),
                    motionTier = prefs[MOTION_TIER_KEY].toEnumOr(d.motionTier),
                    orientation = prefs[ORIENTATION_KEY].toEnumOr(d.orientation),
                    keepScreenOn = prefs[KEEP_SCREEN_ON_KEY] ?: d.keepScreenOn,
                    assistantLaunch = prefs[ASSISTANT_LAUNCH_KEY].toEnumOr(d.assistantLaunch),
                    mapStyle = prefs[MAP_STYLE_KEY].toEnumOr(d.mapStyle),
                    mapSchemeLight = prefs[MAP_SCHEME_LIGHT_KEY].toEnumOr(d.mapSchemeLight),
                    mapSchemeDark = prefs[MAP_SCHEME_DARK_KEY].toEnumOr(d.mapSchemeDark),
                    mapTiltDeg = prefs[MAP_TILT_KEY] ?: d.mapTiltDeg,
                    mapZoom = prefs[MAP_ZOOM_KEY] ?: d.mapZoom,
                    mapNorthUp = prefs[MAP_NORTH_UP_KEY] ?: d.mapNorthUp,
                    mapMarkerPos = prefs[MAP_MARKER_POS_KEY] ?: d.mapMarkerPos,
                    map3dBuildings = prefs[MAP_3D_BUILDINGS_KEY] ?: d.map3dBuildings,
                    mapTerrain = prefs[MAP_TERRAIN_KEY] ?: d.mapTerrain,
                    glassBlurRadius = prefs[GLASS_BLUR_KEY] ?: d.glassBlurRadius,
                    glassTintScale = prefs[GLASS_TINT_KEY] ?: d.glassTintScale,
                    glassShowBorder = prefs[GLASS_SHOW_BORDER_KEY] ?: d.glassShowBorder,
                    glassShadowEnabled = prefs[GLASS_SHADOW_ENABLED_KEY] ?: d.glassShadowEnabled,
                    glassShadowIntensity = prefs[GLASS_SHADOW_INTENSITY_KEY] ?: d.glassShadowIntensity,
                    glassShadowSizeDp = prefs[GLASS_SHADOW_SIZE_KEY] ?: d.glassShadowSizeDp,
                    fontBaseSizeSp = prefs[FONT_BASE_SIZE_KEY] ?: d.fontBaseSizeSp,
                    fontWeightStep = prefs[FONT_WEIGHT_STEP_KEY] ?: d.fontWeightStep,
                    fontLetterSpacingCentiEm = prefs[FONT_LETTER_SPACING_KEY] ?: d.fontLetterSpacingCentiEm,
                    showCalendar = prefs[SHOW_CALENDAR_KEY] ?: d.showCalendar,
                    showWeather = prefs[SHOW_WEATHER_KEY] ?: d.showWeather,
                    showMusic = prefs[SHOW_MUSIC_KEY] ?: d.showMusic,
                    showInfo = prefs[SHOW_INFO_KEY] ?: d.showInfo,
                    infoSlot = prefs[INFO_SLOT_KEY].toEnumOr(d.infoSlot),
                    calendarDateOnly = prefs[CALENDAR_DATE_ONLY_KEY] ?: d.calendarDateOnly,
                    musicSpectrum = prefs[MUSIC_SPECTRUM_KEY] ?: d.musicSpectrum,
                    musicShowAlbum = prefs[MUSIC_SHOW_ALBUM_KEY] ?: d.musicShowAlbum,
                    musicShowArt = prefs[MUSIC_SHOW_ART_KEY] ?: d.musicShowArt,
                    mapBackend = prefs[MAP_BACKEND_KEY].toEnumOr(d.mapBackend),
                    googleMapsApiKey = prefs[GOOGLE_MAPS_API_KEY_KEY] ?: d.googleMapsApiKey,
                    googleMapsMapId = prefs[GOOGLE_MAPS_MAP_ID_KEY] ?: d.googleMapsMapId,
                    googleMapsRendering = prefs[GOOGLE_MAPS_RENDERING_KEY].toEnumOr(d.googleMapsRendering),
                    googleMapsMapType = prefs[GOOGLE_MAPS_MAP_TYPE_KEY].toEnumOr(d.googleMapsMapType),
                    googleMapsTraffic = prefs[GOOGLE_MAPS_TRAFFIC_KEY] ?: d.googleMapsTraffic,
                    mapTileHost = prefs[MAP_TILE_HOST_KEY] ?: d.mapTileHost,
                    mapCustomStyleUrl = prefs[MAP_CUSTOM_STYLE_URL_KEY] ?: d.mapCustomStyleUrl,
                    offlineStorageLimit = prefs[OFFLINE_STORAGE_LIMIT_KEY].toEnumOr(d.offlineStorageLimit),
                )
            }

    override suspend fun setThemeMode(value: ThemeMode) {
        context.displayDataStore.editOrLog(TAG) { it[THEME_KEY] = value.name }
    }

    override suspend fun setAccentColor(value: AccentColor) {
        context.displayDataStore.editOrLog(TAG) { it[ACCENT_KEY] = value.name }
    }

    override suspend fun setSpeedUnit(value: SpeedUnitSetting) {
        context.displayDataStore.editOrLog(TAG) { it[SPEED_KEY] = value.name }
    }

    override suspend fun setTemperatureUnit(value: TemperatureUnitSetting) {
        context.displayDataStore.editOrLog(TAG) { it[TEMPERATURE_KEY] = value.name }
    }

    override suspend fun setClock(value: ClockSetting) {
        context.displayDataStore.editOrLog(TAG) { it[CLOCK_KEY] = value.name }
    }

    override suspend fun setShowClockSeconds(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[SHOW_CLOCK_SECONDS_KEY] = value }
    }

    override suspend fun setFullscreen(value: FullscreenSetting) {
        context.displayDataStore.editOrLog(TAG) { it[FULLSCREEN_KEY] = value.name }
    }

    override suspend fun setDockPosition(value: DockPosition) {
        context.displayDataStore.editOrLog(TAG) { it[DOCK_POSITION_KEY] = value.name }
    }

    override suspend fun setDockWidth(value: DockWidth) {
        context.displayDataStore.editOrLog(TAG) { it[DOCK_WIDTH_KEY] = value.name }
    }

    override suspend fun setDriverSide(value: DriverSide) {
        context.displayDataStore.editOrLog(TAG) { it[DRIVER_SIDE_KEY] = value.name }
    }

    override suspend fun setMotionTier(value: MotionTier) {
        context.displayDataStore.editOrLog(TAG) { it[MOTION_TIER_KEY] = value.name }
    }

    override suspend fun setOrientation(value: OrientationSetting) {
        context.displayDataStore.editOrLog(TAG) { it[ORIENTATION_KEY] = value.name }
    }

    override suspend fun setUiScale(value: UiScale) {
        context.displayDataStore.editOrLog(TAG) { it[UI_SCALE_KEY] = value.name }
    }

    override suspend fun setKeepScreenOn(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[KEEP_SCREEN_ON_KEY] = value }
    }

    override suspend fun setAssistantLaunch(value: AssistantLaunchSetting) {
        context.displayDataStore.editOrLog(TAG) { it[ASSISTANT_LAUNCH_KEY] = value.name }
    }

    override suspend fun setMapStyle(value: MapStyleSetting) {
        context.displayDataStore.editOrLog(TAG) { it[MAP_STYLE_KEY] = value.name }
    }

    override suspend fun setMapSchemeLight(value: MapColorScheme) {
        context.displayDataStore.editOrLog(TAG) { it[MAP_SCHEME_LIGHT_KEY] = value.name }
    }

    override suspend fun setMapSchemeDark(value: MapColorScheme) {
        context.displayDataStore.editOrLog(TAG) { it[MAP_SCHEME_DARK_KEY] = value.name }
    }

    override suspend fun setMapTilt(value: Int) {
        context.displayDataStore.editOrLog(TAG) { it[MAP_TILT_KEY] = value }
    }

    override suspend fun setMapZoom(value: Int) {
        context.displayDataStore.editOrLog(TAG) { it[MAP_ZOOM_KEY] = value }
    }

    override suspend fun adjustMapZoom(delta: Int) {
        context.displayDataStore.editOrLog(TAG) {
            it[MAP_ZOOM_KEY] = ((it[MAP_ZOOM_KEY] ?: DEFAULT_MAP_ZOOM) + delta).coerceIn(MIN_MAP_ZOOM, MAX_MAP_ZOOM)
        }
    }

    override suspend fun setMapNorthUp(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[MAP_NORTH_UP_KEY] = value }
    }

    override suspend fun toggleMapNorthUp() {
        context.displayDataStore.editOrLog(TAG) {
            it[MAP_NORTH_UP_KEY] =
                !(it[MAP_NORTH_UP_KEY] ?: DisplaySettings.Default.mapNorthUp)
        }
    }

    override suspend fun setMapMarkerPos(value: Int) {
        context.displayDataStore.editOrLog(TAG) { it[MAP_MARKER_POS_KEY] = value }
    }

    override suspend fun setMap3dBuildings(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[MAP_3D_BUILDINGS_KEY] = value }
    }

    override suspend fun setMapTerrain(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[MAP_TERRAIN_KEY] = value }
    }

    override suspend fun setGlassBlurRadius(value: Int) {
        context.displayDataStore.editOrLog(TAG) { it[GLASS_BLUR_KEY] = value }
    }

    override suspend fun setGlassTintScale(value: Int) {
        context.displayDataStore.editOrLog(TAG) { it[GLASS_TINT_KEY] = value }
    }

    override suspend fun setGlassShowBorder(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[GLASS_SHOW_BORDER_KEY] = value }
    }

    override suspend fun setGlassShadowEnabled(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[GLASS_SHADOW_ENABLED_KEY] = value }
    }

    override suspend fun setGlassShadowIntensity(value: Int) {
        context.displayDataStore.editOrLog(TAG) { it[GLASS_SHADOW_INTENSITY_KEY] = value }
    }

    override suspend fun setGlassShadowSizeDp(value: Int) {
        context.displayDataStore.editOrLog(TAG) { it[GLASS_SHADOW_SIZE_KEY] = value }
    }

    override suspend fun setFontBaseSizeSp(value: Int) {
        context.displayDataStore.editOrLog(TAG) { it[FONT_BASE_SIZE_KEY] = value }
    }

    override suspend fun setFontWeightStep(value: Int) {
        context.displayDataStore.editOrLog(TAG) { it[FONT_WEIGHT_STEP_KEY] = value }
    }

    override suspend fun setFontLetterSpacingCentiEm(value: Int) {
        context.displayDataStore.editOrLog(TAG) { it[FONT_LETTER_SPACING_KEY] = value }
    }

    override suspend fun setShowCalendar(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[SHOW_CALENDAR_KEY] = value }
    }

    override suspend fun setShowWeather(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[SHOW_WEATHER_KEY] = value }
    }

    override suspend fun setShowMusic(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[SHOW_MUSIC_KEY] = value }
    }

    override suspend fun setShowInfo(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[SHOW_INFO_KEY] = value }
    }

    override suspend fun setInfoSlot(value: InfoCardSlot) {
        context.displayDataStore.editOrLog(TAG) { it[INFO_SLOT_KEY] = value.name }
    }

    override suspend fun setCalendarDateOnly(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[CALENDAR_DATE_ONLY_KEY] = value }
    }

    override suspend fun setMusicSpectrum(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[MUSIC_SPECTRUM_KEY] = value }
    }

    override suspend fun setMusicShowAlbum(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[MUSIC_SHOW_ALBUM_KEY] = value }
    }

    override suspend fun setMusicShowArt(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[MUSIC_SHOW_ART_KEY] = value }
    }

    override suspend fun setMapBackend(value: MapBackend) {
        context.displayDataStore.editOrLog(TAG) { it[MAP_BACKEND_KEY] = value.name }
    }

    override suspend fun setGoogleMapsApiKey(value: String) {
        context.displayDataStore.editOrLog(TAG) { it[GOOGLE_MAPS_API_KEY_KEY] = value }
    }

    override suspend fun setGoogleMapsMapId(value: String) {
        context.displayDataStore.editOrLog(TAG) { it[GOOGLE_MAPS_MAP_ID_KEY] = value }
    }

    override suspend fun setGoogleMapsRendering(value: GoogleMapsRendering) {
        context.displayDataStore.editOrLog(TAG) { it[GOOGLE_MAPS_RENDERING_KEY] = value.name }
    }

    override suspend fun setGoogleMapsMapType(value: GoogleMapType) {
        context.displayDataStore.editOrLog(TAG) { it[GOOGLE_MAPS_MAP_TYPE_KEY] = value.name }
    }

    override suspend fun setGoogleMapsTraffic(value: Boolean) {
        context.displayDataStore.editOrLog(TAG) { it[GOOGLE_MAPS_TRAFFIC_KEY] = value }
    }

    override suspend fun setMapTileHost(value: String) {
        context.displayDataStore.editOrLog(TAG) { it[MAP_TILE_HOST_KEY] = value }
    }

    override suspend fun setMapCustomStyleUrl(value: String) {
        context.displayDataStore.editOrLog(TAG) { it[MAP_CUSTOM_STYLE_URL_KEY] = value }
    }

    override suspend fun setOfflineStorageLimit(limit: OfflineStorageLimit) {
        context.displayDataStore.editOrLog(TAG) { it[OFFLINE_STORAGE_LIMIT_KEY] = limit.name }
    }

    // Removing only the given keys makes the read path above fall back to its
    // per-field defaults for exactly those fields; every other key is left as-is.
    // The per-field defaults are kept identical to DisplaySettings.Default, so a
    // reset restores the defaults without duplicating the default literals here.
    override suspend fun resetKeys(keys: Set<Preferences.Key<*>>) {
        context.displayDataStore.editOrLog(TAG) { prefs -> keys.forEach { prefs.remove(it) } }
    }

    // Internal (not private): SettingsSectionId groups these same key instances
    // into per-section reset sets, and test fixtures reset individual fields by
    // key — both need to reference the exact singletons declared here, the SSOT
    // for a persisted field's key.
    internal companion object {
        val THEME_KEY = stringPreferencesKey("theme_mode")
        val ACCENT_KEY = stringPreferencesKey("accent_color")
        val UI_SCALE_KEY = stringPreferencesKey("ui_scale")
        val SPEED_KEY = stringPreferencesKey("speed_unit")
        val TEMPERATURE_KEY = stringPreferencesKey("temperature_unit")
        val CLOCK_KEY = stringPreferencesKey("clock")
        val SHOW_CLOCK_SECONDS_KEY = booleanPreferencesKey("show_clock_seconds")
        val FULLSCREEN_KEY = stringPreferencesKey("fullscreen")
        val DOCK_POSITION_KEY = stringPreferencesKey("dock_position")
        val DOCK_WIDTH_KEY = stringPreferencesKey("dock_width")
        val DRIVER_SIDE_KEY = stringPreferencesKey("driver_side")
        val MOTION_TIER_KEY = stringPreferencesKey("motion_tier")
        val ORIENTATION_KEY = stringPreferencesKey("orientation")
        val KEEP_SCREEN_ON_KEY = booleanPreferencesKey("keep_screen_on")
        val ASSISTANT_LAUNCH_KEY = stringPreferencesKey("assistant_launch")
        val MAP_STYLE_KEY = stringPreferencesKey("map_style")
        val MAP_SCHEME_LIGHT_KEY = stringPreferencesKey("map_scheme_light")
        val MAP_SCHEME_DARK_KEY = stringPreferencesKey("map_scheme_dark")
        val MAP_TILT_KEY = intPreferencesKey("map_tilt_deg")
        val MAP_ZOOM_KEY = intPreferencesKey("map_zoom")
        val MAP_NORTH_UP_KEY = booleanPreferencesKey("map_north_up")
        val MAP_MARKER_POS_KEY = intPreferencesKey("map_marker_pos")
        val MAP_3D_BUILDINGS_KEY = booleanPreferencesKey("map_3d_buildings")
        val MAP_TERRAIN_KEY = booleanPreferencesKey("map_terrain")
        val GLASS_BLUR_KEY = intPreferencesKey("glass_blur_radius")
        val GLASS_TINT_KEY = intPreferencesKey("glass_tint_scale")
        val GLASS_SHOW_BORDER_KEY = booleanPreferencesKey("glass_show_border")
        val GLASS_SHADOW_ENABLED_KEY = booleanPreferencesKey("glass_shadow_enabled")
        val GLASS_SHADOW_INTENSITY_KEY = intPreferencesKey("glass_shadow_intensity")
        val GLASS_SHADOW_SIZE_KEY = intPreferencesKey("glass_shadow_size_dp")
        val FONT_BASE_SIZE_KEY = intPreferencesKey("font_base_size_sp")
        val FONT_WEIGHT_STEP_KEY = intPreferencesKey("font_weight_step")
        val FONT_LETTER_SPACING_KEY = intPreferencesKey("font_letter_spacing_centi_em")
        val SHOW_CALENDAR_KEY = booleanPreferencesKey("show_calendar")
        val SHOW_WEATHER_KEY = booleanPreferencesKey("show_weather")
        val SHOW_MUSIC_KEY = booleanPreferencesKey("show_music")
        val SHOW_INFO_KEY = booleanPreferencesKey("show_info")
        val INFO_SLOT_KEY = stringPreferencesKey("info_slot")
        val CALENDAR_DATE_ONLY_KEY = booleanPreferencesKey("calendar_date_only")
        val MUSIC_SPECTRUM_KEY = booleanPreferencesKey("music_spectrum")
        val MUSIC_SHOW_ALBUM_KEY = booleanPreferencesKey("music_show_album")
        val MUSIC_SHOW_ART_KEY = booleanPreferencesKey("music_show_art")
        val MAP_BACKEND_KEY = stringPreferencesKey("map_backend")
        val GOOGLE_MAPS_API_KEY_KEY = stringPreferencesKey("google_maps_api_key")
        val GOOGLE_MAPS_MAP_ID_KEY = stringPreferencesKey("google_maps_map_id")
        val GOOGLE_MAPS_RENDERING_KEY = stringPreferencesKey("google_maps_rendering")
        val GOOGLE_MAPS_MAP_TYPE_KEY = stringPreferencesKey("google_maps_map_type")
        val GOOGLE_MAPS_TRAFFIC_KEY = booleanPreferencesKey("google_maps_traffic")
        val MAP_TILE_HOST_KEY = stringPreferencesKey("map_tile_host")
        val MAP_CUSTOM_STYLE_URL_KEY = stringPreferencesKey("map_custom_style_url")
        val OFFLINE_STORAGE_LIMIT_KEY = stringPreferencesKey("offline_storage_limit")

        /**
         * Every key persisted above, declared once right beside them.
         *
         * Two drift guards depend on this set, since both compare against it
         * rather than restating it: `SettingsSectionIdTest` compares it against
         * the union of every [SettingsSectionId]'s [SettingsSectionId.displayKeys]
         * (a key added here without a section assignment fails that test), and
         * `DisplayPreferencesTest` compares it against the real DataStore's
         * persisted keys after writing through every setter (a setter added
         * without a matching entry here — or vice versa — fails that test).
         */
        val ALL_KEYS: Set<Preferences.Key<*>> =
            setOf(
                THEME_KEY,
                ACCENT_KEY,
                UI_SCALE_KEY,
                SPEED_KEY,
                TEMPERATURE_KEY,
                CLOCK_KEY,
                SHOW_CLOCK_SECONDS_KEY,
                FULLSCREEN_KEY,
                DOCK_POSITION_KEY,
                DOCK_WIDTH_KEY,
                DRIVER_SIDE_KEY,
                MOTION_TIER_KEY,
                ORIENTATION_KEY,
                KEEP_SCREEN_ON_KEY,
                ASSISTANT_LAUNCH_KEY,
                MAP_STYLE_KEY,
                MAP_SCHEME_LIGHT_KEY,
                MAP_SCHEME_DARK_KEY,
                MAP_TILT_KEY,
                MAP_ZOOM_KEY,
                MAP_NORTH_UP_KEY,
                MAP_MARKER_POS_KEY,
                MAP_3D_BUILDINGS_KEY,
                MAP_TERRAIN_KEY,
                GLASS_BLUR_KEY,
                GLASS_TINT_KEY,
                GLASS_SHOW_BORDER_KEY,
                GLASS_SHADOW_ENABLED_KEY,
                GLASS_SHADOW_INTENSITY_KEY,
                GLASS_SHADOW_SIZE_KEY,
                FONT_BASE_SIZE_KEY,
                FONT_WEIGHT_STEP_KEY,
                FONT_LETTER_SPACING_KEY,
                SHOW_CALENDAR_KEY,
                SHOW_WEATHER_KEY,
                SHOW_MUSIC_KEY,
                SHOW_INFO_KEY,
                INFO_SLOT_KEY,
                CALENDAR_DATE_ONLY_KEY,
                MUSIC_SPECTRUM_KEY,
                MUSIC_SHOW_ALBUM_KEY,
                MUSIC_SHOW_ART_KEY,
                MAP_BACKEND_KEY,
                GOOGLE_MAPS_API_KEY_KEY,
                GOOGLE_MAPS_MAP_ID_KEY,
                GOOGLE_MAPS_RENDERING_KEY,
                GOOGLE_MAPS_MAP_TYPE_KEY,
                GOOGLE_MAPS_TRAFFIC_KEY,
                MAP_TILE_HOST_KEY,
                MAP_CUSTOM_STYLE_URL_KEY,
                OFFLINE_STORAGE_LIMIT_KEY,
            )
    }
}
