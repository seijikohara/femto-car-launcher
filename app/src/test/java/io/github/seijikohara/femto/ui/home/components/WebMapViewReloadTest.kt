package io.github.seijikohara.femto.ui.home.components

import android.location.Location
import android.os.Looper
import android.view.View
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.seijikohara.femto.BuildConfig
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.MapColorScheme
import io.github.seijikohara.femto.data.display.MapStyleSetting
import io.github.seijikohara.femto.data.map.MapRuntimeSignals
import io.github.seijikohara.femto.testfixtures.FIRST_STYLE_URL
import io.github.seijikohara.femto.testfixtures.FakeLifecycleOwner
import io.github.seijikohara.femto.testfixtures.GoogleAuthFailureDetail
import io.github.seijikohara.femto.testfixtures.GoogleMapsTestConfig
import io.github.seijikohara.femto.testfixtures.NoWebglDetail
import io.github.seijikohara.femto.testfixtures.OVERRIDE_TILE_HOST
import io.github.seijikohara.femto.testfixtures.SECOND_STYLE_URL
import io.github.seijikohara.femto.testfixtures.TEST_FRAME_MS
import io.github.seijikohara.femto.testfixtures.TileHostUnreachableDetail
import io.github.seijikohara.femto.testfixtures.customStyleConfig
import io.github.seijikohara.femto.testfixtures.endIdle
import io.github.seijikohara.femto.testfixtures.mapPages
import io.github.seijikohara.femto.testfixtures.reportPageLoaded
import io.github.seijikohara.femto.testfixtures.sendMapEvent
import io.github.seijikohara.femto.testfixtures.settleMapPage
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.testfixtures.styleLoadRejectedDetail
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * Wiring tests for [WebMapView]'s reload schedule: a failed page reloads on
 * the backoff while the launcher is visible, never while it is hidden, and
 * once at once on its return; an offline->online edge that arrives while
 * hidden reloads on the return too; the OSM page's first tile restarts the
 * backoff; every page draws through its own hardware layer. The page is the
 * real WebMapView over a Robolectric WebView: an event arrives through the
 * registered `femtoBridge` the way the page sends it, the failure notice
 * replaces the WebView, and a reload shows as a new WebView instance.
 */
@RunWith(RobolectricTestRunner::class)
class WebMapViewReloadTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val host = FakeLifecycleOwner()
    private val online = mutableStateOf(true)
    private val mapConfig = mutableStateOf(MapConfig())

    @Test fun `a network failure while visible reloads after the backoff`() {
        showMap()
        val first = page()
        reportFatal(TileHostUnreachableDetail)
        assertEquals(0, pages().size, "the notice replaces the failed page")
        advanceBy(liveReloadRetryDelayMs(0) - MARGIN_MS)
        assertEquals(0, pages().size)
        advanceBy(2 * MARGIN_MS)
        assertNotSame(first, page())
    }

    @Test fun `a network failure keeps reloading past the bounded budget while offline`() {
        // Offline throughout: the bounded budget and its `online` gate would
        // have stopped this ladder after six tries, or never started it.
        showMap(onlineAtStart = false)
        repeat(MAX_LIVE_RELOAD_RETRIES + 2) { attempt ->
            reportFatal(TileHostUnreachableDetail)
            advanceBy(liveReloadRetryDelayMs(attempt) - MARGIN_MS)
            assertEquals(0, pages().size, "attempt $attempt waits out its delay")
            advanceBy(2 * MARGIN_MS)
            assertEquals(1, pages().size, "attempt $attempt reloads")
        }
    }

    @Test fun `a hidden launcher holds the retry and reloads at once on its return`() {
        showMap()
        reportFatal(TileHostUnreachableDetail)
        setLifecycle(Lifecycle.State.CREATED)
        advanceBy(TEN_MINUTES_MS)
        assertEquals(0, pages().size, "no reload while hidden")
        setLifecycle(Lifecycle.State.RESUMED)
        val returned = page()
        advanceBy(liveReloadRetryDelayMs(0) - MARGIN_MS)
        assertSame(returned, page(), "exactly one reload on the return")
    }

    @Test fun `the return reload counts as a retry and the backoff resumes`() {
        showMap()
        reportFatal(TileHostUnreachableDetail)
        setLifecycle(Lifecycle.State.CREATED)
        advanceBy(TEN_MINUTES_MS)
        setLifecycle(Lifecycle.State.RESUMED)
        reportFatal(TileHostUnreachableDetail)
        advanceBy(liveReloadRetryDelayMs(1) - MARGIN_MS)
        assertEquals(0, pages().size)
        advanceBy(2 * MARGIN_MS)
        assertEquals(1, pages().size)
    }

    // The backoff delay is not frame-bound: it can run out after the hide and
    // before any composition has seen it.
    @Test fun `a backoff that runs out just after the hide waits for the return`() {
        showMap()
        // The backoff starts in the frame that composes the fatal, one frame on.
        val backoffEnds = rule.mainClock.currentTime + TEST_FRAME_MS + liveReloadRetryDelayMs(0)
        reportFatal(TileHostUnreachableDetail)
        rule.mainClock.advanceTimeBy(
            backoffEnds - HALF_FRAME_MS - rule.mainClock.currentTime,
            ignoreFrameDuration = true,
        )
        host.moveTo(Lifecycle.State.CREATED)
        rule.mainClock.advanceTimeBy(TEST_FRAME_MS, ignoreFrameDuration = true)
        settle()
        advanceBy(TEN_MINUTES_MS)
        assertEquals(0, pages().size, "no reload while hidden")
        setLifecycle(Lifecycle.State.RESUMED)
        assertEquals(1, pages().size, "one reload on the return")
    }

    @Test fun `a failure reported while hidden reloads on the return, not before`() {
        showMap()
        setLifecycle(Lifecycle.State.CREATED)
        // The page's own grace timer can fire behind another app.
        reportFatal(TileHostUnreachableDetail)
        advanceBy(TEN_MINUTES_MS)
        assertEquals(0, pages().size)
        setLifecycle(Lifecycle.State.RESUMED)
        val returned = page()
        advanceBy(liveReloadRetryDelayMs(0) - MARGIN_MS)
        assertSame(returned, page(), "exactly one reload on the return")
    }

    @Test fun `a reconnect while visible reloads at once`() {
        showMap(onlineAtStart = false)
        val first = page()
        markLoaded(first)
        setOnline(true)
        assertNotSame(first, page())
    }

    @Test fun `a reconnect while hidden reloads on the return, not before`() {
        showMap(onlineAtStart = false)
        val first = page()
        markLoaded(first)
        setLifecycle(Lifecycle.State.CREATED)
        setOnline(true)
        advanceBy(TEN_MINUTES_MS)
        assertSame(first, page(), "no reload while hidden")
        setLifecycle(Lifecycle.State.RESUMED)
        assertNotSame(first, page())
    }

    @Test fun `a reconnect lost again before the return does not reload`() {
        showMap(onlineAtStart = false)
        val first = page()
        setLifecycle(Lifecycle.State.CREATED)
        setOnline(true)
        setOnline(false)
        setLifecycle(Lifecycle.State.RESUMED)
        assertSame(first, page())
    }

    // A launcher hidden while offline comes back to a network that returned
    // meanwhile: the fresh reading and the return land before one frame, and
    // the return reload already runs on that network, so the offline->online
    // edge the same return brings must not reload it again.
    @Test fun `a return to a restored network reloads the failed page once`() {
        showMap(onlineAtStart = false)
        reportFatal(TileHostUnreachableDetail)
        setLifecycle(Lifecycle.State.CREATED)
        advanceBy(TEN_MINUTES_MS)
        returnWith(online = true)
        assertEquals(1, pagesOver(RETURN_FRAMES).size, "one page built at the return")
    }

    @Test fun `a return-reloaded page that fails again still reloads at once on a reconnect`() {
        showMap(onlineAtStart = false)
        reportFatal(TileHostUnreachableDetail)
        setLifecycle(Lifecycle.State.CREATED)
        setLifecycle(Lifecycle.State.RESUMED)
        reportFatal(TileHostUnreachableDetail)
        assertEquals(0, pages().size)
        setOnline(true)
        assertEquals(1, pages().size, "the reconnect reloads the failed page at once")
    }

    // After a long outage the backoff sits at its cap; the page's data coming
    // back must bring the next, unrelated failure down to the first step.
    @Test fun `a first tile restarts the backoff`() {
        showMap()
        failPages(OUTAGE_STEPS)
        reportTile()
        reportFatal(TileHostUnreachableDetail)
        advanceBy(liveReloadRetryDelayMs(0) - MARGIN_MS)
        assertEquals(0, pages().size)
        advanceBy(2 * MARGIN_MS)
        assertEquals(1, pages().size, "the failure after the data came back reloads on the first step")
    }

    // The page's own no-tile fatal can land a frame before its first tile: the
    // notice already stands, so that tile must neither restart the backoff nor
    // clear the failure on record.
    @Test fun `a first tile right behind the page's own fatal changes nothing`() {
        showMap()
        failPages(1)
        send("fatal", TileHostUnreachableDetail)
        send("tile", "openmaptiles")
        settle()
        assertEquals(
            TileHostUnreachableDetail,
            MapRuntimeSignals.lastFailureOrNull()?.detail,
            "the failure stays on record",
        )
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        assertEquals(0, pages().size, "the backoff kept its step")
        advanceBy(liveReloadRetryDelayMs(1) - liveReloadRetryDelayMs(0))
        assertEquals(1, pages().size)
    }

    // A page a reload replaced can still deliver a late event; like its late
    // fatal, it must never act on its successor.
    @Test fun `a first tile from a replaced page leaves the backoff alone`() {
        showMap()
        val replaced = page()
        reportFatal(TileHostUnreachableDetail)
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        reportTile(page = replaced)
        reportFatal(TileHostUnreachableDetail)
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        assertEquals(0, pages().size, "the backoff kept its second step")
        advanceBy(liveReloadRetryDelayMs(1) - liveReloadRetryDelayMs(0))
        assertEquals(1, pages().size)
    }

    // Google's tile events can fire on a page that then reports a rejected
    // key; a reset there would turn the bounded, billed retries into an
    // endless billed loop.
    @Test fun `a tile from a Google page leaves the backoff alone`() {
        showMap(config = GoogleMapsTestConfig)
        reportFatal(GoogleAuthFailureDetail)
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        reportTile()
        reportFatal(GoogleAuthFailureDetail)
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        assertEquals(0, pages().size, "the billed retries kept their count")
        advanceBy(liveReloadRetryDelayMs(1) - liveReloadRetryDelayMs(0))
        assertEquals(1, pages().size)
    }

    // Two hosts: a retry moved to the second; the success signal restarts the
    // backoff step but must not send the next reload back to the host that
    // page holds.
    @Test fun `a first tile restarts the backoff but keeps the tile host rotation`() {
        showMap(config = MapConfig(tileHostOverride = OVERRIDE_TILE_HOST))
        val hosts = mapTileHosts(OVERRIDE_TILE_HOST, BuildConfig.MAP_TILE_HOST)
        assertEquals(2, hosts.size, "the override and the build default")
        assertEquals(hosts[0], tileHostOf(page()))
        failPages(1)
        assertEquals(hosts[1], tileHostOf(page()))
        reportTile()
        reportFatal(TileHostUnreachableDetail)
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        assertEquals(hosts[0], tileHostOf(page()), "the next reload moves on from the host that failed")
    }

    // OSM sends `ready` once its style has loaded, which a page without data
    // does too, so only the first tile may clear the diagnostics' record.
    @Test fun `an OSM ready leaves the diagnostics' last failure standing`() {
        showMap()
        reportFatal(TileHostUnreachableDetail)
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        reportReady()
        assertEquals(TileHostUnreachableDetail, MapRuntimeSignals.lastFailureOrNull()?.detail)
    }

    // A Google page a reload replaced can still deliver its `ready`; it says
    // nothing about the page on screen, whose failure must stay on record.
    @Test fun `a late Google ready from a replaced page leaves the last failure on record`() {
        showMap(config = GoogleMapsTestConfig)
        val replaced = page()
        reportFatal(GoogleAuthFailureDetail)
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        reportFatal(TileHostUnreachableDetail)
        report("ready", "test renderer", page = replaced)
        assertEquals(TileHostUnreachableDetail, MapRuntimeSignals.lastFailureOrNull()?.detail)
    }

    @Test fun `a Google ready right behind the page's own fatal leaves the last failure on record`() {
        showMap(config = GoogleMapsTestConfig)
        send("fatal", GoogleAuthFailureDetail)
        send("ready", "test renderer")
        settle()
        assertEquals(GoogleAuthFailureDetail, MapRuntimeSignals.lastFailureOrNull()?.detail)
    }

    @Test fun `a first tile clears the diagnostics' last failure`() {
        showMap()
        reportFatal(TileHostUnreachableDetail)
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        reportTile()
        assertNull(MapRuntimeSignals.lastFailureOrNull())
    }

    // The Google page's `ready` is its first `tilesloaded`: tiles, not a style.
    @Test fun `a Google ready still clears the diagnostics' last failure`() {
        showMap(config = GoogleMapsTestConfig)
        reportFatal(GoogleAuthFailureDetail)
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        reportReady()
        assertNull(MapRuntimeSignals.lastFailureOrNull())
    }

    // The Google page's `lens` is diagnostics only, filed under the token the
    // host took when it built that page: the page on screen's report shows,
    // and a page a reload replaced cannot overwrite it, even reporting last.
    @Test fun `a replaced Google page's late lens report leaves the page on screen's standing`() {
        showMap(config = GoogleMapsTestConfig)
        val replaced = page()
        report("lens", "measured,source=webgl,fovy=27.3", page = replaced)
        assertEquals(MapRuntimeSignals.LensStatus.MEASURED, MapRuntimeSignals.googleLensOrNull()?.status)
        reportFatal(GoogleAuthFailureDetail)
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        assertNotSame(replaced, page())
        // The new page has not reported yet: nothing of the old page shows.
        assertNull(MapRuntimeSignals.googleLensOrNull())
        report("lens", "unused")
        report("lens", "measured,source=webgl,fovy=27.3", page = replaced)
        assertEquals(MapRuntimeSignals.LensStatus.UNUSED, MapRuntimeSignals.googleLensOrNull()?.status)
    }

    // A rebuild behind another app loads a page no one sees, and a rebuilt
    // page killed there again would trip the crash-loop give-up unwatched.
    @Test fun `a renderer death while hidden rebuilds on the return, not before`() {
        showMap()
        val dead = page()
        setLifecycle(Lifecycle.State.CREATED)
        killRenderer(dead)
        advanceBy(TEN_MINUTES_MS)
        assertEquals(0, pages().size, "no rebuild while hidden")
        setLifecycle(Lifecycle.State.RESUMED)
        assertNotSame(dead, page(), "one rebuild on the return")
    }

    // Why the page needs the layer is documented at the setLayerType call in
    // createLiveMapWebView (#456); a rebuilt page comes from the same factory and must keep it.
    @Test fun `every page, a rebuilt one included, draws through its own hardware layer`() {
        showMap()
        val first = page()
        assertEquals(View.LAYER_TYPE_HARDWARE, first.layerType)
        killRenderer(first)
        assertNotSame(first, page(), "the death rebuilds the page")
        assertEquals(View.LAYER_TYPE_HARDWARE, page().layerType)
    }

    // A lone kill behind another app is the system reclaiming memory, and
    // nothing rebuilds while hidden, so it cannot be part of a crash loop.
    @Test fun `a renderer kill while hidden does not count toward the give-up`() {
        showMap()
        killRenderer(page())
        setLifecycle(Lifecycle.State.CREATED)
        killRenderer(page())
        setLifecycle(Lifecycle.State.RESUMED)
        assertEquals(1, pages().size, "the map is rebuilt, not given up")
    }

    @Test fun `a Google light-dark flip while visible rebuilds at once`() {
        showMap(config = GoogleMapsTestConfig.copy(style = MapStyleSetting.LIGHT))
        val light = page()
        setMapConfig(GoogleMapsTestConfig.copy(style = MapStyleSetting.DARK))
        assertNotSame(light, page())
        assertEquals("DARK", colorSchemeOf(page()))
    }

    // Google fixes its colour scheme at construction, so a flip rebuilds the
    // page: a billed map load, which must wait until someone can see it.
    @Test fun `a Google light-dark flip while hidden rebuilds on the return, not before`() {
        showMap(config = GoogleMapsTestConfig.copy(style = MapStyleSetting.LIGHT))
        val light = page()
        setLifecycle(Lifecycle.State.CREATED)
        setMapConfig(GoogleMapsTestConfig.copy(style = MapStyleSetting.DARK))
        advanceBy(TEN_MINUTES_MS)
        assertSame(light, page(), "no rebuild while hidden")
        setLifecycle(Lifecycle.State.RESUMED)
        assertNotSame(light, page(), "one rebuild on the return")
        assertEquals("DARK", colorSchemeOf(page()))
    }

    // A page rebuilt at the return is still loading on the network the launcher
    // came back to: the offline->online edge the same return brings must not
    // reload it again (on Google, a second billed load).
    @Test fun `a return to a restored network builds the renderer rebuild once`() {
        showMap(onlineAtStart = false)
        setLifecycle(Lifecycle.State.CREATED)
        killRenderer(page())
        returnWith(online = true)
        assertEquals(1, pagesOver(RETURN_FRAMES).size, "one page built at the return")
    }

    @Test fun `a return to a restored network builds the Google light-dark rebuild once`() {
        showMap(onlineAtStart = false, config = GoogleMapsTestConfig.copy(style = MapStyleSetting.LIGHT))
        setLifecycle(Lifecycle.State.CREATED)
        setMapConfig(GoogleMapsTestConfig.copy(style = MapStyleSetting.DARK))
        returnWith(online = true)
        assertEquals(1, pagesOver(RETURN_FRAMES).size, "one page built at the return")
    }

    // The fresh reading can land frames after the return (the upstream
    // restarts after a long hide): the flip's page is still loading on the
    // restored network then, so the edge must not build a second one.
    @Test fun `a late reading after a Google light-dark rebuild at the return builds one page`() {
        showMap(onlineAtStart = false, config = GoogleMapsTestConfig.copy(style = MapStyleSetting.LIGHT))
        setLifecycle(Lifecycle.State.CREATED)
        setMapConfig(GoogleMapsTestConfig.copy(style = MapStyleSetting.DARK))
        returnWith(online = false)
        val beforeReading = pagesOver(2)
        online.value = true
        val afterReading = pagesOver(RETURN_FRAMES)
        assertEquals(1, (beforeReading + afterReading).size, "one page built at the return")
    }

    // A loading page already fetches on the network as it is now: the edge
    // reloads nothing, yet starts the backoff short and keeps the rotation.
    @Test fun `a reconnect reaching a loading page restarts the backoff and keeps the host rotation`() {
        showMap(config = MapConfig(tileHostOverride = OVERRIDE_TILE_HOST))
        val hosts = mapTileHosts(OVERRIDE_TILE_HOST, BuildConfig.MAP_TILE_HOST)
        failPages(1)
        val loading = page()
        assertEquals(hosts[1], tileHostOf(loading))
        setOnline(false)
        setOnline(true)
        assertSame(loading, page(), "the loading page is kept")
        reportFatal(TileHostUnreachableDetail)
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        assertEquals(1, pages().size, "the backoff restarted at its first step")
        assertEquals(hosts[0], tileHostOf(page()), "the rotation moved on from the kept page")
    }

    @Test fun `a renderer give-up lifts on a return once the settle period has passed`() {
        showMap()
        killRenderer(page())
        killRenderer(page())
        assertEquals(0, pages().size, "a second death inside the window gives up")
        setLifecycle(Lifecycle.State.CREATED)
        advanceSystemClock(RENDERER_GIVE_UP_SETTLE_MS - MARGIN_MS)
        setLifecycle(Lifecycle.State.RESUMED)
        assertEquals(0, pages().size, "a return before the settle period keeps the notice")
        setLifecycle(Lifecycle.State.CREATED)
        advanceSystemClock(2 * MARGIN_MS)
        setLifecycle(Lifecycle.State.RESUMED)
        assertEquals(1, pages().size, "a return after it rebuilds the map")
    }

    @Test fun `a return to a restored network builds the lifted give-up's page once`() {
        showMap(onlineAtStart = false)
        killRenderer(page())
        killRenderer(page())
        setLifecycle(Lifecycle.State.CREATED)
        advanceSystemClock(RENDERER_GIVE_UP_SETTLE_MS + MARGIN_MS)
        returnWith(online = true)
        assertEquals(1, pagesOver(RETURN_FRAMES).size, "one page built at the return")
    }

    @Test fun `a renderer give-up stays while the launcher stays on screen`() {
        showMap()
        killRenderer(page())
        killRenderer(page())
        advanceSystemClock(RENDERER_GIVE_UP_SETTLE_MS + MARGIN_MS)
        assertEquals(0, pages().size, "only a person's action lifts it")
    }

    // Why the renderer died is for the log; a debug build showed it as a raw
    // line under the hint.
    @Test fun `a renderer give-up keeps the death's raw reason off the notice`() {
        showMap()
        killRenderer(page())
        killRenderer(page())
        rule.onNodeWithText(stringRes(R.string.map_live_renderer_gone)).assertExists()
        rule.onNodeWithText(RAW_CRASH_REASON).assertDoesNotExist()
    }

    @Test fun `the notice's Reload rebuilds the map that gave up`() {
        showMap()
        killRenderer(page())
        killRenderer(page())
        tapReload()
        assertEquals(1, pages().size)
        rule.endIdle()
    }

    // The Reload forgets the deaths that stopped the map: one more death is a
    // lone death again, which rebuilds the map instead of stopping it.
    @Test fun `a death after the notice's Reload rebuilds the map instead of stopping it`() {
        showMap()
        killRenderer(page())
        killRenderer(page())
        tapReload()
        killRenderer(page())
        assertEquals(1, pages().size)
        rule.endIdle()
    }

    @Test fun `the notice's Reload holds the automotive tap floor`() {
        showMap()
        killRenderer(page())
        killRenderer(page())
        rule.onNodeWithText(stringRes(R.string.map_live_reload)).assertHeightIsAtLeast(FemtoDimens.MinTouchTarget)
    }

    // The automatic retries of a map that can't start are bounded; once they
    // are spent, only the notice's Reload brings the page back on screen, and
    // the page it loads gets a fresh budget of its own.
    @Test fun `the Reload of a map that can't start reloads it with its retries started over`() {
        showMap()
        repeat(MAX_LIVE_RELOAD_RETRIES) { attempt ->
            reportFatal(NoWebglDetail)
            advanceBy(liveReloadRetryDelayMs(attempt) + MARGIN_MS)
        }
        reportFatal(NoWebglDetail)
        advanceBy(TEN_MINUTES_MS)
        assertEquals(0, pages().size, "the retries are spent")
        tapReload()
        assertEquals(1, pages().size, "the Reload loads the page")
        reportFatal(NoWebglDetail)
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        assertEquals(1, pages().size, "the next failure retries on the first step")
        rule.endIdle()
    }

    // The Reload stands while retries remain too, and starts the host rotation
    // over: the page it loads reads the override first.
    @Test fun `the Reload of a map that can't start loads from the first tile host`() {
        showMap(config = MapConfig(tileHostOverride = OVERRIDE_TILE_HOST))
        val hosts = mapTileHosts(OVERRIDE_TILE_HOST, BuildConfig.MAP_TILE_HOST)
        reportFatal(NoWebglDetail)
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        assertEquals(hosts[1], tileHostOf(page()), "the retry moved on to the next host")
        reportFatal(NoWebglDetail)
        tapReload()
        assertEquals(hosts[0], tileHostOf(page()))
        rule.endIdle()
    }

    // A Google page load is billed, and a failed Google page has its own notice.
    @Test fun `a failed Google page offers no Reload`() {
        showMap(config = GoogleMapsTestConfig)
        reportFatal(GoogleAuthFailureDetail)
        rule.onNodeWithText(stringRes(R.string.map_googlemaps_failed)).assertExists()
        rule.onNodeWithText(stringRes(R.string.map_live_reload)).assertDoesNotExist()
    }

    @Test fun `a new map provider lifts a renderer give-up`() {
        showMap()
        killRenderer(page())
        killRenderer(page())
        setMapConfig(GoogleMapsTestConfig)
        assertEquals(1, pages().size)
    }

    @Test fun `a new map style lifts a renderer give-up`() {
        showMap(config = MapConfig(style = MapStyleSetting.LIGHT))
        killRenderer(page())
        killRenderer(page())
        setMapConfig(MapConfig(style = MapStyleSetting.DARK))
        assertEquals(1, pages().size)
    }

    // A custom style changes inside the live page, while the failure state
    // re-keys on its URL: the page's fatal must reach the new state.
    @Test fun `a refused custom style after its URL changed on a live page shows the notice`() {
        showMap(config = customStyleConfig(FIRST_STYLE_URL))
        val live = page()
        setMapConfig(customStyleConfig(SECOND_STYLE_URL))
        assertSame(live, page(), "the new style loads in the live page")
        reportFatal(styleLoadRejectedDetail(SECOND_STYLE_URL))
        assertEquals(0, pages().size, "the notice replaces the page")
        rule.onNodeWithText(rule.activity.getString(R.string.map_custom_style_failed)).assertExists()
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        assertEquals(1, pages().size, "and the retry reloads it")
    }

    @Test fun `a refused custom style after a flip onto it on a live page shows the notice`() {
        val config = customStyleConfig(FIRST_STYLE_URL).copy(schemeLight = MapColorScheme.ACCENT)
        showMap(config = config.copy(style = MapStyleSetting.LIGHT))
        val live = page()
        setMapConfig(config.copy(style = MapStyleSetting.DARK))
        assertSame(live, page(), "the flip restyles the live page")
        reportFatal(styleLoadRejectedDetail(FIRST_STYLE_URL))
        assertEquals(0, pages().size, "the notice replaces the page")
    }

    // A custom style saved for OSM is not the Google page's state: a flip onto
    // or off it must leave a failed Google page alone while hidden, where a
    // fresh page would be a billed map load no one sees.
    @Test fun `a flip across a saved OSM custom style leaves a failed Google page alone while hidden`() {
        val config =
            GoogleMapsTestConfig.copy(
                style = MapStyleSetting.LIGHT,
                schemeLight = MapColorScheme.CUSTOM,
                customStyleUrl = FIRST_STYLE_URL,
            )
        showMap(config = config)
        reportFatal(GoogleAuthFailureDetail)
        setLifecycle(Lifecycle.State.CREATED)
        setMapConfig(config.copy(style = MapStyleSetting.DARK))
        advanceBy(TEN_MINUTES_MS)
        assertEquals(0, pages().size, "no page while hidden")
        setLifecycle(Lifecycle.State.RESUMED)
        val returned = page()
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        assertSame(returned, page(), "exactly one page on the return")
    }

    @Test fun `a late fatal from a replaced page leaves its successor alone`() {
        showMap()
        val replaced = page()
        reportFatal(TileHostUnreachableDetail)
        advanceBy(liveReloadRetryDelayMs(0) + MARGIN_MS)
        val successor = page()
        reportFatal(TileHostUnreachableDetail, page = replaced)
        assertSame(successor, page())
    }

    private fun showMap(
        onlineAtStart: Boolean = true,
        config: MapConfig = MapConfig(),
    ) {
        online.value = onlineAtStart
        mapConfig.value = config
        host.moveTo(Lifecycle.State.RESUMED)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides host) {
                FemtoTheme {
                    WebMapView(
                        location = Location("test"),
                        mapConfig = mapConfig.value,
                        onTap = {},
                        online = online.value,
                    )
                }
            }
        }
        settle()
    }

    private fun pages(): List<WebView> = rule.activity.mapPages()

    private fun page(): WebView = pages().single()

    // The bridge object the host registered on [page], as the page script
    // reaches it.
    private fun bridgeOf(page: WebView): Any = shadowOf(page).getJavascriptInterface("femtoBridge")

    // An event as the page sends it: through the bridge of [page], the one on
    // screen unless a test replays a page a reload replaced.
    private fun report(
        kind: String,
        detail: String,
        page: WebView = page(),
    ) {
        send(kind, detail, page)
        settle()
    }

    // [report] without the frames after it, for events the page sends back to
    // back, before the host has composed anything in between.
    private fun send(
        kind: String,
        detail: String,
        page: WebView = page(),
    ) = page.sendMapEvent(kind, detail)

    private fun reportFatal(
        detail: String,
        page: WebView = page(),
    ) = report("fatal", detail, page)

    // The OSM page's success signal: the first tile of its style.
    private fun reportTile(page: WebView = page()) = report("tile", "openmaptiles", page)

    private fun reportReady() = report("ready", "test renderer")

    // Fails [steps] pages in a row, each reloaded once its backoff step passes.
    private fun failPages(steps: Int) =
        repeat(steps) { attempt ->
            reportFatal(TileHostUnreachableDetail)
            advanceBy(liveReloadRetryDelayMs(attempt) + MARGIN_MS)
        }

    // The tile host [page] loads with, read through its bridge getter.
    private fun tileHostOf(page: WebView): String = bridgeGetter(page, "tileHost")

    // The colour scheme a Google [page] is built with, read the same way.
    private fun colorSchemeOf(page: WebView): String = bridgeGetter(page, "googleMapsColorScheme")

    private fun bridgeGetter(
        page: WebView,
        name: String,
    ): String {
        val bridge = bridgeOf(page)
        return bridge.javaClass.getMethod(name).invoke(bridge) as String
    }

    // A renderer death as the platform reports it, through the page's client.
    private fun killRenderer(page: WebView) {
        // Reached past onRenderProcessGone, whose detail object apps may not
        // construct.
        (shadowOf(page).webViewClient as LiveMapWebViewClient).onRendererGone(page, crashed = true)
        settle()
    }

    // A tap on the notice's Reload, and the frames it starts.
    private fun tapReload() {
        rule.onNodeWithText(stringRes(R.string.map_live_reload)).performClick()
        settle()
    }

    // The clock renderer containment reads (SystemClock); the compose test
    // clock does not move it.
    private fun advanceSystemClock(ms: Long) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
        settle()
    }

    private fun setMapConfig(config: MapConfig) {
        mapConfig.value = config
        settle()
    }

    private fun setLifecycle(state: Lifecycle.State) {
        host.moveTo(state)
        settle()
    }

    // Returns to the launcher as a device does: the connectivity reading the
    // dashboard collects again on ON_START and the return itself both land
    // before the first frame composes either.
    private fun returnWith(online: Boolean) {
        this.online.value = online
        host.moveTo(Lifecycle.State.RESUMED)
    }

    // Every page on screen over [frames] frames, one frame at a time, so a page
    // built and replaced inside one settle still counts.
    private fun pagesOver(frames: Int): Set<WebView> =
        (1..frames)
            .flatMap {
                shadowOf(Looper.getMainLooper()).idle()
                rule.mainClock.advanceTimeByFrame()
                shadowOf(Looper.getMainLooper()).idle()
                pages()
            }.toSet()

    // The page script has run (onPageFinished), which Robolectric's WebView
    // never reports by itself.
    private fun markLoaded(page: WebView) {
        page.reportPageLoaded()
        settle()
    }

    private fun setOnline(value: Boolean) {
        online.value = value
        settle()
    }

    private fun advanceBy(ms: Long) {
        rule.mainClock.advanceTimeBy(ms)
        settle()
    }

    private fun settle() = rule.settleMapPage()
}

// Enough failed pages in a row to put the backoff at its cap.
private const val OUTAGE_STEPS = 5
private const val TEN_MINUTES_MS = 10 * 60_000L

// Wide enough to cover the frames each settle() runs, far below any backoff step.
private const val MARGIN_MS = 500L

// Frames enough for a return's effects and the reloads they start to settle.
private const val RETURN_FRAMES = 10

// Half the compose test clock's frame.
private const val HALF_FRAME_MS = TEST_FRAME_MS / 2

// What WebMapView logs for a renderer that crashed (killRenderer's death).
private const val RAW_CRASH_REASON = "renderer crashed"
