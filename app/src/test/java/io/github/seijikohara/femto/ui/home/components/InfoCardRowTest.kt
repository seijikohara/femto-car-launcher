package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.calendar.CalendarSnapshot
import io.github.seijikohara.femto.data.calendar.DayCell
import io.github.seijikohara.femto.data.calendar.EventItem
import io.github.seijikohara.femto.data.display.DEFAULT_FONT_BASE_SIZE_SP
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.testfixtures.fakeCalendarSnapshot
import io.github.seijikohara.femto.testfixtures.fakeHomeUiState
import io.github.seijikohara.femto.testfixtures.fakeLastPlayedState
import io.github.seijikohara.femto.testfixtures.fakeNowPlaying
import io.github.seijikohara.femto.testfixtures.stringRes
import io.github.seijikohara.femto.testfixtures.unmergedBoundsOf
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MIN_FONT_SIZE
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The info cards in one row on a wide portrait band ([FloatingCardColumn] given a `rowMusicWidth`): the row is chosen
 * from the band's width at [infoCardsFitOneRow]'s boundary, holds the visible cards calendar, weather, music in reading
 * order at one height, and keeps the music card at its width. The band is [RowBandWidth] wide, exactly the boundary,
 * with a [MusicWidth] music card and [CardGap] gaps; mdpi makes a dp one pixel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1000dp-h1600dp-mdpi")
class InfoCardRowTest {
    @get:Rule
    val rule = createComposeRule()

    private var calendarSnapshot by mutableStateOf(fakeCalendarSnapshot())

    private fun setCards(
        bandWidth: Dp = RowBandWidth,
        panels: PanelVisibility = PanelVisibility(),
        calendarDateOnly: Boolean = false,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        rule.setContent {
            FemtoTheme {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    FloatingCardColumn(
                        // Paused, so the progress bar holds still and the composition goes idle.
                        uiState =
                            fakeHomeUiState().copy(
                                calendar = calendarSnapshot,
                                musicState = MusicCardState.Playing(fakeNowPlaying(isPlaying = false)),
                            ),
                        temperatureUnit = TemperatureUnit.CELSIUS,
                        speedUnit = SpeedUnit.KILOMETERS_PER_HOUR,
                        panels = panels,
                        cardGap = CardGap,
                        calendarTrailing = false,
                        is24Hour = true,
                        hazeState = rememberHazeState(),
                        glassConfig = GlassConfig(),
                        onAction = {},
                        onExpandNowPlaying = {},
                        onExpandCalendar = {},
                        onExpandWeather = {},
                        onExpandInfo = {},
                        modifier = Modifier.width(bandWidth).heightIn(max = BandMaxHeight),
                        calendarDateOnly = calendarDateOnly,
                        rowMusicWidth = MusicWidth,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun calendar(): DpRect = rule.unmergedBoundsOf(CALENDAR_CARD_TAG)

    private fun weather(): DpRect = rule.unmergedBoundsOf(WEATHER_CARD_TAG)

    private fun music(): DpRect = rule.unmergedBoundsOf(MUSIC_CARD_TAG)

    private fun assertClose(
        expected: Dp,
        actual: Dp,
        what: String,
    ) = assertTrue(abs((expected - actual).value) < TOLERANCE, "$what: expected $expected, was $actual")

    @Test
    fun `a band as wide as the boundary puts the three cards in one row in reading order`() {
        setCards()
        val (calendar, weather, music) = listOf(calendar(), weather(), music())
        assertEquals(listOf(calendar.top, calendar.top), listOf(weather.top, music.top))
        assertTrue(calendar.right < weather.left && weather.right < music.left, "$calendar, $weather, $music")
    }

    @Test
    fun `a band one dp narrower than the boundary stacks the pair over the music card`() {
        setCards(bandWidth = RowBandWidth - 1.dp)
        assertTrue(music().top > calendar().bottom, "music ${music()}, calendar ${calendar()}")
    }

    @Test
    fun `a busy calendar makes the row taller and the weather and music cards follow it`() {
        setCards()
        val light = calendar().height
        calendarSnapshot = BusyCalendar
        rule.waitForIdle()
        val busy = calendar().height
        // Above the music sample's height, so the music card is held to the row's height rather than matching it.
        assertTrue(busy > light, "busy $busy, light $light")
        assertEquals(listOf(busy, busy), listOf(weather().height, music().height))
    }

    @Test
    fun `the music card keeps its landscape width and the pair shares the rest`() {
        setCards()
        val shared = RowBandWidth - MusicWidth - CardGap * 2
        assertClose(MusicWidth, music().width, "music")
        assertClose(shared / 2, calendar().width, "calendar")
        assertClose(shared / 2, weather().width, "weather")
    }

    @Test
    fun `without the weather card the calendar takes the space beside the music card at its height`() {
        setCards(panels = PanelVisibility(weather = false))
        assertClose(RowBandWidth - MusicWidth - CardGap, calendar().width, "calendar")
        assertEquals(calendar().top, music().top)
        assertEquals(calendar().height, music().height)
    }

    @Test
    fun `without the calendar the weather card takes the space beside the music card at its height`() {
        setCards(panels = PanelVisibility(calendar = false))
        assertClose(RowBandWidth - MusicWidth - CardGap, weather().width, "weather")
        assertEquals(weather().top, music().top)
        assertEquals(weather().height, music().height)
    }

    @Test
    fun `a date-only calendar beside the music card takes the row's height`() {
        setCards(panels = PanelVisibility(weather = false), calendarDateOnly = true)
        assertEquals(calendar().top, music().top)
        assertEquals(calendar().height, music().height)
    }

    @Test
    fun `without the music card the pair splits the band as it does in the stack`() {
        setCards(panels = PanelVisibility(music = false))
        assertClose((RowBandWidth - CardGap) / 2, calendar().width, "calendar")
        assertEquals(calendar().top, weather().top)
        rule.onAllNodesWithTag(MUSIC_CARD_TAG, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `a lone music card takes the band's whole width`() {
        setCards(panels = PanelVisibility(calendar = false, weather = false))
        assertClose(RowBandWidth, music().width, "music")
    }

    @Test
    fun `a right-to-left layout mirrors the row`() {
        setCards(layoutDirection = LayoutDirection.Rtl)
        val (calendar, weather, music) = listOf(calendar(), weather(), music())
        assertTrue(music.right < weather.left && weather.right < calendar.left, "$calendar, $weather, $music")
    }

    @Test
    fun `the row's music height sample does not reach a screen reader`() {
        setCards()
        rule.onAllNodesWithContentDescription(stringRes(R.string.music_skip_previous)).assertCountEquals(1)
    }

    @Test
    fun `the music height sample is as tall as the music card in its playing and idle states`() =
        assertSampleMatchesCard(
            listOf(
                MusicCardState.Playing(fakeNowPlaying(isPlaying = false)),
                MusicCardState.NoActiveSession,
                MusicCardState.NeedsPermission,
            ),
        )

    // The sample draws the fallback glyph and an empty name; a real card has the app's own icon and name. At a small
    // font size the eyebrow's line box is lower than the icon, and a CJK name can outgrow its line box, so a card
    // built from either taller than the sample would be squeezed below its touch targets in the row.
    @Test
    fun `the music height sample is as tall as a card with a source icon and a CJK name at a small font`() =
        assertSampleMatchesCard(
            listOf(
                MusicCardState.Playing(
                    fakeNowPlaying(isPlaying = false, appLabel = CJK_APP_NAME, sourceIcon = SourceIconBitmap),
                ),
                fakeLastPlayedState().copy(appName = CJK_APP_NAME, appIcon = SourceIconBitmap),
            ),
            fontBaseSizeSp = MIN_FONT_SIZE,
            fontScale = SMALL_FONT_SCALE,
        )

    private fun assertSampleMatchesCard(
        states: List<MusicCardState>,
        fontBaseSizeSp: Int = DEFAULT_FONT_BASE_SIZE_SP,
        fontScale: Float = 1f,
    ) {
        var state by mutableStateOf(states.first())
        rule.setContent {
            // The system font scale reaches FemtoTheme through the density, as on a device.
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                FemtoTheme(fontBaseSizeSp = fontBaseSizeSp) {
                    Column {
                        // Left to size its own height at the row's music width.
                        Box(Modifier.width(MusicWidth)) {
                            MusicCard(
                                state = state,
                                onCommand = {},
                                onConnect = {},
                                onLaunchSource = {},
                                onExpand = {},
                                onPlay = {},
                                onResume = {},
                            )
                        }
                        Box(Modifier.width(MusicWidth).testTag(SAMPLE_TAG)) { MusicHeightSample(showAlbum = true) }
                    }
                }
            }
        }
        states.forEach { next ->
            state = next
            rule.waitForIdle()
            assertClose(rule.unmergedBoundsOf(SAMPLE_TAG).height, music().height, "$next")
        }
    }

    private companion object {
        const val SAMPLE_TAG = "music-height-sample"
        const val TOLERANCE = 0.5f
        const val CJK_APP_NAME = "\u30df\u30e5\u30fc\u30b8\u30c3\u30af"
        const val SMALL_FONT_SCALE = 0.85f
        val SourceIconBitmap = ImageBitmap(SOURCE_ICON_PX, SOURCE_ICON_PX)

        val MusicWidth = 296.dp
        val CardGap = 24.dp
        val RowBandWidth = MusicWidth + RowPairCardMinWidth * 2 + CardGap * 2
        val BandMaxHeight = 640.dp

        val Today: LocalDate = LocalDate.of(2026, 5, 1)

        val BusyCalendar: CalendarSnapshot =
            fakeCalendarSnapshot(
                days =
                    listOf(
                        DayCell(Today, "Fri", List(BUSY_EVENTS) { EventItem(LocalTime.of(8 + it, 0), "Meeting $it") }),
                    ),
            )

        const val BUSY_EVENTS = 12
        const val SOURCE_ICON_PX = 32
    }
}
