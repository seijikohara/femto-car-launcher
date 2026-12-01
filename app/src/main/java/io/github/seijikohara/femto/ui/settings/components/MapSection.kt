package io.github.seijikohara.femto.ui.settings.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Lucide
import io.github.seijikohara.femto.BuildConfig
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.GoogleMapType
import io.github.seijikohara.femto.data.display.GoogleMapsRendering
import io.github.seijikohara.femto.data.display.MAX_MAP_ZOOM
import io.github.seijikohara.femto.data.display.MIN_MAP_ZOOM
import io.github.seijikohara.femto.data.display.MapBackend
import io.github.seijikohara.femto.ui.common.fileSize
import io.github.seijikohara.femto.ui.settings.RoutingDataSummary
import io.github.seijikohara.femto.ui.settings.SettingsAction
import io.github.seijikohara.femto.ui.settings.SettingsDocument
import io.github.seijikohara.femto.ui.settings.SettingsUiState
import io.github.seijikohara.femto.ui.theme.FemtoDimens

private const val MIN_MAP_TILT = 0
private const val MAX_MAP_TILT = 60
private const val MIN_MAP_MARKER_POS = 0
private const val MAX_MAP_MARKER_POS = 100

// The saved-regions row joins the Rendering group only in a build that carries
// the sheet, so it is registered under a key of its own.
private const val OFFLINE_REGIONS_ROW_KEY = "offline-regions"

// Likewise for the routing data row, which joins only where routing is offered.
private const val ROUTING_DATA_ROW_KEY = "routing-data"

// The Map category's rows; see AppearanceSection's header comment on why
// there is no title / reset wiring here. The key / Map ID entry dialogs sit
// as siblings of the row Column (below), not nested inside it — they are
// plain AlertDialogs and render in their own window regardless of where they
// are declared.
@Composable
internal fun MapSection(
    uiState: SettingsUiState,
    onAction: (SettingsAction) -> Unit,
    onOpenDocument: (SettingsDocument) -> Unit,
    onOpenOfflineRegions: () -> Unit,
    onOpenRoutingData: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showGoogleKeyDialog by remember { mutableStateOf(false) }
    var showGoogleMapIdDialog by remember { mutableStateOf(false) }
    var showTileHostDialog by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        // Selecting Google Maps persists the backend switch immediately (sticky
        // selection; a missing key does not revert to OSM). When the key is still
        // blank, selecting also opens its entry dialog so the user can supply one
        // right away — MapSection owns this interception because the dialog lives
        // here.
        val google = uiState.display.mapBackend == MapBackend.GOOGLEMAPS
        SettingsGroup {
            item { shapes ->
                ChoiceRow(
                    title = stringResource(R.string.settings_map_backend),
                    options =
                        listOf(
                            MapBackend.OSM to stringResource(R.string.settings_map_backend_osm),
                            MapBackend.GOOGLEMAPS to stringResource(R.string.settings_map_backend_googlemaps),
                        ),
                    selected = uiState.display.mapBackend,
                    onSelect = { backend ->
                        onAction(SettingsAction.SetMapBackend(backend))
                        if (backend == MapBackend.GOOGLEMAPS && uiState.display.googleMapsApiKey.isBlank()) {
                            showGoogleKeyDialog = true
                        }
                    },
                    shapes = shapes,
                )
            }
            // The note explaining the rendering modes is the choice's own
            // summary, so it stays inside the row it explains.
            animatedItem(visible = google) { shapes ->
                ConnectedChoiceRow(
                    title = stringResource(R.string.settings_google_maps_rendering),
                    options =
                        listOf(
                            GoogleMapsRendering.AUTO to
                                stringResource(R.string.settings_google_maps_rendering_auto),
                            GoogleMapsRendering.RASTER to
                                stringResource(R.string.settings_google_maps_rendering_raster),
                            GoogleMapsRendering.VECTOR to
                                stringResource(R.string.settings_google_maps_rendering_vector),
                        ),
                    selected = uiState.display.googleMapsRendering,
                    onSelect = { onAction(SettingsAction.SetGoogleMapsRendering(it)) },
                    shapes = shapes,
                    summary = stringResource(R.string.settings_google_maps_rendering_note),
                )
            }
            animatedItem(visible = google) { shapes ->
                ChoiceRow(
                    title = stringResource(R.string.settings_google_maps_type),
                    options =
                        listOf(
                            GoogleMapType.ROADMAP to stringResource(R.string.settings_google_maps_type_roadmap),
                            GoogleMapType.SATELLITE to stringResource(R.string.settings_google_maps_type_satellite),
                            GoogleMapType.HYBRID to stringResource(R.string.settings_google_maps_type_hybrid),
                            GoogleMapType.TERRAIN to stringResource(R.string.settings_google_maps_type_terrain),
                        ),
                    selected = uiState.display.googleMapsMapType,
                    onSelect = { onAction(SettingsAction.SetGoogleMapsMapType(it)) },
                    shapes = shapes,
                )
            }
            animatedItem(visible = google) { shapes ->
                SwitchRow(
                    title = stringResource(R.string.settings_google_maps_traffic),
                    checked = uiState.display.googleMapsTraffic,
                    onCheckedChange = { onAction(SettingsAction.SetGoogleMapsTraffic(it)) },
                    shapes = shapes,
                )
            }
            animatedItem(visible = google) { shapes ->
                SettingsListItem(
                    title = stringResource(R.string.settings_google_maps_key),
                    shapes = shapes,
                    summary = googleMapsKeySummary(uiState.display.googleMapsApiKey),
                    onClick = { showGoogleKeyDialog = true },
                ) {
                    TrailingIcon(Lucide.ChevronRight)
                }
            }
            animatedItem(visible = google) { shapes ->
                SettingsListItem(
                    title = stringResource(R.string.settings_google_maps_map_id),
                    shapes = shapes,
                    summary = googleMapsMapIdSummary(uiState.display.googleMapsMapId),
                    onClick = { showGoogleMapIdDialog = true },
                ) {
                    TrailingIcon(Lucide.ChevronRight)
                }
            }
            // The key hint says in-vehicle use is subject to these terms; the
            // row makes them readable before a billing account is attached,
            // rather than leaving the reader to search for them.
            animatedItem(visible = google) { shapes ->
                ActionRow(
                    title = stringResource(R.string.settings_google_maps_terms),
                    onClick = { onOpenDocument(SettingsDocument.GOOGLE_MAPS_PLATFORM_TERMS) },
                    shapes = shapes,
                    summary = stringResource(R.string.settings_google_maps_terms_summary),
                )
            }
        }
        // A note on the whole Google Maps group, so it sits under the group
        // rather than inside one of its rows.
        AnimatedVisibility(visible = google) {
            SettingsGroupNote(text = stringResource(R.string.settings_map_scheme_osm_only_note))
        }
        AnimatedVisibility(visible = uiState.display.mapBackend == MapBackend.OSM) {
            SettingsGroup(header = stringResource(R.string.settings_subheader_map_rendering)) {
                item { shapes ->
                    SwitchRow(
                        title = stringResource(R.string.settings_group_map_3d),
                        checked = uiState.display.map3dBuildings,
                        onCheckedChange = { onAction(SettingsAction.SetMap3dBuildings(it)) },
                        shapes = shapes,
                    )
                }
                item { shapes ->
                    SwitchRow(
                        title = stringResource(R.string.settings_group_map_terrain),
                        checked = uiState.display.mapTerrain,
                        onCheckedChange = { onAction(SettingsAction.SetMapTerrain(it)) },
                        shapes = shapes,
                        summary = stringResource(R.string.settings_map_terrain_desc),
                    )
                }
                // The keyless default is a volunteer service with no availability
                // commitment; a self-hosted mirror must be reachable without a new
                // build, so the host is a setting rather than only a build field.
                item { shapes ->
                    SettingsListItem(
                        title = stringResource(R.string.settings_map_tile_host),
                        shapes = shapes,
                        summary = mapTileHostSummary(uiState.display.mapTileHost),
                        onClick = { showTileHostDialog = true },
                    ) {
                        TrailingIcon(Lucide.ChevronRight)
                    }
                }
                // Saved regions are OpenStreetMap data, so the row sits with the
                // OpenStreetMap rows, and only in a build that carries the sheet.
                if (uiState.offlineRegionsAvailable) {
                    item(key = OFFLINE_REGIONS_ROW_KEY) { shapes ->
                        SettingsListItem(
                            title = stringResource(R.string.settings_map_offline_regions),
                            shapes = shapes,
                            summary = stringResource(R.string.settings_map_offline_regions_summary),
                            onClick = onOpenOfflineRegions,
                        ) {
                            TrailingIcon(Lucide.ChevronRight)
                        }
                    }
                }
                // Routing data is OpenStreetMap data too, and routes run on this
                // backend only; the row shows only where routing is offered.
                uiState.routingData?.let { routing ->
                    item(key = ROUTING_DATA_ROW_KEY) { shapes ->
                        SettingsListItem(
                            title = stringResource(R.string.settings_map_routing_data),
                            shapes = shapes,
                            summary = routingDataSummary(routing),
                            onClick = onOpenRoutingData,
                        ) {
                            TrailingIcon(Lucide.ChevronRight)
                        }
                    }
                }
            }
        }
        SettingsGroup(header = stringResource(R.string.settings_subheader_map_camera)) {
            item { shapes ->
                SliderRow(
                    title = stringResource(R.string.settings_group_map_tilt),
                    valueLabel = stringResource(R.string.settings_map_tilt_value, uiState.display.mapTiltDeg),
                    value = uiState.display.mapTiltDeg,
                    range = MIN_MAP_TILT..MAX_MAP_TILT,
                    onValueChange = { onAction(SettingsAction.SetMapTilt(it)) },
                    shapes = shapes,
                )
            }
            item { shapes ->
                SliderRow(
                    title = stringResource(R.string.settings_group_map_zoom),
                    valueLabel = stringResource(R.string.settings_map_zoom_value, uiState.display.mapZoom),
                    value = uiState.display.mapZoom,
                    range = MIN_MAP_ZOOM..MAX_MAP_ZOOM,
                    onValueChange = { onAction(SettingsAction.SetMapZoom(it)) },
                    shapes = shapes,
                )
            }
            item { shapes ->
                SwitchRow(
                    title = stringResource(R.string.settings_group_map_north_up),
                    checked = uiState.display.mapNorthUp,
                    onCheckedChange = { onAction(SettingsAction.SetMapNorthUp(it)) },
                    shapes = shapes,
                    summary = stringResource(R.string.settings_map_north_up_desc),
                )
            }
            item { shapes ->
                SliderRow(
                    title = stringResource(R.string.settings_group_map_marker_pos),
                    valueLabel = stringResource(R.string.settings_map_marker_pos_value, uiState.display.mapMarkerPos),
                    value = uiState.display.mapMarkerPos,
                    range = MIN_MAP_MARKER_POS..MAX_MAP_MARKER_POS,
                    onValueChange = { onAction(SettingsAction.SetMapMarkerPos(it)) },
                    shapes = shapes,
                )
            }
        }
    }
    if (showGoogleKeyDialog) {
        var draft by remember { mutableStateOf(uiState.display.googleMapsApiKey) }
        AlertDialog(
            onDismissRequest = { showGoogleKeyDialog = false },
            title = { Text(stringResource(R.string.settings_google_maps_key)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_google_maps_key_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.settings_google_maps_key)) },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = draft.isNotBlank(),
                    onClick = {
                        onAction(SettingsAction.SaveGoogleMapsKey(draft))
                        showGoogleKeyDialog = false
                    },
                    modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget),
                ) { Text(stringResource(R.string.settings_google_maps_key_save)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onAction(SettingsAction.ClearGoogleMapsKey)
                        showGoogleKeyDialog = false
                    },
                    modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget),
                ) { Text(stringResource(R.string.settings_google_maps_key_clear)) }
            },
        )
    }
    if (showGoogleMapIdDialog) {
        var draft by remember { mutableStateOf(uiState.display.googleMapsMapId) }
        AlertDialog(
            onDismissRequest = { showGoogleMapIdDialog = false },
            title = { Text(stringResource(R.string.settings_google_maps_map_id)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_google_maps_map_id_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.settings_google_maps_map_id)) },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = true,
                    onClick = {
                        onAction(SettingsAction.SetGoogleMapsMapId(draft))
                        showGoogleMapIdDialog = false
                    },
                    modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget),
                ) { Text(stringResource(R.string.settings_google_maps_map_id_save)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onAction(SettingsAction.ClearGoogleMapsMapId)
                        showGoogleMapIdDialog = false
                    },
                    modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget),
                ) { Text(stringResource(R.string.settings_google_maps_map_id_clear)) }
            },
        )
    }
    if (showTileHostDialog) {
        HttpsUrlDialog(
            title = stringResource(R.string.settings_map_tile_host),
            hint = stringResource(R.string.settings_map_tile_host_hint),
            initialValue = uiState.display.mapTileHost,
            saveLabel = stringResource(R.string.settings_map_tile_host_save),
            clearLabel = stringResource(R.string.settings_map_tile_host_clear),
            onSave = {
                onAction(SettingsAction.SetMapTileHost(it))
                showTileHostDialog = false
            },
            onClear = {
                onAction(SettingsAction.ClearMapTileHost)
                showTileHostDialog = false
            },
            onDismiss = { showTileHostDialog = false },
        )
    }
}

// The number of 5° areas and their total size, or that there are none yet.
@Composable
private fun routingDataSummary(routing: RoutingDataSummary): String =
    if (routing.tileCount == 0) {
        stringResource(R.string.settings_map_routing_data_none)
    } else {
        pluralStringResource(
            R.plurals.settings_map_routing_data_summary,
            routing.tileCount,
            routing.tileCount,
            fileSize(routing.totalBytes),
        )
    }

// The override is shown verbatim; blank names the build's default host so the
// user can see what "default" resolves to.
@Composable
private fun mapTileHostSummary(host: String): String =
    host.ifBlank { stringResource(R.string.settings_map_tile_host_unset, BuildConfig.MAP_TILE_HOST) }

// Masks all but the last four characters of the key so it is not fully visible
// on a shared in-car screen, while still letting the user confirm which key is set.
@Composable
private fun googleMapsKeySummary(key: String): String =
    if (key.isBlank()) {
        stringResource(R.string.settings_google_maps_key_unset)
    } else {
        "••••" + key.takeLast(4)
    }

// The Map ID is not secret (it only names a console-defined style), so it is
// shown verbatim — no masking, unlike the API key above.
@Composable
private fun googleMapsMapIdSummary(mapId: String): String =
    mapId.ifBlank { stringResource(R.string.settings_google_maps_map_id_unset) }
