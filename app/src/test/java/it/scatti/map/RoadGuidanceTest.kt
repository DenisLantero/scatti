package it.scatti.map

import it.scatti.core.GeoPoint
import it.scatti.core.RoadLine
import it.scatti.core.RoadNetwork
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoadGuidanceTest {
    private val point = GeoPoint(45.0, 12.0)
    private fun east(m: Double) = point.destination(if (m >= 0) 90.0 else 270.0, abs(m))
    private fun network(vararg points: GeoPoint) = RoadNetwork(listOf(RoadLine(points.toList(), "Curva", "path")))

    @Test
    fun twoChoicesKeepTheSameSideOfTheScreenAfterAReversal() {
        val road = network(east(-120.0), point, east(120.0))
        val stationary = guidance(road, point, 100.0, null)
        assertNull(stationary.selected)
        val a = guidance(road, point, 100.0, 88.0)
        val b = guidance(road, point, 100.0, 272.0)
        for (course in listOf(stationary, a, b)) {
            assertEquals(listOf("Ovest", "Est"), course.choices.map { compassLabel(it.bearing) })
        }
        assertEquals(90.0, assertNotNull(a.selected).bearing, 0.01)
        assertEquals(270.0, assertNotNull(b.selected).bearing, 0.01)
        assertFalse(a.incomplete)
        assertFalse(b.incomplete)
    }

    @Test
    fun reversingAtAnElbowChoosesTheActualReturnLeg() {
        val road = network(east(-120.0), point, point.destination(0.0, 130.0))
        val guide = guidance(road, point, 100.0, 0.0)
        assertEquals(270.0, assertNotNull(guide.reverseBearing), 0.01)
        val returning = guidance(road, point, 100.0, guide.reverseBearing)
        assertEquals(270.0, assertNotNull(returning.selected).bearing, 0.01)
    }

    @Test
    fun lastFewMetresDoNotJumpToAnotherStreet() {
        val road = network(east(-120.0), point, east(120.0))
        val offset = point.destination(0.0, 3.0)
        assertNotNull(guidance(road, offset, 100.0, 90.0).selected)
        assertTrue(guidance(road, offset, 5.0, 90.0).choices.isEmpty())
        assertNotNull(guidance(road, point, 5.0, 90.0).selected)
    }

    @Test
    fun aTapAfterTheBendChoosesTheActualPathAndItsInitialBearing() {
        val north = point.destination(0.0, 32.0)
        val corner = north.destination(270.0, 48.0)
        val back = corner.destination(180.0, 110.0)
        val road = network(point.destination(180.0, 150.0), point, north, corner, back)
        val options = guidance(road, point, 150.0, null)
        val camera = Camera(point.project(), 80_000_000.0, 840, 840, 2.0)
        val tap = camera.screen(corner.destination(180.0, 65.0).project())
        val firstBearing = options.pick(camera, point.project(), tap)
        assertTrue(angleBetween(firstBearing, 0.0) < .1)
        val route = assertNotNull(guidance(road, point, 150.0, firstBearing).selected)
        assertEquals(270.0, assertNotNull(route.headingAt(north.destination(270.0, 25.0))), 0.01)
        assertEquals(180.0, assertNotNull(route.headingAt(corner.destination(180.0, 30.0))), 0.01)
        assertNull(route.headingAt(point.destination(90.0, 35.0)))
    }

    @Test
    fun dotAndFinishMoveTogetherOnTheSameMapWhileWalkingBeforeTheStart() {
        val road = network(east(-200.0), point, east(200.0))
        fun course(origin: GeoPoint) = projectSprint(origin, 100, 90.0, emptyList(), 100.0, 4.0)
        val start = course(point)
        val walked = course(east(12.0))
        val base = start.walkingCamera(null, 1080, 880, 2.6)
        val same = walked.walkingCamera(base, 1080, 880, 2.6)
        assertEquals(base, same)
        fun finish(from: GeoPoint) = assertNotNull(guidance(road, from, 100.0, 90.0).selected).path.last().project()
        val movement = same.screen(walked.current).x - base.screen(start.current).x
        assertTrue(movement > 15.0)
        assertEquals(movement, same.screen(finish(east(12.0))).x - base.screen(finish(point)).x, 0.01)
        val moved = course(east(80.0)).walkingCamera(same, 1080, 880, 2.6)
        assertEquals(east(80.0).project(), moved.center)
    }

    @Test
    fun walkingKeepsTheFlagInsideSmallAndLargeFramesAcrossAMeridian() {
        for (width in listOf(500, 1080)) for (distance in listOf(10, 100, 400, 5000)) {
            val height = 750
            var camera: Camera? = null
            for (step in 0..15) {
                val origin = GeoPoint(45.0, 179.99998).destination(90.0, distance * .05 * step)
                val run = projectSprint(origin, distance, step * 23.0, emptyList(), distance.toDouble(), null)
                camera = run.walkingCamera(camera, width, height, 2.5)
                val end = camera.screen(assertNotNull(run.finish))
                assertTrue(end.x in 65.0..width - 65.0 && end.y in 65.0..height - 65.0)
            }
        }
    }

    @Test
    fun incompleteRoadsAndMissingGraphsNeverProduceAFalseConfirmation() {
        val road = network(point, east(30.0))
        assertTrue(guidance(road, point, 100.0, 90.0).incomplete)
        assertNull(guidance(road, point, 100.0, 270.0).selected)
        assertNull(guidance(null, point, 100.0, 90.0).selected)
        assertTrue(guidance(road, point, 0.0, 90.0).choices.isEmpty())
    }

    @Test
    fun streetRequestsStayWithinTheVisibleWindow() {
        val center = Point(0.5, 0.5)
        val camera = Camera(center, 20_000_000.0, 1080, 720, 2.65)
        val clipped = VisibleArea(0.0, 0.0, 540.0, 360.0)
        assertEquals(listOf(TileId(14, 8191, 8191)), camera.streetTiles(clipped, center, 100))
        val none = VisibleArea(0.0, 0.0, 0.0, 0.0)
        assertTrue(camera.streetTiles(none, center, 100).isEmpty())
        val large = camera.copy(worldPx = 10_000.0)
        val ids = large.streetTiles(VisibleArea(0.0, 0.0, 1080.0, 720.0), center, 5000)
        assertTrue(ids.size in 1..9 && ids.all { it.z == 13 })
    }
}
