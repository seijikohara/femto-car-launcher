package io.github.seijikohara.femto.ui.home

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.calendar.CalendarSnapshot
import io.github.seijikohara.femto.data.display.MotionTier
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.testfixtures.fakeCalendarSnapshot
import io.github.seijikohara.femto.testfixtures.fakeNowPlaying
import io.github.seijikohara.femto.testfixtures.fakeWeatherSnapshot
import io.github.seijikohara.femto.ui.home.components.CalendarCard
import io.github.seijikohara.femto.ui.home.components.MUSIC_META_TAG
import io.github.seijikohara.femto.ui.home.components.MusicCard
import io.github.seijikohara.femto.ui.home.components.WeatherCard
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * The info cards dissolve between the kinds of their state, and only then: mid-dissolve the leaving and the arriving
 * kind are both composed, afterwards only the arriving one, and with motion off the switch is immediate. A change of
 * data within one kind (a new track while playing, a refreshed forecast or agenda) starts no dissolve of the whole
 * card, and a scrolled forecast or agenda keeps its position through it. No settled frame shows a dissolve, so the
 * clock is held and each assertion picks its frame.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w853dp-h512dp-mdpi")
class InfoCardStateDissolveTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    // isPlaying = false keeps the progress interpolation static, so the card settles.
    private val playing = MusicCardState.Playing(fakeNowPlaying(isPlaying = false))

    private var musicState: MusicCardState by mutableStateOf(MusicCardState.NoActiveSession)
    private var weather: WeatherSnapshot? by mutableStateOf(null)
    private var calendar: CalendarSnapshot? by mutableStateOf(null)
    private var calendarExpands = 0

    // Settle with the clock running, then hold it so each assertion picks its frame.
    private fun setCard(
        motionTier: MotionTier = MotionTier.STANDARD,
        card: @Composable () -> Unit,
    ) {
        rule.setContent { FemtoTheme(motionTier = motionTier) { card() } }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    private fun setMusicCard(motionTier: MotionTier = MotionTier.STANDARD) =
        setCard(motionTier) {
            MusicCard(
                state = musicState,
                onCommand = {},
                onConnect = {},
                onLaunchSource = {},
                onExpand = {},
                onPlay = {},
                onResume = {},
                motionTier = motionTier,
                modifier = Modifier.width(CARD_WIDTH),
            )
        }

    // Commit a test-thread write and run the frames that recompose on it and start the dissolve.
    private fun commit(change: () -> Unit) {
        change()
        Snapshot.sendApplyNotifications()
        repeat(COMMIT_FRAMES) { rule.mainClock.advanceTimeByFrame() }
    }

    private fun finishTransitions() = rule.mainClock.advanceTimeBy(TRANSITION_BOUND_MS)

    private fun count(matcher: SemanticsMatcher) =
        rule
            .onAllNodes(matcher, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .size

    // The empty state's line, and the playing layout's meta column: one each per composed layer.
    private fun musicKinds() =
        count(hasText(context.getString(R.string.music_nothing_playing))) to count(hasTestTag(MUSIC_META_TAG))

    @Test
    fun `the music card dissolves from nothing playing to playing`() {
        setMusicCard()

        commit { musicState = playing }
        val midDissolve = musicKinds()
        finishTransitions()

        assertEquals(listOf(1 to 1, 0 to 1), listOf(midDissolve, musicKinds()))
    }

    @Test
    fun `with motion off the music card switches its state at once`() {
        setMusicCard(MotionTier.OFF)

        commit { musicState = playing }

        assertEquals(0 to 1, musicKinds())
    }

    @Test
    fun `a new track while playing starts no dissolve of the whole card`() {
        musicState = playing
        setMusicCard()

        commit { musicState = MusicCardState.Playing(fakeNowPlaying(title = NEXT_TITLE, isPlaying = false)) }

        assertEquals(1, count(hasTestTag(MUSIC_META_TAG)))
    }

    private fun setWeatherCard(motionTier: MotionTier = MotionTier.STANDARD) =
        setCard(motionTier) {
            WeatherCard(
                snapshot = weather,
                temperatureUnit = TemperatureUnit.CELSIUS,
                speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                is24Hour = true,
                onExpand = {},
                motionTier = motionTier,
                modifier = Modifier.size(SMALL_CARD_WIDTH, SMALL_CARD_HEIGHT),
            )
        }

    private fun setCalendarCard(motionTier: MotionTier = MotionTier.STANDARD) =
        setCard(motionTier) {
            CalendarCard(
                snapshot = calendar,
                is24Hour = true,
                onExpand = { calendarExpands++ },
                motionTier = motionTier,
                modifier = Modifier.size(SMALL_CARD_WIDTH, SMALL_CARD_HEIGHT),
            )
        }

    private fun described(resId: Int) = count(hasContentDescription(context.getString(resId)))

    // The empty state's icon, and the data layout's expand target: one each per composed layer.
    private fun weatherKinds() = described(R.string.weather_unavailable) to described(R.string.weather_expand)

    // The denial hint, and the agenda's expand target: one each per composed layer.
    private fun calendarKinds() =
        count(hasText(context.getString(R.string.calendar_permission_denied))) to described(R.string.calendar_expand)

    // The one scrolling region the card's data layer holds: the forecast or the agenda.
    private val scrollRegion = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    // Scroll the card's region down with the clock running, so the scroll settles before the clock is held again.
    private fun scrollDown() {
        rule.mainClock.autoAdvance = true
        rule.onNode(scrollRegion, useUnmergedTree = true).performSemanticsAction(SemanticsActions.ScrollBy) {
            it(0f, SCROLL_PX)
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    private fun scrollOffset() =
        rule
            .onNode(scrollRegion, useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
            .value()

    @Test
    fun `the weather card dissolves from its empty state to its data`() {
        setWeatherCard()

        commit { weather = fakeWeatherSnapshot() }
        val midDissolve = weatherKinds()
        finishTransitions()

        assertEquals(listOf(1 to 1, 0 to 1), listOf(midDissolve, weatherKinds()))
    }

    @Test
    fun `with motion off the weather card switches its state at once`() {
        setWeatherCard(MotionTier.OFF)

        commit { weather = fakeWeatherSnapshot() }

        assertEquals(0 to 1, weatherKinds())
    }

    // The forecast's scroll position survives too: the data layer stays the same composition.
    @Test
    fun `a refreshed forecast starts no dissolve of the whole card and keeps its scroll`() {
        weather = fakeWeatherSnapshot()
        setWeatherCard()
        scrollDown()
        val scrolled = scrollOffset()

        commit { weather = fakeWeatherSnapshot(tempC = REFRESHED_TEMP_C) }

        assertEquals(1 to scrolled, described(R.string.weather_expand) to scrollOffset())
        assertNotEquals(0f, scrolled)
    }

    @Test
    fun `the calendar card dissolves from the denial to the agenda`() {
        calendar = fakeCalendarSnapshot(hasCalendarAccess = false)
        setCalendarCard()

        commit { calendar = fakeCalendarSnapshot() }
        val midDissolve = calendarKinds()
        finishTransitions()

        assertEquals(listOf(1 to 1, 0 to 1), listOf(midDissolve, calendarKinds()))
    }

    @Test
    fun `with motion off the calendar card switches its state at once`() {
        calendar = fakeCalendarSnapshot(hasCalendarAccess = false)
        setCalendarCard(MotionTier.OFF)

        commit { calendar = fakeCalendarSnapshot() }

        assertEquals(0 to 1, calendarKinds())
    }

    // The failure hint has no control, so a tap on the leaving agenda reaches the agenda's layer: it must not expand.
    @Test
    fun `a tap on the leaving agenda does not expand the calendar`() {
        calendar = fakeCalendarSnapshot()
        setCalendarCard()

        commit { calendar = fakeCalendarSnapshot(queryFailed = true) }
        tapCalendarExpand()
        val midDissolve = calendarExpands
        endIdle()

        assertEquals(0, midDissolve)
    }

    // The arriving agenda lies above the leaving hint, so it takes taps mid-dissolve as well as after.
    @Test
    fun `the arriving agenda takes taps mid-dissolve and after it`() {
        calendar = fakeCalendarSnapshot(queryFailed = true)
        setCalendarCard()

        commit { calendar = fakeCalendarSnapshot() }
        tapCalendarExpand()
        val midDissolve = calendarExpands
        finishTransitions()
        tapCalendarExpand()
        val after = calendarExpands
        endIdle()

        assertEquals(listOf(1, 2), listOf(midDissolve, after))
    }

    private fun tapCalendarExpand() =
        rule
            .onNode(hasContentDescription(context.getString(R.string.calendar_expand)), useUnmergedTree = true)
            .performClick()

    private fun endIdle() {
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    @Test
    fun `a refreshed agenda starts no dissolve of the whole card and keeps its scroll`() {
        calendar = fakeCalendarSnapshot()
        setCalendarCard()
        scrollDown()
        val scrolled = scrollOffset()

        commit { calendar = fakeCalendarSnapshot(multipleCalendarsVisible = true) }

        assertEquals(1 to scrolled, described(R.string.calendar_expand) to scrollOffset())
        assertNotEquals(0f, scrolled)
    }

    private companion object {
        const val NEXT_TITLE = "Overpass"
        val CARD_WIDTH = 320.dp

        // One top-row card on the 853 x 512 dp head unit, where the forecast and the agenda both scroll.
        val SMALL_CARD_WIDTH = 165.dp
        val SMALL_CARD_HEIGHT = 207.dp
        const val SCROLL_PX = 40f
        const val REFRESHED_TEMP_C = 21.0

        const val COMMIT_FRAMES = 2

        // Longer than any dissolve Motion gives.
        const val TRANSITION_BOUND_MS = 2_000L
    }
}
