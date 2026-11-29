package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.geometry.Rect
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The route overview's policy (RouteOverview.kt): the free rectangle, the plan with the info cards' leave, the request
 * and the zoom steps.
 */
class RouteOverviewTest {
    @Test fun `with nothing over the map the whole map is free`() {
        assertEquals(MAP, largestFreeRect(MAP, emptyList()))
    }

    @Test fun `a corner obstacle leaves the larger of the two strips beside it`() {
        // 700 × 600 to its right against 1000 × 400 below it.
        assertEquals(
            Rect(300f, 0f, 1000f, 600f),
            largestFreeRect(MAP, listOf(Rect(0f, 0f, 300f, 200f))),
        )
    }

    @Test fun `the rectangle may share an edge with an obstacle but never overlap one`() {
        val obstacles = listOf(Rect(0f, 0f, 1000f, 100f), Rect(0f, 500f, 1000f, 600f), Rect(0f, 100f, 200f, 500f))
        assertEquals(Rect(200f, 100f, 1000f, 500f), largestFreeRect(MAP, obstacles))
    }

    @Test fun `the best rectangle can be bounded by obstacles on every side`() {
        // A frame of overlays and a small one in its middle: the wide band above the middle one (800 × 180) beats
        // the tall block beside it (350 × 400); the band below it is as large, and the first of equals wins.
        val obstacles =
            listOf(
                Rect(0f, 0f, 1000f, 100f),
                Rect(0f, 500f, 1000f, 600f),
                Rect(0f, 100f, 100f, 500f),
                Rect(900f, 100f, 1000f, 500f),
                Rect(450f, 280f, 550f, 320f),
            )
        assertEquals(Rect(100f, 100f, 900f, 280f), largestFreeRect(MAP, obstacles))
    }

    @Test fun `a side floor passes over a thin band larger in area for a rectangle the routes fit in`() {
        // Two cards leave a 1000 × 140 band between them (140 000) and a 300 × 440 block beside the lower one
        // (132 000).
        val obstacles = listOf(Rect(0f, 0f, 1000f, 160f), Rect(0f, 300f, 700f, 600f))
        assertEquals(Rect(0f, 160f, 1000f, 300f), largestFreeRect(MAP, obstacles))
        assertEquals(Rect(700f, 160f, 1000f, 600f), largestFreeRect(MAP, obstacles, minSide = MIN_SIDE))
    }

    @Test fun `what lies outside the map, or only touches it, covers nothing`() {
        assertEquals(MAP, largestFreeRect(MAP, listOf(Rect(-100f, -100f, 0f, 600f), Rect(1000f, 0f, 1200f, 600f))))
    }

    @Test fun `an obstacle past the map's edge is clipped to it`() {
        assertEquals(Rect(0f, 0f, 1000f, 500f), largestFreeRect(MAP, listOf(Rect(-50f, 500f, 1100f, 700f))))
    }

    @Test fun `a map covered whole leaves no rectangle`() {
        assertEquals(Rect.Zero, largestFreeRect(MAP, listOf(MAP)))
    }

    @Test fun `with room clear of every overlay the routes go there and the info cards stay`() {
        val bounds =
            mapOf(
                RouteOverviewPart.MAP to MAP,
                RouteOverviewPart.CLOCK to Rect(500f, 0f, 700f, 100f),
                RouteOverviewPart.INFO_CARDS to Rect(700f, 0f, 1000f, 600f),
            )
        assertEquals(
            RouteOverviewPlan(MAP, Rect(0f, 100f, 700f, 600f), cardsStepAside = false),
            routeOverviewPlanOrNull(bounds, MIN_SIDE),
        )
    }

    @Test fun `a map too crowded with the info cards on it takes the room they leave, and they step aside`() {
        // With the cards nothing clear is 160 on both sides; without them the column they stood in is free, 300 × 500.
        assertEquals(
            RouteOverviewPlan(MAP, Rect(700f, 0f, 1000f, 500f), cardsStepAside = true),
            routeOverviewPlanOrNull(CROWDED, MIN_SIDE),
        )
    }

    @Test fun `the rectangle the cards leave keeps clear of every other overlay`() {
        // The clock reaches into the cards' column: the room is what lies under it.
        val bounds = CROWDED + (RouteOverviewPart.CLOCK to Rect(400f, 0f, 800f, 120f))
        assertEquals(
            RouteOverviewPlan(MAP, Rect(700f, 120f, 1000f, 500f), cardsStepAside = true),
            routeOverviewPlanOrNull(bounds, MIN_SIDE),
        )
    }

    @Test fun `no plan where the room is too small even without the info cards`() {
        val bounds = CROWDED + (RouteOverviewPart.VIDEO_WINDOW to Rect(400f, 120f, 900f, 380f))
        assertNull(routeOverviewPlanOrNull(bounds, MIN_SIDE))
    }

    @Test fun `no plan before the map is measured`() {
        assertNull(routeOverviewPlanOrNull(mapOf(RouteOverviewPart.CLOCK to Rect(0f, 0f, 10f, 10f)), MIN_SIDE))
    }

    @Test fun `the request gives each side's share of the map, wherever the map sits in the root`() {
        val map = Rect(0f, 24f, 1000f, 624f)
        val bounds = mapOf(RouteOverviewPart.MAP to map, RouteOverviewPart.CLOCK to Rect(0f, 24f, 1000f, 84f))
        assertEquals(
            RouteOverviewRequest(top = 0.1f, right = 0f, bottom = 0f, left = 0f),
            routeOverviewPlanOrNull(bounds, MIN_SIDE)?.request,
        )
    }

    // Cards that are aside are no longer measured, and the plan made without them asks nothing of them.
    @Test fun `the cards step aside with the plan, stay aside while one lasts, and return with none`() {
        val aside = routeOverviewPlanOrNull(CROWDED, MIN_SIDE)
        val withoutCards = routeOverviewPlanOrNull(CROWDED - RouteOverviewPart.INFO_CARDS, MIN_SIDE)
        assertEquals(
            listOf(true, true, false, false),
            listOf(
                infoCardsAside(wereAside = false, plan = aside),
                infoCardsAside(wereAside = true, plan = withoutCards),
                infoCardsAside(wereAside = false, plan = withoutCards),
                infoCardsAside(wereAside = true, plan = null),
            ),
        )
    }

    @Test fun `the cards leaving does not move the rectangle`() {
        assertEquals(
            routeOverviewPlanOrNull(CROWDED, MIN_SIDE)?.request,
            routeOverviewPlanOrNull(CROWDED - RouteOverviewPart.INFO_CARDS, MIN_SIDE)?.request,
        )
    }

    @Test fun `the zoom steps move by the press and stop at their range`() {
        assertEquals(
            listOf(1, -1, 8, -8),
            listOf(0 to 1, 0 to -1, 8 to 1, -8 to -1).map { (steps, delta) -> steppedOverviewZoom(steps, delta) },
        )
    }

    private companion object {
        val MAP = Rect(0f, 0f, 1000f, 600f)
        const val MIN_SIDE = 160f

        // A landscape dashboard with every overlay on it: the dock along the bottom, the info cards' column on the
        // right, and the compass, the controls, the choice card, the clock, the speed readout and the video window
        // over the rest, with nothing 160 on both sides left between them.
        val CROWDED =
            mapOf(
                RouteOverviewPart.MAP to MAP,
                RouteOverviewPart.DOCK to Rect(0f, 500f, 1000f, 600f),
                RouteOverviewPart.INFO_CARDS to Rect(700f, 0f, 1000f, 500f),
                RouteOverviewPart.MAP_CONTROLS to Rect(0f, 150f, 100f, 350f),
                RouteOverviewPart.COMPASS to Rect(0f, 0f, 100f, 100f),
                RouteOverviewPart.ROUTE_CHOICE to Rect(100f, 0f, 400f, 450f),
                RouteOverviewPart.CLOCK to Rect(400f, 0f, 700f, 120f),
                RouteOverviewPart.SPEED to Rect(400f, 380f, 700f, 500f),
                RouteOverviewPart.VIDEO_WINDOW to Rect(400f, 120f, 700f, 300f),
            )
    }
}
