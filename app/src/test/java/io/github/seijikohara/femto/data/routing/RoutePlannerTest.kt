package io.github.seijikohara.femto.data.routing

import io.github.seijikohara.femto.testfixtures.FakeRouteDestination
import io.github.seijikohara.femto.testfixtures.FakeRouteEngine
import io.github.seijikohara.femto.testfixtures.FakeRouteOrigin
import io.github.seijikohara.femto.testfixtures.FakeRoutingProfileBytes
import io.github.seijikohara.femto.testfixtures.RoutingFixture
import io.github.seijikohara.femto.testfixtures.fakeEngineTrack
import io.github.seijikohara.femto.testfixtures.fakeRoute
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoutePlannerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `a tile that is not installed is named before the engine runs`() =
        runTest {
            val engine = FakeRouteEngine()

            val result = planner(engine).route(FakeRouteOrigin, FakeRouteDestination)

            assertEquals(RouteResult.MissingTiles(listOf("E130_N30")), result)
            assertEquals(emptyList(), engine.requests)
        }

    @Test
    fun `a tile the server has no data for is not missing`() =
        runTest {
            fixture().noDataRecord("E130_N30")

            val result = planner(FakeRouteEngine(outcome = TRACK)).route(FakeRouteOrigin, FakeRouteDestination)

            assertEquals(RouteResult.Found(ROUTE), result)
        }

    // The mid-Atlantic case: the precheck lets the tile through, and BRouter then cannot open it.
    @Test
    fun `a point on a tile without data has no road data`() =
        runTest {
            fixture().noDataRecord("E130_N30")
            val engine = FakeRouteEngine(outcome = EngineOutcome.Error("datafile E130_N30.rd5 not found"))

            val result = planner(engine).route(FakeRouteOrigin, FakeRouteDestination)

            assertEquals(RouteResult.NoRoadData, result)
        }

    @Test
    fun `a tile the engine could not open is missing when nothing says it has no data`() =
        runTest {
            fixture().installTile("E130_N30")
            val engine = FakeRouteEngine(outcome = EngineOutcome.Error("datafile E135_N30.rd5 not found"))

            val result = planner(engine).route(FakeRouteOrigin, FakeRouteDestination)

            assertEquals(RouteResult.MissingTiles(listOf("E135_N30")), result)
        }

    @Test
    fun `a track without a line is a failed search`() =
        runTest {
            fixture().installTile("E130_N30")
            val engine = FakeRouteEngine(outcome = TRACK.copy(positions = TRACK.positions.take(1)))

            val result = planner(engine).route(FakeRouteOrigin, FakeRouteDestination)

            assertTrue(result is RouteResult.Failed, "was $result")
        }

    @Test
    fun `the engine reads the copied profile, the segment directory and the two points`() =
        runTest {
            fixture().installTile("E130_N30")
            val engine = FakeRouteEngine(outcome = TRACK)

            planner(engine).route(FakeRouteOrigin, FakeRouteDestination)

            val request = engine.requests.single()
            assertEquals(File(fixture().profilesDir, CAR_PROFILE), request.profile)
            assertEquals(PROFILE_BYTES.decodeToString(), request.profile.readText())
            assertEquals(PROFILE_BYTES.decodeToString(), File(fixture().profilesDir, "lookups.dat").readText())
            assertEquals(File(tempFolder.root, "routing/segments"), request.segmentDir)
            assertEquals(FakeRouteOrigin to FakeRouteDestination, request.origin to request.destination)
            assertEquals(listOf(ROUTE_TIME_LIMIT_MS), engine.timeLimits)
        }

    @Test
    fun `a profile that cannot be copied is a failed search`() =
        runTest {
            fixture().installTile("E130_N30")
            val engine = FakeRouteEngine(outcome = TRACK)
            val profiles = RoutingProfileFiles(fixture().profilesDir) { throw IOException("asset missing") }

            val result = planner(engine, profiles = profiles).route(FakeRouteOrigin, FakeRouteDestination)

            assertEquals(RouteResult.Failed("asset missing"), result)
            assertEquals(emptyList(), engine.requests)
        }

    // The engine blocks a real thread here, so its time limit runs on that dispatcher in real time.
    @Test
    fun `a search past the time limit terminates the engine`() =
        runTest {
            fixture().installTile("E130_N30")
            val engine = FakeRouteEngine(holdsUntilTerminated = true)

            val result =
                planner(engine, engineDispatcher = Dispatchers.Default, timeLimitMs = SHORT_LIMIT_MS)
                    .route(FakeRouteOrigin, FakeRouteDestination)

            assertEquals(RouteResult.TimedOut, result)
            assertTrue(engine.terminated)
        }

    @Test
    fun `a cancelled caller terminates the engine`() =
        runTest {
            fixture().installTile("E130_N30")
            val engine = FakeRouteEngine(holdsUntilTerminated = true)
            val planner = planner(engine, engineDispatcher = Dispatchers.Default)
            val search = launch { planner.route(FakeRouteOrigin, FakeRouteDestination) }
            engine.started.await()

            search.cancelAndJoin()

            assertTrue(engine.terminated)
        }

    @Test
    fun `no route has run before the first one`() =
        runTest {
            assertNull(planner(FakeRouteEngine()).lastRunOrNull())
        }

    @Test
    fun `the last route's outcome and computing time are kept`() =
        runTest {
            fixture().installTile("E130_N30")
            // Each read of the clock moves it on by 1.5 s: the search takes one step of it.
            val clock = longArrayOf(0L)
            val planner =
                fixture().planner(
                    engine = FakeRouteEngine(outcome = TRACK),
                    nanoTime = { clock[0].also { clock[0] += 1_500_000_000L } },
                )

            planner.route(FakeRouteOrigin, FakeRouteDestination)

            assertEquals(RouteRun(RouteRunOutcome.FOUND, computingMs = 1_500L), planner.lastRunOrNull())
        }

    @Test
    fun `a route that needs data is kept as such, and a later one replaces it`() =
        runTest {
            val planner = planner(FakeRouteEngine(outcome = TRACK))
            planner.route(FakeRouteOrigin, FakeRouteDestination)
            assertEquals(RouteRunOutcome.MISSING_TILES, planner.lastRunOrNull()?.outcome)

            fixture().installTile("E130_N30")
            planner.route(FakeRouteOrigin, FakeRouteDestination)

            assertEquals(RouteRunOutcome.FOUND, planner.lastRunOrNull()?.outcome)
        }

    // --- The reference route and the heading -----------------------------------

    @Test
    fun `a route asks the engine to write a reference in the reference directory and returns it`() =
        runTest {
            fixture().installTile("E130_N30")
            val engine = FakeRouteEngine(outcome = TRACK, writesReference = true)

            val result = planner(engine).route(FakeRouteOrigin, FakeRouteDestination)

            val reference = assertNotNull(assertIs<RouteResult.Found>(result).reference)
            assertTrue(reference.isFile)
            assertEquals(fixture().referenceDir, reference.parentFile)
            assertEquals(reference, engine.requests.single().referenceOut)
        }

    @Test
    fun `a reroute hands the engine the reference and the heading`() =
        runTest {
            fixture().installTile("E130_N30")
            val engine = FakeRouteEngine(outcome = TRACK)
            val reference = File(fixture().referenceDir, "earlier.bin")

            planner(
                engine,
            ).route(FakeRouteOrigin, FakeRouteDestination, startHeadingDegrees = 90, reference = reference)

            val request = engine.requests.single()
            assertEquals(reference to 90, request.referenceIn to request.startHeadingDegrees)
        }

    @Test
    fun `the conditions reach the engine as parameters`() =
        runTest {
            fixture().installTile("E130_N30")
            val engine = FakeRouteEngine(outcome = TRACK)

            planner(
                engine,
            ).route(FakeRouteOrigin, FakeRouteDestination, conditions = RouteConditions(avoidTolls = true))

            assertEquals(mapOf("vmax" to "110", "avoid_toll" to "1"), engine.requests.single().parameters)
        }

    @Test
    fun `an alternative's index reaches the engine`() =
        runTest {
            fixture().installTile("E130_N30")
            val engine = FakeRouteEngine(outcome = TRACK)

            planner(engine).route(FakeRouteOrigin, FakeRouteDestination, alternativeIndex = 2)

            assertEquals(2, engine.requests.single().alternativeIndex)
        }

    // The report's last route is the one the dashboard follows, or its last reroute; a candidate search for the choice
    // card ending otherwise must not stand in for it.
    @Test
    fun `an alternative's search never becomes the last route`() =
        runTest {
            val planner = planner(FakeRouteEngine(outcome = TRACK))
            planner.route(FakeRouteOrigin, FakeRouteDestination)

            fixture().installTile("E130_N30")
            planner.route(FakeRouteOrigin, FakeRouteDestination, alternativeIndex = 1)

            assertEquals(RouteRunOutcome.MISSING_TILES, planner.lastRunOrNull()?.outcome)
        }

    @Test
    fun `a found track becomes a route in degrees, without a reference when the engine wrote none`() =
        runTest {
            fixture().installTile("E130_N30")

            val result = planner(FakeRouteEngine(outcome = TRACK)).route(FakeRouteOrigin, FakeRouteDestination)

            assertEquals(RouteResult.Found(ROUTE, reference = null), result)
            assertEquals(emptyList(), referenceFiles())
        }

    @Test
    fun `a failed search leaves no reference file`() =
        runTest {
            fixture().installTile("E130_N30")
            val engine = FakeRouteEngine(outcome = EngineOutcome.Error("no track found"), writesReference = true)

            planner(engine).route(FakeRouteOrigin, FakeRouteDestination)

            assertEquals(emptyList(), referenceFiles())
        }

    @Test
    fun `prune keeps only the given references`() =
        runTest {
            fixture().installTile("E130_N30")
            val planner = planner(FakeRouteEngine(outcome = TRACK, writesReference = true))
            val first =
                assertNotNull(
                    assertIs<RouteResult.Found>(planner.route(FakeRouteOrigin, FakeRouteDestination)).reference,
                )
            val second =
                assertNotNull(
                    assertIs<RouteResult.Found>(planner.route(FakeRouteOrigin, FakeRouteDestination)).reference,
                )
            listOf(first, second).forEach { it.setLastModified(NOW_EPOCH_MS - 2 * REFERENCE_PRUNE_GRACE_MS) }

            planner.pruneReferences(listOf(second))

            assertEquals(listOf(second), referenceFiles())
            assertFalse(first.exists())
        }

    // A search beside the prune may just have written the reference its route is about to keep.
    @Test
    fun `prune keeps a reference written within the last minute`() =
        runTest {
            val planner = planner(FakeRouteEngine())
            val old = referenceFile("old.bin", writtenAtEpochMs = NOW_EPOCH_MS - REFERENCE_PRUNE_GRACE_MS - 1_000L)
            val fresh = referenceFile("fresh.bin", writtenAtEpochMs = NOW_EPOCH_MS - REFERENCE_PRUNE_GRACE_MS + 1_000L)

            planner.pruneReferences(keep = emptyList())

            assertEquals(listOf(fresh), referenceFiles())
            assertFalse(old.exists())
        }

    // As the time-limit test above: the engine blocks a real thread, so the limit runs in real time.
    @Test
    fun `the time limit given to route bounds that search`() =
        runTest {
            fixture().installTile("E130_N30")
            val engine = FakeRouteEngine(holdsUntilTerminated = true)

            val result =
                planner(engine, engineDispatcher = Dispatchers.Default)
                    .route(FakeRouteOrigin, FakeRouteDestination, timeLimitMs = SHORT_LIMIT_MS)

            assertEquals(RouteResult.TimedOut, result)
            assertEquals(listOf(SHORT_LIMIT_MS), engine.timeLimits)
        }

    // One fixture serves a whole test, so the directories its planner reads are the ones the test sets up. Its feed is
    // never asked: the planner only reads which tiles are on disk.
    private var fixtureInUse: RoutingFixture? = null

    private fun TestScope.fixture(): RoutingFixture =
        fixtureInUse
            ?: RoutingFixture(tempFolder.root, StandardTestDispatcher(testScheduler)).also { fixtureInUse = it }

    private fun TestScope.planner(
        engine: FakeRouteEngine,
        profiles: RoutingProfileFiles =
            RoutingProfileFiles(fixture().profilesDir) { FakeRoutingProfileBytes.inputStream() },
        engineDispatcher: CoroutineDispatcher = StandardTestDispatcher(testScheduler),
        timeLimitMs: Long = ROUTE_TIME_LIMIT_MS,
    ): RoutePlanner = fixture().planner(engine, profiles, engineDispatcher, timeLimitMs)

    private fun TestScope.referenceFiles(): List<File> =
        fixture()
            .referenceDir
            .listFiles()
            .orEmpty()
            .toList()

    private fun TestScope.referenceFile(
        name: String,
        writtenAtEpochMs: Long,
    ): File =
        File(fixture().referenceDir.apply { mkdirs() }, name).apply {
            writeBytes(byteArrayOf(1))
            setLastModified(writtenAtEpochMs)
        }

    private companion object {
        // The engine's answer for ROUTE, in its own positions.
        val TRACK = fakeEngineTrack()
        val ROUTE = fakeRoute()

        val PROFILE_BYTES = FakeRoutingProfileBytes
        const val SHORT_LIMIT_MS = 200L

        // The planner's wall clock in these tests, the routing fixture's.
        const val NOW_EPOCH_MS = RoutingFixture.FIXTURE_EPOCH_MS
    }
}
