package it.scatti.core

import kotlin.math.*
import kotlin.test.*

class RoadNetworkTest {
    private fun p(x: Number, y: Number = 0) = fix(0, x.toDouble(), y.toDouble()).point
    private fun road(vararg points: GeoPoint, name: String? = "Corso", kind: String = "residential", level: Int = 0) =
        RoadLine(points.toList(), name, kind, level)

    private fun checkCourse(course: RoadCourse, heading: Double, length: Double, end: GeoPoint) {
        assertTrue(abs(bearingChange(course.bearing, heading)) < 0.01, "bearing = ${course.bearing}")
        assertEquals(length, course.lengthM, 0.01)
        assertTrue(course.path.last().distanceTo(end) < 0.01, "end = ${course.path.last()}")
        val lengths = course.path.zipWithNext(GeoPoint::distanceTo)
        assertTrue(lengths.all { it > 1e-5 }, "duplicated point in ${course.path}")
        assertEquals(length, lengths.sum(), 0.01)
    }

    @Test
    fun projectsOnTheRoadAndFollowsBothBendsToTheRequestedLength() {
        val network = RoadNetwork(listOf(road(p(-40, -100), p(-40), p(30), p(30, 50), p(90, 50))))
        val choices = network.choices(p(0, 3), 100.0, bearing = 92.0)
        assertEquals(2, choices.size)
        assertTrue(choices.all { it.path.first().distanceTo(p(0)) < 0.01 && it.name == "Corso" })
        checkCourse(choices.first(), 90.0, 100.0, p(50, 50))
        checkCourse(choices.last(), 270.0, 100.0, p(-40, -60))
        assertEquals(listOf(p(30), p(30, 50)), choices.first().path.subList(1, 3))
    }

    @Test
    fun aNewWalkingPositionMovesTheFinishAndBearingReordersBothChoices() {
        val network = RoadNetwork(listOf(road(p(-200), p(60), p(60, 200))))
        val start = network.choices(p(0), 100.0, 450.0)
        checkCourse(start.first(), 90.0, 100.0, p(60, 40))
        val moved = network.choices(p(12, -2), 100.0, -89.0)
        checkCourse(moved.first(), 270.0, 100.0, p(-88))
        checkCourse(moved.last(), 90.0, 100.0, p(60, 52))
    }

    @Test
    fun nearestProjectionStaysOnTheCurrentLegEvenWhenHeadingPointsAroundTheCorner() {
        val network = RoadNetwork(listOf(road(p(-50), p(0), p(0, 60))))
        val legs = network.choices(p(-1), 20.0, 0.0)
        assertEquals(2, legs.size)
        assertTrue(legs.all { it.path.first().distanceTo(p(-1)) < 0.01 })
        checkCourse(legs.single { it.bearing < 180.0 }, 90.0, 20.0, p(0, 19))
    }

    @Test
    fun atTheExactVertexOnlyTheActualDirectionsAreOffered() {
        val network = RoadNetwork(listOf(road(p(-50), p(0), p(0), p(0, 60))))
        val options = network.choices(p(0), 20.0, 355.0)
        assertEquals(2, options.size)
        checkCourse(options[0], 0.0, 20.0, p(0, 20))
        checkCourse(options[1], 270.0, 20.0, p(-20))
    }

    @Test
    fun atAnIntersectionDirectionChoosesTheStreetThenItsTwoSenses() {
        val network = RoadNetwork(
            listOf(
                road(p(-150), p(150), name = "Orizzontale"),
                road(p(0, -150), p(0, 150), name = "Verticale"),
            ),
        )
        val north = network.choices(p(0), 50.0, 359.0)
        assertEquals(listOf("Verticale", "Verticale"), north.map { it.name })
        checkCourse(north.first(), 0.0, 50.0, p(0, 50))
        checkCourse(north.last(), 180.0, 50.0, p(0, -50))
        val west = network.choices(p(0), 50.0, 260.0)
        checkCourse(west.first(), 270.0, 50.0, p(-50))
        checkCourse(west.last(), 90.0, 50.0, p(50))
    }

    @Test
    fun keepsTheNamedStreetAtAForkEvenIfItTurnsAndTheOtherBranchIsStraight() {
        val network = RoadNetwork(
            listOf(
                road(p(-100), p(30), name = "Via A"),
                road(p(30), p(180), name = "Secondaria"),
                road(p(30, 90), p(30), name = " via a "),
            ),
        )
        val course = network.choices(p(0), 100.0, 90.0).first()
        checkCourse(course, 90.0, 100.0, p(30, 70))
        assertEquals("Via A", course.name)
    }

    @Test
    fun aMissingNameOnOneTileDoesNotLoseTheStreetAtTheNextFork() {
        val network = RoadNetwork(
            listOf(
                road(p(-100), p(20), name = "Via A"),
                road(p(20), p(40), name = null),
                road(p(40), p(140), name = "Via B"),
                road(p(40), p(40, 100), name = "Via A"),
            ),
        )
        val course = network.choices(p(0), 100.0, 90.0).first()
        checkCourse(course, 90.0, 100.0, p(40, 60))
    }

    @Test
    fun aCurvedPathUsesTheSumOfItsLegsAndClipsInsideTheLastOne() {
        val radius = 65.0
        val arc = (0..72).map { i ->
            val angle = PI * i / 72
            p(radius * sin(angle), radius * (1 - cos(angle)))
        }
        val network = RoadNetwork(listOf(RoadLine(arc, kind = "path")))
        val course = network.choices(arc.first(), 100.0, 90.0).first()
        val angle = 100.0 / radius
        val expected = p(radius * sin(angle), radius * (1 - cos(angle)))
        assertTrue(course.path.size > 30)
        assertEquals(100.0, course.path.zipWithNext(GeoPoint::distanceTo).sum(), 0.01)
        assertTrue(course.path.last().distanceTo(expected) < 0.05)
        assertTrue(course.path.first().distanceTo(course.path.last()) < 95.0)
    }

    @Test
    fun joinsReversedTilePiecesAndBufferedOverlapsWithoutBacktracking() {
        val network = RoadNetwork(
            listOf(
                road(p(-100), p(30)),
                road(p(60), p(30.7)),
                road(p(50), p(75), p(95)),
                road(p(130), p(95)),
                road(p(30), p(-100)),
            ),
        )
        val choices = network.choices(p(0), 120.0, 90.0)
        assertEquals(2, choices.size)
        checkCourse(choices.first(), 90.0, 120.0, p(120))
        assertTrue(choices.first().path.zipWithNext().all { (a, b) -> a.longitude < b.longitude })
        checkCourse(choices.last(), 270.0, 100.0, p(-100))
    }

    @Test
    fun bridgeAndUnderpassCanContinueAtMatchingEndpointsOnly() {
        for (level in listOf(-1, 1)) {
            val connected = RoadNetwork(
                listOf(
                    road(p(-100), p(20)),
                    road(p(70), p(20), level = level),
                    road(p(70), p(150)),
                ),
            )
            checkCourse(connected.choices(p(0), 100.0, 90.0).first(), 90.0, 100.0, p(100))

            val crossing = RoadNetwork(
                listOf(
                    road(p(-100), p(20)),
                    road(p(20, -100), p(20, 100), level = level),
                ),
            )
            checkCourse(crossing.choices(p(0), 100.0, 90.0).first(), 90.0, 20.0, p(20))
        }
    }

    @Test
    fun nearbyFootpathHasPriorityAndMotorwaysAreIgnored() {
        val network = RoadNetwork(
            listOf(
                road(p(-100), p(100), name = "Autostrada", kind = "motorway"),
                road(p(-100, 1), p(100, 1), name = "Via", kind = "primary"),
                road(p(-100, 3), p(100, 3), name = null, kind = "footway"),
            ),
        )
        val paths = network.choices(p(0), 60.0, 90.0)
        assertEquals(2, paths.size)
        assertTrue(paths.all { it.name == null })
        checkCourse(paths.first(), 90.0, 60.0, p(60, 3))
    }

    @Test
    fun partialLengthsAreKeptWithoutInventingAConnectionAcrossAGap() {
        val network = RoadNetwork(
            listOf(
                road(p(-60), p(25)),
                road(p(40), p(140)),
                road(p(25), p(-60)),
            ),
        )
        val paths = network.choices(p(0), 100.0, 90.0)
        checkCourse(paths.first(), 90.0, 25.0, p(25))
        checkCourse(paths.last(), 270.0, 60.0, p(-60))
        assertEquals(1, network.choices(p(-60), 100.0).size)
    }

    @Test
    fun neverJumpsToAParallelStreetWithADifferentName() {
        val network = RoadNetwork(
            listOf(
                road(p(-80), p(30), name = "Alta"),
                road(p(-80, 1.8), p(150, 1.8), name = "Bassa"),
            ),
        )
        val partial = network.choices(p(0), 120.0, 90.0).first()
        checkCourse(partial, 90.0, 30.0, p(30))
    }

    @Test
    fun anExactDistanceAtAVertexDoesNotCreateAMicroscopicFinalEdge() {
        val network = RoadNetwork(listOf(road(p(-40), p(30), p(30, 70), p(60, 70))))
        val course = network.choices(p(0), 100.0, 90.0).first()
        checkCourse(course, 90.0, 100.0, p(30, 70))
        assertEquals(3, course.path.size)
    }

    @Test
    fun closedCourseStopsAtTheOriginalProjectionInsteadOfDuplicatingLaps() {
        val loop = road(p(-20), p(20), p(20, 40), p(-20, 40), p(-20))
        val network = RoadNetwork(listOf(loop))
        val partial = network.choices(p(0), 150.0, 90.0)
        checkCourse(partial.first(), 90.0, 150.0, p(-10))
        checkCourse(partial.last(), 270.0, 150.0, p(10))
        val lap = network.choices(p(0), 400.0, 90.0)
        checkCourse(lap.first(), 90.0, 160.0, p(0))
        checkCourse(lap.last(), 270.0, 160.0, p(0))
    }

    @Test
    fun malformedGeometryAndDistantRoadsCannotProduceACourse() {
        val invalid = GeoPoint(Double.NaN, 0.0)
        val network = RoadNetwork(listOf(road(p(0), invalid, p(20)), road(p(-80, 40), p(80, 40)), road(p(0), p(0))))
        assertTrue(network.choices(p(0), 100.0).isEmpty())
        assertTrue(network.choices(invalid, 100.0).isEmpty())
        assertTrue(network.choices(p(0, 40), 0.0).isEmpty())
        assertTrue(network.choices(p(0, 40), Double.NaN).isEmpty())
        assertTrue(RoadNetwork(emptyList()).choices(p(0), 100.0).isEmpty())
    }

    @Test
    fun handlesHighLatitudeAndDateLineWithoutAnAroundTheWorldShortcut() {
        val start = GeoPoint(70.0, 179.9999)
        fun across(metres: Double): GeoPoint {
            val offset = Math.toDegrees(metres / (6_371_008.8 * cos(Math.toRadians(start.latitude))))
            return GeoPoint(start.latitude, (start.longitude + offset + 540.0) % 360.0 - 180.0)
        }
        val network = RoadNetwork(listOf(road(across(-200.0), across(200.0))))
        val options = network.choices(start, 100.0, 90.0)
        checkCourse(options.first(), 90.0, 100.0, across(100.0))
        checkCourse(options.last(), 270.0, 100.0, across(-100.0))
    }

    @Test
    fun findsTheMiddleOfLongSegmentsInADenseNetwork() {
        val lines = List(10_000) { i -> road(p(-500, 60 + i), p(500, 60 + i)) } +
            road(p(-5_000), p(5_000), name = "Lunga")
        val network = RoadNetwork(lines)
        for (i in -50..50) {
            val x = i * 30
            val forward = network.choices(p(x, 12), 100.0, 90.0).first()
            assertEquals("Lunga", forward.name)
            checkCourse(forward, 90.0, 100.0, p(x + 100))
        }
    }
}
