package it.scatti.map

import it.scatti.core.GeoPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveGeometryTest {
    private val origin = GeoPoint(45.0, 12.0)

    @Test
    fun nearAndFarTapsSelectOnlyDirection() {
        val center = Point(350.0, 200.0)
        val directions = listOf(
            Point(0.0, -1.0), Point(1.0, -1.0), Point(1.0, 0.0), Point(1.0, 1.0),
            Point(0.0, 1.0), Point(-1.0, 1.0), Point(-1.0, 0.0), Point(-1.0, -1.0),
        )
        for ((i, d) in directions.withIndex()) for (radius in listOf(1.0, 150.0)) {
            val tap = Point(center.x + radius * d.x, center.y + radius * d.y)
            val direction = directionFromTap(center, tap)
            assertEquals(45.0 * i, direction, 1e-10)
            assertEquals(100.0, metres(origin, origin.destination(direction, 100.0)), 1e-5)
        }
    }

    @Test
    fun projectedDistanceMatchesEachPresetEvenAtHighLatitudeAndDateline() {
        for (lat in listOf(0.0, -45.0, 79.0)) for (lon in listOf(0.0, 179.99999, -179.99999)) {
            val from = GeoPoint(lat, lon)
            for (distance in listOf(10, 100, 200, 400, 5000)) for (heading in 0 until 360 step 15) {
                val to = from.destination(heading.toDouble(), distance.toDouble())
                assertEquals(distance.toDouble(), metres(from, to), 1e-4)
                assertTrue(to.longitude >= -180.0 && to.longitude < 180.0)
                val run = projectSprint(from, distance, heading.toDouble(), emptyList(), distance.toDouble(), 4.0)
                assertTrue(abs(assertNotNull(run.finish).x - run.start.x) < 0.01)
            }
        }
    }

    @Test
    fun cameraStaysFixedForAllTapsAndFlagFitsInsideSmallAndTallMaps() {
        val area = VisibleArea(0.0, 0.0, 1080.0, 1800.0)
        for (height in listOf(630, 810, 1600)) for (distance in listOf(10, 100, 400, 5000)) {
            val preview = projectSprint(origin, distance, null, emptyList(), distance.toDouble(), null)
            assertNull(preview.finish)
            val camera = preview.camera(1080, height, 3.0)
            for (degrees in 0 until 360 step 5) {
                val directed = projectSprint(origin, distance, degrees.toDouble(), emptyList(), distance.toDouble(), 3.0)
                val second = directed.camera(1080, height, 3.0)
                assertEquals(camera, second)
                assertEquals(camera.tiles(area), second.tiles(area))
                val flag = camera.screen(assertNotNull(directed.finish))
                assertTrue(flag.x in 90.0..990.0)
                assertTrue(flag.y in 90.0..(height - 110.0))
            }
        }
    }

    @Test
    fun withoutAChosenCourseAnEarlyNoisyFixShowsARingInsteadOfAnArbitraryDirection() {
        val path = listOf(offset(1, 2), offset(2, 1), offset(-1, -1))
        val noChoice = projectSprint(origin, 100, null, path, 98.0, 4.0)
        assertNull(noChoice.heading)
        assertNull(noChoice.finish)
        assertTrue(noChoice.accuracyRadius > 0)
        assertEquals(98.0 / 4.0, noChoice.remainingRadius / noChoice.accuracyRadius, 1e-7)
        val prior = projectSprint(origin, 100, -90.0, path, 98.0, 4.0)
        assertEquals(270.0, prior.heading)
        assertTrue(assertNotNull(prior.finish).x < prior.current.x)
    }

    @Test
    fun actualMotionReplacesChosenBearingAndProjectsFromCurrentFix() {
        val path = listOf(origin, offset(6, 0), offset(12, 0), offset(18, 0), offset(24, 0))
        val run = projectSprint(origin, 100, 315.0, path, 76.0, 3.0)
        assertEquals(90.0, assertNotNull(run.heading), 0.01)
        val expected = path.last().destination(90.0, 76.0).project()
        val end = assertNotNull(run.finish)
        assertEquals(expected.x, end.x, 1e-9)
        assertEquals(expected.y, end.y, 1e-9)
        val done = projectSprint(origin, 100, 315.0, path, -0.5, 3.0)
        assertEquals(done.current, done.finish)
        assertEquals(0.0, done.remainingRadius)
    }

    @Test
    fun northboundTurnDiscardsTheOldEastboundLeg() {
        val path = listOf(offset(6, 0), offset(12, 0), offset(18, 0), offset(18, 6), offset(18, 12))
        val run = projectSprint(origin, 100, 90.0, path, 70.0, 3.0)
        val heading = assertNotNull(run.heading)
        assertTrue(heading < 1.0 || heading > 359.0)
        assertTrue(assertNotNull(run.finish).y < run.current.y)
    }

    @Test
    fun returnLegProjectsWestBeforeRunnerPassesTheOrigin() {
        val path = listOf(offset(6, 0), offset(12, 0), offset(18, 0), offset(12, 0), offset(6, 0))
        val run = projectSprint(origin, 100, 90.0, path, 70.0, 3.0)
        assertEquals(270.0, assertNotNull(run.heading), 0.01)
        assertTrue(assertNotNull(run.finish).x < run.start.x)
    }

    @Test
    fun oneShortLateralDisplacementDoesNotSwingTheFlagSideways() {
        val path = listOf(offset(6, 0), offset(12, 0), offset(18, 0), offset(19, 2))
        val run = projectSprint(origin, 100, null, path, 81.0, 4.0)
        assertEquals(90.0, assertNotNull(run.heading), 10.0)
    }

    @Test
    fun mapExpandsForDriftButReusesTheSameTilesUnderOrdinaryMotion() {
        val area = VisibleArea(0.0, 0.0, 800.0, 450.0)
        val start = projectSprint(origin, 100, 90.0, emptyList(), 100.0, 2.0).camera(800, 450, 2.0)
        val initialTiles = start.tiles(area)
        assertTrue(initialTiles.isNotEmpty())
        assertTrue(start.tiles(area, enabled = false).isEmpty())
        for (step in 1..99) {
            val path = listOf(offset(step, 0))
            val run = projectSprint(origin, 100, 90.0, path, 100.0 - step, 2.0)
            assertEquals(initialTiles, run.camera(800, 450, 2.0).tiles(area))
        }
        val drift = projectSprint(origin, 100, null, listOf(offset(0, 125)), 5.0, 7.0)
        val wide = drift.camera(800, 450, 2.0)
        assertTrue(wide.worldPx < start.worldPx)
        assertTrue(wide.screen(assertNotNull(drift.finish)).y > 70.0)
    }

    @Test
    fun datelineHeadingAndCameraStayLocal() {
        val from = GeoPoint(10.0, 179.99999)
        val moved = from.destination(90.0, 20.0)
        val run = projectSprint(from, 100, null, listOf(from, moved), 80.0, 2.0)
        assertTrue(run.current.x > run.start.x)
        assertEquals(90.0, assertNotNull(run.heading), 0.01)
        val camera = run.camera(720, 440, 2.0)
        assertTrue(camera.screen(run.current).x in 380.0..410.0)
    }

    @Test
    fun runningCameraFitsTheEntireRouteEvenOnATurn() {
        for ((width, height) in listOf(1080 to 840, 840 to 600, 800 to 1000)) {
            for (bearing in 0 until 360 step 15) {
                val turn = origin.destination(bearing.toDouble(), 38.0)
                val runner = turn.destination(bearing + 90.0, 25.0)
                val course = projectSprint(origin, 100, null, listOf(turn, runner), 37.0, 5.0)
                val camera = course.runningCamera(width, height, 3.0)
                val end = assertNotNull(course.finish)
                for (p in course.trail + end) {
                    val pixel = camera.screen(p)
                    assertTrue(pixel.x in 60.0..width - 60.0)
                    assertTrue(pixel.y in 85.0..height - 85.0)
                }
            }
        }
        val run = projectSprint(origin, 100, 90.0, listOf(offset(60, 0)), 40.0, 3.0)
        val c = run.runningCamera(1080, 810, 3.0)
        assertTrue(c.screen(assertNotNull(run.finish)).x - c.screen(run.start).x >= 660)
        val unplanned = projectSprint(origin, 100, null, emptyList(), 100.0, 3.0)
        assertEquals(unplanned.camera(1080, 810, 3.0), unplanned.runningCamera(1080, 810, 3.0))
    }

    private fun offset(eastM: Int, northM: Int): GeoPoint =
        origin.destination(if (eastM < 0) 270.0 else 90.0, abs(eastM.toDouble()))
            .destination(if (northM < 0) 180.0 else 0.0, abs(northM.toDouble()))

    // Independent inverse check using the haversine formula.
    private fun metres(a: GeoPoint, b: GeoPoint): Double {
        val p = a.latitude * PI / 180
        val q = b.latitude * PI / 180
        val x = sin((b.longitude - a.longitude) * PI / 360) * kotlin.math.sqrt(cos(p) * cos(q))
        return 2 * 6_371_008.8 * asin(hypot(x, sin((q - p) / 2)))
    }
}
