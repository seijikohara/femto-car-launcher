package io.github.seijikohara.femto.ui.home.components

import android.location.Location
import android.os.SystemClock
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPinOff
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.location.isFresh
import io.github.seijikohara.femto.data.routing.OnLinePoint
import io.github.seijikohara.femto.data.routing.RoutePoint
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.attributionCredit
import kotlinx.coroutines.delay

/**
 * Map tile surface + permission fallback. Renders via [WebMapView], a
 * hardware-accelerated WebView hosting whichever of the two backends
 * [MapConfig.backend] selects (see `MapBackend` for what each one means).
 * Clock and speed overlays are placed by the parent on top of this surface.
 */
@Composable
internal fun MapPanel(
    location: Location?,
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
    // The route line the OSM map draws, in travel order; null draws none.
    routeLine: List<RoutePoint>? = null,
    // The other routes on the open choice card, drawn thin under the route.
    alternativeLines: List<List<RoutePoint>> = emptyList(),
    // Where the live map draws the vehicle instead of at the fix: the point of
    // the route line it drives along, stamped with its fix; null draws it at
    // the fix.
    vehiclePosition: OnLinePoint? = null,
    // A point picked by a long press on the OSM map; null ignores long presses.
    onLongPress: ((RoutePoint) -> Unit)? = null,
    // The route overview the OSM map shows while the choice card is open, and
    // whether the page reports it shown; null shows none.
    routeOverview: RouteOverviewRequest? = null,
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
        if (location != null) {
            mapSurface?.invoke(location, mapConfig) ?: WebMapView(
                location = location,
                mapConfig = mapConfig,
                onTap = onTap,
                modifier = Modifier.fillMaxSize(),
                recenterNonce = recenterNonce,
                online = online,
                onFollowChange = onFollowChange,
                onBearingChange = onBearingChange,
                onOpenLicenses = onOpenLicenses,
                attributionBottomInset = attributionBottomInset,
                routeLine = routeLine,
                alternativeLines = alternativeLines,
                vehiclePosition = vehiclePosition,
                onLongPress = onLongPress,
                routeOverview = routeOverview,
                onOverviewChange = onOverviewChange,
                onTakesOverviewChange = onTakesOverviewChange,
            )
        } else {
            ExposedMapRegion(mapConfig = mapConfig) {
                Fallback()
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

internal fun Location.carriedBearing(holder: FloatArray): Float =
    if (hasBearing() && bearing != 0f) {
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
    // attribution control (see showsNativeAttribution in WebMapView.kt); Google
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

/**
 * Re-evaluate [location] freshness on a 1 s tick so the marker can grey out when
 * fixes stop arriving (a tunnel): the location flow forwards each fix verbatim
 * and never emits null on signal loss, so a stale fix would otherwise read as
 * live forever. A new fix restarts the tick (the key changes) and re-greens the
 * marker. Once stale, the loop stops — nothing changes until the next fix.
 */
@Composable
internal fun rememberLocationFresh(location: Location): Boolean =
    produceState(initialValue = true, location) {
        while (true) {
            value = location.isFresh(SystemClock.elapsedRealtimeNanos())
            if (!value) break
            delay(1_000L)
        }
    }.value

@Composable
internal fun Fallback(modifier: Modifier = Modifier) =
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FemtoIcon(
            imageVector = Lucide.MapPinOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp),
        )
        Text(
            text = stringResource(R.string.map_unavailable),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            text = stringResource(R.string.map_permission_cta),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
