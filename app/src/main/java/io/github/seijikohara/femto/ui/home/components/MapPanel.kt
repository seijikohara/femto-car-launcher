package io.github.seijikohara.femto.ui.home.components

import android.location.Location
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.LocateFixed
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPinOff
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.routing.RoutePoint
import io.github.seijikohara.femto.ui.home.LocationReading
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.theme.attributionCredit

/**
 * Map tile surface + permission fallback. Renders via [WebMapView], a
 * hardware-accelerated WebView hosting whichever of the two backends
 * [MapConfig.backend] selects (see `MapBackend` for what each one means).
 * Clock and speed overlays are placed by the parent on top of this surface.
 */
@Composable
internal fun MapPanel(
    locationReading: LocationReading,
    mapConfig: MapConfig,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    recenterNonce: Int = 0,
    // Validated-internet connectivity, forwarded to WebMapView so it can reload the
    // otherwise-blank offline map when connectivity returns.
    online: Boolean = true,
    onFollowChange: (Boolean) -> Unit = {},
    onBearingChange: (Float) -> Unit = {},
    // A tap on the tile credit; opens the licences and credits screen.
    onOpenLicenses: () -> Unit = {},
    // Extra bottom padding for the bottom-start attribution credit, so it clears a
    // bottom-hosted dock instead of sitting under its nav buttons. 0 when the dock
    // hosts another edge (see DashboardScaffold's attributionBottomInset).
    attributionBottomInset: Dp = 0.dp,
    route: MapRouteLayer = MapRouteLayer(),
    // A point picked by a long press on the OSM map; null ignores long presses.
    onLongPress: ((RoutePoint) -> Unit)? = null,
    // Whether the page reports the route's overview shown (see WebMapView).
    onOverviewChange: (Boolean) -> Unit = {},
    // Whether the map on screen can be asked for an overview (see WebMapView).
    // Never reported by a [mapSurface] or without a fix: neither can show one.
    onTakesOverviewChange: (Boolean) -> Unit = {},
    // Substitute for the live map surface; null means the real [WebMapView].
    // Screenshot tests pass a still capture, because Robolectric's WebView is a
    // shadow with no Chromium behind it — a golden could otherwise only ever show
    // a blank map region, and one that fetched real tiles would stop being
    // deterministic. The still also needs [mapConfig], the same placement input
    // the live page gets, so it can draw the self-marker where the WebView would.
    // See DashboardScreenshotTest.
    mapSurface: (@Composable (Location, MapConfig) -> Unit)? = null,
) = Surface(
    modifier = modifier,
    // Full-bleed: the map fills the dashboard to the screen edges, so it keeps
    // square corners rather than the rounded card shape the floating overlays use.
    shape = RectangleShape,
    color = MaterialTheme.colorScheme.surfaceContainer,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // A location fix is the only gate: with it we have permission and a
        // centre point; without it the map has nothing to show, so fall back.
        when (locationReading) {
            is LocationReading.Fix -> {
                mapSurface?.invoke(locationReading.location, mapConfig) ?: WebMapView(
                    location = locationReading.location,
                    mapConfig = mapConfig,
                    onTap = onTap,
                    modifier = Modifier.fillMaxSize(),
                    recenterNonce = recenterNonce,
                    online = online,
                    onFollowChange = onFollowChange,
                    onBearingChange = onBearingChange,
                    onOpenLicenses = onOpenLicenses,
                    attributionBottomInset = attributionBottomInset,
                    route = route,
                    onLongPress = onLongPress,
                    onOverviewChange = onOverviewChange,
                    onTakesOverviewChange = onTakesOverviewChange,
                )
            }

            // Not known yet: this Surface's plain backdrop alone, as while the
            // map loads. The no-fix notice asks for a grant, which a cold start
            // must not show before the location source has spoken.
            LocationReading.Pending -> {}

            LocationReading.NoPermission -> {
                ExposedMapRegion(mapConfig = mapConfig) {
                    MapNotice(
                        titleRes = R.string.map_unavailable,
                        hintRes = R.string.map_permission_cta,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // Granted, but no fix yet: after a head-unit reboot the first GPS fix
            // can take minutes, and the grant line would ask for what is given.
            LocationReading.Searching -> {
                ExposedMapRegion(mapConfig = mapConfig) {
                    MapNotice(
                        titleRes = R.string.map_waiting_for_fix,
                        icon = Lucide.LocateFixed,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/**
 * Centre [content] in the exposed map region — clear of what covers the map
 * from the left and the right edge (the side cards, a side dock) and above the
 * bottom overlays (the same safe fractions the self-marker honours) — instead
 * of the full screen, so the content does not slide under the floating cards
 * and read as off-centre. Shared by the no-location placeholder here and the
 * live-map failure notice (WebMapView).
 */
@Composable
internal fun BoxScope.ExposedMapRegion(
    mapConfig: MapConfig,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) = Box(
    modifier =
        modifier
            .align(
                BiasAlignment(
                    horizontalBias = exposedRegionBias(mapConfig.leftSafeFraction, mapConfig.rightSafeFraction),
                    verticalBias = -1f,
                ),
            ).fillMaxWidth((1f - mapConfig.rightSafeFraction - mapConfig.leftSafeFraction).coerceIn(0f, 1f))
            // The bottom reserve passes one half where the map raises the marker over tall
            // bottom overlays, which can leave a fifth of the map or less: too little for the
            // placeholder or the failure notice, which would spill under the clock or off the
            // screen. They keep at least the upper half, as before the marker could rise.
            .fillMaxHeight(1f - mapConfig.bottomSafeFraction.coerceAtMost(0.5f))
            // The safe fractions cover the floating cards and bottom overlays,
            // but the map controls (locate / zoom pill, compass) ride the
            // exposed region's driver-side edge, over the map. Inset the
            // content past that strip on BOTH sides — symmetric, so the layout
            // holds for left- and right-hand drive alike — and cap its width
            // so long text stays a readable centred column on wide screens.
            .padding(horizontal = ExposedContentClearance),
    contentAlignment = Alignment.Center,
) {
    Box(modifier = Modifier.widthIn(max = ExposedContentMaxWidth)) {
        content()
    }
}

// The horizontal bias that puts a box as wide as the exposed region at its place between
// the two side reserves: -1 with a right reserve only, 1 with a left one only, and in
// between by their shares.
private fun exposedRegionBias(
    leftSafeFraction: Float,
    rightSafeFraction: Float,
): Float {
    val covered = leftSafeFraction + rightSafeFraction
    return if (covered > 0f) 2f * leftSafeFraction / covered - 1f else -1f
}

// Controls strip plus its screen-edge padding and an equal breathing gap
// before the content (the strip is padded by up to ScreenPadding from the
// edge — see DashboardScaffold's outerPad).
private val ExposedContentClearance = MapControlsStripWidth + FemtoDimens.ScreenPadding * 2

// Widest a centred placeholder / failure notice may grow; keeps hint lines
// readable on the widest head-unit screens.
private val ExposedContentMaxWidth = 480.dp

/**
 * Speed (m/s) below which a fix's bearing is not trusted. GNSS course over
 * ground is derived from motion, so near standstill it is noise: a fast
 * receiver reports a wandering heading for a parked car, which turned the
 * heading-up map back and forth and kept the page's still-fix gate
 * (`isStillFollowFix` in `webmap/src/camera.ts`) from ever holding the camera.
 * Deliberately above the trip meter's motion floor (`MIN_MOVING_SPEED_MS`): the
 * course only settles once the vehicle moves at walking pace or faster.
 */
internal const val BEARING_HOLD_SPEED_MS = 1.0f

/**
 * The bearing to push to the map: the fix's own while it carries a usable one,
 * otherwise the last usable one kept in [holder]. A fix without a bearing, a
 * zero bearing, or a fix slower than [BEARING_HOLD_SPEED_MS] keeps the heading
 * of the last motion.
 */
internal fun Location.carriedBearing(holder: FloatArray): Float =
    if (hasBearing() && bearing != 0f && !(hasSpeed() && speed < BEARING_HOLD_SPEED_MS)) {
        holder[0] = bearing
        bearing
    } else {
        holder[0]
    }

@Composable
internal fun Attribution(
    modifier: Modifier = Modifier,
    showTerrainCredit: Boolean = false,
    onClick: () -> Unit = {},
) {
    // The OSM tile credit (OpenStreetMap / OpenMapTiles / OpenFreeMap). The host
    // renders this overlay only for the OSM backend, whose web page hides its own
    // attribution control (see showsNativeAttribution in MapScheme.kt); Google
    // Maps carries its own in-WebView attribution instead. Append the terrain
    // provider's required credit when that LIVE layer is active (its licence mandates
    // attribution).
    val base = stringResource(R.string.map_attribution)
    val terrain = stringResource(R.string.map_attribution_terrain)
    val text = base + (if (showTerrainCredit) " · $terrain" else "")
    // The credit stays a small chip (see Typography.attributionCredit), but its
    // tap target grows to the automotive floor: a transparent hit area extends
    // upward from the chip, so reaching the licences screen — where each
    // source's licence and link live, the in-app route the OSMF attribution
    // guidelines sanction — never needs a precise tap on sub-floor text. That
    // band sits in front of the map's own tap (open the maps app) for the chip's
    // width in the bottom corner, a deliberate trade: the corner is the credit's
    // home, and a mis-tap there opens an in-app sheet, not a foreign app. No
    // ripple — an indication would paint a rectangle over the map.
    Box(
        modifier =
            modifier
                .heightIn(min = FemtoDimens.MinTouchTarget)
                .clickable(
                    interactionSource = null,
                    indication = null,
                    onClickLabel = stringResource(R.string.attribution_open_licenses),
                    role = Role.Button,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(
            text = text,
            // See Typography.attributionCredit for the sub-floor rationale; this
            // Text additionally carries full-strength onSurfaceVariant over a
            // faint scrim below for contrast at that size.
            style = MaterialTheme.typography.attributionCredit(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}

// The notice of a map region with nothing to show: the no-grant and wait-for-a-fix
// placeholders here and the live-map failure notice (WebMapView), all centred by
// [ExposedMapRegion]. [hintRes] is an optional line under the title. With [onReload]
// it offers a Reload button under the hint. Why the map failed stays in the log and
// the diagnostics: it is not for the driver.
@Composable
internal fun MapNotice(
    @StringRes titleRes: Int,
    modifier: Modifier = Modifier,
    @StringRes hintRes: Int? = null,
    icon: ImageVector = Lucide.MapPinOff,
    onReload: (() -> Unit)? = null,
) = Column(
    modifier = modifier.padding(32.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    FemtoIcon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(40.dp),
    )
    Text(
        text = stringResource(titleRes),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 8.dp),
    )
    if (hintRes != null) {
        Text(
            text = stringResource(hintRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    if (onReload != null) {
        FilledTonalButton(
            onClick = onReload,
            modifier = Modifier.padding(top = 16.dp).heightIn(min = FemtoDimens.MinTouchTarget),
        ) {
            Text(text = stringResource(R.string.map_live_reload))
        }
    }
}

@PreviewLightDark
@Composable
private fun MapNoticePreview() {
    FemtoTheme {
        MapNotice(
            titleRes = R.string.map_live_renderer_gone,
            hintRes = R.string.map_live_renderer_gone_hint_osm,
            onReload = {},
        )
    }
}
