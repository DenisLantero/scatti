package it.scatti.map

import it.scatti.core.GeoPoint
import it.scatti.core.SprintResult
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CardGeometryTest {
    private val point = GeoPoint(45.0, 12.0)
    private fun sprint(n: Int, vararg points: GeoPoint) = SprintResult(n, 16000, false, points.toList())

    @Test
    fun outAndBackDirectionsShareNumbersByLaneWithoutHidingEachOther() {
        val finish = point.destination(90.0, 100.0)
        val map = cardMap((1..10).map {
            if (it % 2 == 0) sprint(it, finish, point) else sprint(it, point, finish)
        })
        assertEquals(2, map.routes.size)
        val (out, back) = map.routes
        assertEquals("1 · 3 · 5 · 7 · 9", out.label)
        assertEquals("2 · 4 · 6 · 8 · 10", back.label)
        assertEquals("E", out.compass(1))
        assertEquals("O", back.compass(2))
        assertNotEquals(out.colorIndex, back.colorIndex)
        assertTrue(abs(out.lanes.first().first().y - back.lanes.first().last().y) > 15.0)
        assertTrue(out.marker.y < out.arrow.y && back.marker.y > back.arrow.y)
        assertEquals((1..10).toSet(), map.byNumber.keys)
        assertFalse(map.tiles.isEmpty())
        assertTrue(map.tiles.all {
            it.x < MAP_WIDTH && it.x + it.side > 0 && it.y < MAP_HEIGHT && it.y + it.side > 0
        })
    }

    @Test
    fun overviewUsesTheExportColorsAndBothLanesRemainSelectableAtEveryZoom() {
        val end = point.destination(90.0, 100.0)
        val results = listOf(sprint(1, point, end), sprint(2, end, point), sprint(3, point, end))
        val tracks = projectTracks(results)
        val map = cardMap(results)
        val styles = overviewStyles(tracks)
        assertEquals(2, styles.values.count { it.representative })
        assertEquals(styles[1]?.color, styles[3]?.color)
        assertNotEquals(styles[1]?.color, styles[2]?.color)
        assertTrue(styles.getValue(1).tangent.x > 0 && styles.getValue(2).tangent.x < 0)
        for ((number, style) in styles) assertEquals(routeColor(map.byNumber.getValue(number).colorIndex), style.color)
        val fit = Camera.fit(tracks, 1080, 640, 2.5)
        for (frame in listOf(fit, fit.copy(worldPx = fit.worldPx * 2.0))) {
            val drawn = tracks.map { it.inOverview(frame, styles[it.number]) }
            val up = frame.screen(drawn[0].points.first()).copy(x = 540.0)
            val down = frame.screen(drawn[1].points.first()).copy(x = 540.0)
            assertEquals(9.0, (down.y - up.y) / frame.density, 0.01)
            assertEquals(1, frame.pick(drawn, up, null))
            assertEquals(2, frame.pick(drawn, down, null))
            assertEquals(3, frame.pick(drawn, up, 1))
        }
        assertEquals(tracks, projectTracks(results))
        assertTrue(overviewStyles(emptyList()).isEmpty())
    }

    @Test
    fun walkedRecoveryLeavesTwoDistinctLanesWhereTheReturnPartlyOverlaps() {
        val out = sprint(1, point, point.destination(90.0, 100.0))
        val back = sprint(2, point.destination(90.0, 30.0), point.destination(270.0, 70.0))
        val (first, second) = cardMap(listOf(out, back)).routes
        assertTrue(abs(first.lanes.single().first().y - second.lanes.single().first().y) > 15.0)
        assertEquals("E", first.compass(1))
        assertEquals("O", second.compass(2))
    }

    @Test
    fun timesWithNoUsablePathHaveNoDirectionOrStreetRequests() {
        val map = cardMap(listOf(sprint(1), sprint(2, point), sprint(3, point, point),
            sprint(4, GeoPoint(Double.NaN, 0.0), point)))
        assertNull(map.camera)
        assertTrue(map.routes.isEmpty())
        assertTrue(map.tiles.isEmpty())
    }

    @Test
    fun separateScatteredPathsKeepTheirOriginalNumbersAndGaps() {
        val map = cardMap(
            listOf(
                sprint(1, point, point.destination(0.0, 100.0)),
                sprint(2),
                sprint(3, point.destination(180.0, 200.0), point.destination(180.0, 300.0)),
            ),
        )
        assertEquals(setOf(1, 3), map.byNumber.keys)
        assertEquals("N", map.byNumber.getValue(1).compass(1))
        assertEquals("S", map.byNumber.getValue(3).compass(3))
        assertEquals(2, map.routes.size)
        assertTrue(map.routes.all { it.lanes.single().size == 2 })
    }

    @Test
    fun fiftyAdjacentSegmentsShareLabelsButKeepIndependentPathsAndTimes() {
        val map = cardMap((1..50).map { n ->
            sprint(n, point.destination(0.0, (n - 1) * 100.0), point.destination(0.0, n * 100.0))
        })
        assertEquals(10, map.routes.size)
        assertEquals((1..50).toList(), map.routes.flatMap { it.numbers })
        assertEquals(50, map.routes.sumOf { it.lanes.size })
        assertTrue(map.routes.flatMap { it.lanes }.all { it.size == 2 })
        for ((i, route) in map.routes.withIndex()) {
            assertEquals("${i * 5 + 1}–${i * 5 + 5}", route.label)
            assertTrue(route.marker.x in 30.0..(MAP_WIDTH - 30.0))
            assertTrue(route.marker.y in 39.0..(MAP_HEIGHT - 84.0))
            for (prior in map.routes.take(i)) {
                assertTrue(abs(prior.marker.x - route.marker.x) >= 60 || abs(prior.marker.y - route.marker.y) >= 60)
            }
        }
    }

    @Test
    fun shortAndLongCardsFitAllRowsWithoutExceedingOneBitmap() {
        for (count in 0..50) {
            val layout = CardLayout(count)
            assertTrue(layout.rows * layout.columns >= count)
            assertTrue(layout.height >= layout.timesTop + layout.rows * layout.rowHeight + 100)
            assertTrue(CARD_WIDTH * layout.height * 4 < 13 * 1024 * 1024)
        }
    }
}
