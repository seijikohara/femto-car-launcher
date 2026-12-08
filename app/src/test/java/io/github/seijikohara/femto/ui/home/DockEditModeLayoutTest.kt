package io.github.seijikohara.femto.ui.home

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.UiScale
import io.github.seijikohara.femto.data.dock.DockNavId
import io.github.seijikohara.femto.testfixtures.DashboardCoverTags
import io.github.seijikohara.femto.testfixtures.DashboardFixtures
import io.github.seijikohara.femto.testfixtures.DashboardGeometries
import io.github.seijikohara.femto.testfixtures.TestDashboard
import io.github.seijikohara.femto.ui.home.components.DashboardTags
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/**
 * The dock's edit mode keeps everything inside the dock, the bar and the side rail alike. On the geometries and display
 * sizes the dashboard goldens use, with the plain dashboard, the route choice card and the turn card, every app tile
 * and both edit actions (Reset dock, Done) lie inside the dock and on the screen at the tap-target floor or above, and
 * no tile's hide badge reaches a neighbouring tile. Where the dock holds them in one row (a rail: one column), the dock
 * keeps its thickness and covers no overlay; where it does not, it grows toward the map, and may cover the cards or
 * the map controls while editing. Every rectangle is compared on the screen, in px.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DockEditModeLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private var uiState by mutableStateOf(DashboardFixtures.state)

    @Test
    @Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
    fun `on the mainstream unit the dock holds the edit mode in one row`() = assertEditMode(keepsSize = true)

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_LANDSCAPE_915X412)
    fun `on a phone in landscape the dock holds the edit mode in one row`() = assertEditMode(keepsSize = true)

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_LANDSCAPE_915X412)
    fun `on a phone in landscape at the small size the dock holds the edit mode in one row`() =
        assertEditMode(keepsSize = true, uiScale = UiScale.SMALL)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun `on the head unit the dock holds the edit mode in one row`() = assertEditMode(keepsSize = true)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun `on the head unit at the large size the dock grows to hold the edit mode`() =
        assertEditMode(keepsSize = false, uiScale = UiScale.LARGE)

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun `on a phone in portrait the dock grows to hold the edit mode`() = assertEditMode(keepsSize = false)

    // A top dock grows down, toward the map, and stays on the screen.
    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun `on a phone in portrait a top dock grows to hold the edit mode`() =
        assertEditMode(keepsSize = false, dockPosition = DockPosition.TOP)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun `on the head unit a left rail grows to hold the edit mode`() =
        assertEditMode(keepsSize = false, dockPosition = DockPosition.LEFT)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun `on the head unit a right rail grows to hold the edit mode`() =
        assertEditMode(keepsSize = false, dockPosition = DockPosition.RIGHT)

    // The start rail sits on the right in a right-to-left layout and grows left, toward the map.
    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun `on the head unit a left rail in a right-to-left layout grows to hold the edit mode`() =
        assertEditMode(keepsSize = false, dockPosition = DockPosition.LEFT, layoutDirection = LayoutDirection.Rtl)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun `on the head unit at the large size a left rail grows to hold the edit mode`() =
        assertEditMode(keepsSize = false, uiScale = UiScale.LARGE, dockPosition = DockPosition.LEFT)

    @Test
    @Config(qualifiers = DashboardGeometries.HEAD_UNIT_853X512)
    fun `on the head unit at the large size a right rail grows to hold the edit mode`() =
        assertEditMode(keepsSize = false, uiScale = UiScale.LARGE, dockPosition = DockPosition.RIGHT)

    @Test
    @Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
    fun `on the mainstream unit a left rail grows to hold the edit mode`() =
        assertEditMode(keepsSize = false, dockPosition = DockPosition.LEFT)

    @Test
    @Config(qualifiers = DashboardGeometries.MAINSTREAM_1280X720)
    fun `on the mainstream unit a right rail grows to hold the edit mode`() =
        assertEditMode(keepsSize = false, dockPosition = DockPosition.RIGHT)

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_LANDSCAPE_915X412)
    fun `on a phone in landscape a left rail grows to hold the edit mode`() =
        assertEditMode(keepsSize = false, dockPosition = DockPosition.LEFT)

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_LANDSCAPE_915X412)
    fun `on a phone in landscape a right rail grows to hold the edit mode`() =
        assertEditMode(keepsSize = false, dockPosition = DockPosition.RIGHT)

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun `on a phone in portrait a left rail holds the edit mode in one column`() =
        assertEditMode(keepsSize = true, dockPosition = DockPosition.LEFT)

    @Test
    @Config(qualifiers = DashboardGeometries.PHONE_PORTRAIT_412X915)
    fun `on a phone in portrait a right rail holds the edit mode in one column`() =
        assertEditMode(keepsSize = true, dockPosition = DockPosition.RIGHT)

    // Long-press into edit mode once, then check each dashboard state against the dock it leaves in edit mode.
    private fun assertEditMode(
        keepsSize: Boolean,
        uiScale: UiScale = UiScale.MEDIUM,
        dockPosition: DockPosition = DockPosition.BOTTOM,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                FemtoTheme(uiScale = uiScale) {
                    TestDashboard(
                        uiState = uiState,
                        dockPosition = dockPosition,
                        clock = DashboardFixtures.fixedClock,
                        mapSurface = { _, _ -> },
                    )
                }
            }
        }
        rule.waitForIdle()
        rule
            .onNode(
                hasContentDescription(context.getString(R.string.nav_apps)) and hasClickAction(),
                useUnmergedTree = true,
            ).performTouchInput { longClick() }
        rule.waitForIdle()
        val rail = dockPosition == DockPosition.LEFT || dockPosition == DockPosition.RIGHT
        val failures =
            States.flatMap { (name, state) ->
                uiState = state
                rule.waitForIdle()
                editModeFailures(name, keepsSize, rail)
            }
        assertEquals(emptyList(), failures)
    }

    private fun editModeFailures(
        case: String,
        keepsSize: Boolean,
        rail: Boolean,
    ): List<String> {
        val dockNode = rule.onNode(hasTestTag(DashboardTags.DOCK), useUnmergedTree = true).fetchSemanticsNode()
        val dock = dockNode.screenBounds()
        // The dashboard's own density, which a display size scales.
        val floor = with(dockNode.layoutInfo.density) { FemtoDimens.MinTouchTarget.roundToPx().toFloat() }
        val screen =
            rule
                .onNode(isRoot() and hasAnyDescendant(hasTestTag(DashboardTags.DOCK)))
                .fetchSemanticsNode()
                .screenBounds()
        val tiles =
            rule
                .onAllNodes(hasTestTag(DashboardTags.DOCK_EDIT_TILE), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .map { it.screenBounds() }
        val badges =
            rule
                .onAllNodes(
                    hasContentDescription(context.getString(R.string.dock_hide)) and
                        hasAnyAncestor(hasTestTag(DashboardTags.DOCK_EDIT_TILE)),
                    useUnmergedTree = true,
                ).fetchSemanticsNodes()
                .map { it.screenBounds() }
        // The route choice card has a Done button of its own.
        val actions =
            listOf(R.string.settings_reset_dock, R.string.edit_done).map(context::getString).associateWith { label ->
                rule
                    .onAllNodes(
                        (hasText(label) or hasContentDescription(label)) and hasClickAction() and
                            !hasAnyAncestor(hasTestTag(DashboardTags.ROUTE_CHOICE)),
                    ).fetchSemanticsNodes()
                    .map { it.screenBounds() }
            }
        val targets = tiles.mapIndexed { index, bounds -> "tile $index" to bounds } +
            actions.flatMap { (label, found) -> found.map { label to it } }
        return listOfNotNull(
            "$case: ${tiles.size} tiles".takeUnless { tiles.size == DockNavId.entries.size },
            "$case: ${badges.size} hide badges".takeUnless { badges.size == DockNavId.entries.size },
        ) +
            actions.mapNotNull { (label, found) -> "$case: ${found.size} $label".takeUnless { found.size == 1 } } +
            targets.flatMap { (name, bounds) ->
                listOfNotNull(
                    "$case: $name $bounds outside the dock $dock".takeUnless { dock.contains(bounds) },
                    "$case: $name $bounds off the screen $screen".takeUnless { screen.contains(bounds) },
                    "$case: $name $bounds below the tap floor $floor"
                        .takeUnless { bounds.width >= floor && bounds.height >= floor },
                )
            } +
            badges.mapNotNull { badge ->
                "$case: the hide badge $badge reaches a neighbouring tile".takeUnless {
                    tiles.count { it.overlaps(badge) } == 1 && tiles.any { it.contains(badge) }
                }
            } +
            if (keepsSize) keptSizeFailures(case, dock, floor, rail) else emptyList()
    }

    // The dock keeps its thickness, a rail's width or a bar's height, and covers none of the overlays.
    private fun keptSizeFailures(
        case: String,
        dock: Rect,
        floor: Float,
        rail: Boolean,
    ): List<String> =
        listOfNotNull("$case: the dock $dock grew".takeUnless { (if (rail) dock.width else dock.height) == floor }) +
            (DashboardCoverTags + DashboardTags.ROUTE_CHOICE + DashboardTags.TURN_CARD).mapNotNull { tag ->
                "$case: the dock $dock covers $tag".takeIf {
                    rule
                        .onAllNodes(hasTestTag(tag), useUnmergedTree = true)
                        .fetchSemanticsNodes()
                        .any { it.screenBounds().overlaps(dock) }
                }
            }

    private companion object {
        val States =
            listOf(
                "normal" to DashboardFixtures.state,
                "route choice" to DashboardFixtures.routeChoiceState,
                "turn card" to DashboardFixtures.routeTurnState,
            )
    }
}

private fun SemanticsNode.screenBounds(): Rect =
    Rect(positionOnScreen, Size(size.width.toFloat(), size.height.toFloat()))

private fun Rect.contains(other: Rect): Boolean =
    other.left >= left && other.right <= right && other.top >= top && other.bottom <= bottom
