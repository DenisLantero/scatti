package it.scatti.map

import it.scatti.core.GeoPoint
import it.scatti.core.SprintResult
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapGeometryTest {
    private fun sprint(number: Int, vararg points: GeoPoint) =
        SprintResult(number, 15500, weakGps = false, points.toList())

    @Test
    fun mercatorOriginAndPolesAreFinite() {
        assertEquals(Point(0.5, 0.5), GeoPoint(0.0, 0.0).project())
        assertEquals(Point(0.0, 0.0), GeoPoint(90.0, -180.0).project())
        assertEquals(Point(1.0, 1.0), GeoPoint(-90.0, 180.0).project())
        assertEquals(0.25, GeoPoint(66.5132604431, 0.0).project().y, 1e-10)
    }

    @Test
    fun keepsDisconnectedSprintsSeparateAndRejectsBrokenCoordinates() {
        val results = listOf(
            sprint(1, GeoPoint(46.0, 2.0), GeoPoint(46.001, 2.0)),
            sprint(2, GeoPoint(100.0, -500.0), GeoPoint(Double.NaN, 0.0)),
            sprint(3),
            sprint(4, GeoPoint(46.004, 2.0), GeoPoint(46.005, 2.0)),
        )
        val tracks = projectTracks(results)
        assertEquals(listOf(1, 4), tracks.map { it.number })
        val camera = Camera.fit(tracks, 400, 400, 1.0)
        assertNull(camera.pick(tracks, Point(200.0, 200.0), null))
        assertTrue(camera.screen(tracks.last().points.last()).y < camera.screen(tracks.first().points.first()).y)
    }

    @Test
    fun boundingBoxPreservesMarginsForAllSprints() {
        val tracks = projectTracks(
            listOf(
                sprint(1, GeoPoint(45.0, 12.0), GeoPoint(45.001, 12.0005)),
                sprint(2, GeoPoint(45.001, 12.002), GeoPoint(45.002, 12.002)),
            ),
        )
        val camera = Camera.fit(tracks, 960, 600, 2.5)
        for (p in tracks.flatMap { it.points }) {
            val position = camera.screen(p)
            assertTrue(position.x in 84.999..875.001)
            assertTrue(position.y in 134.999..465.001)
        }
    }

    @Test
    fun datelineProducesShortTrackAndWrappedTileColumns() {
        val tracks = projectTracks(listOf(sprint(1, GeoPoint(0.0, 179.999), GeoPoint(0.0, -179.999))))
        val points = tracks.single().points
        assertTrue(abs(points.first().x - points.last().x) < 0.00001)
        val camera = Camera.fit(tracks, 400, 240, 1.0)
        val tiles = camera.tiles(VisibleArea(0.0, 0.0, 400.0, 240.0))
        assertTrue(tiles.all { it.id.x in 0 until (1 shl it.id.z) })
        assertTrue(tiles.any { it.id.x == 0 })
        assertTrue(tiles.any { it.id.x == (1 shl it.id.z) - 1 })
    }

    @Test
    fun singlePointRendersWithoutRequestingUnsupportedZoom() {
        val tracks = projectTracks(listOf(sprint(2, GeoPoint(0.0, 0.0))))
        val camera = Camera.fit(tracks, 720, 440, 2.0)
        assertTrue(camera.worldPx.isFinite())
        assertEquals(2, camera.pick(tracks, Point(360.0, 220.0), null))
        assertNull(camera.pick(tracks, Point(360.0, 267.0), 2))
        assertEquals(setOf(19), camera.tiles(VisibleArea(0.0, 0.0, 720.0, 440.0)).map { it.id.z }.toSet())
    }

    @Test
    fun clipsTileRequestsToVisibleWindowWithoutExtraBorder() {
        val camera = Camera(Point(0.5, 0.5), 1024.0, 512, 512, 1.0)
        val tile = camera.tiles(VisibleArea(0.0, 0.0, 256.0, 256.0)).single()
        assertEquals(Tile(TileId(2, 1, 1), 0.0, 0.0, 256.0), tile)
        assertEquals(4, camera.tiles(VisibleArea(-10.0, 0.0, 513.0, 512.0)).size)
        assertTrue(camera.tiles(VisibleArea(0.0, 512.0, 512.0, 612.0)).isEmpty())
    }

    @Test
    fun repeatedTapsCycleThroughOverlappingOutAndBackSprints() {
        val a = Point(0.40, 0.5)
        val b = Point(0.60, 0.5)
        val tracks = listOf(
            Track(1, listOf(a, a, b)),
            Track(2, listOf(b, a)),
            Track(3, listOf(a.copy(y = 0.51), b.copy(y = 0.51))),
        )
        val camera = Camera(Point(0.5, 0.5), 1000.0, 400, 240, 1.0)
        val middle = Point(200.0, 120.0)
        assertEquals(1, camera.pick(tracks, middle, null))
        assertEquals(2, camera.pick(tracks, middle, 1))
        assertEquals(1, camera.pick(tracks, middle, 2))
        assertEquals(3, camera.pick(tracks, Point(200.0, 130.0), 2))
        assertNull(camera.pick(tracks, Point(60.0, 120.0), null))
    }

    @Test
    fun curvedRouteCanBePickedAlongTheBendButNotAcrossTheShortcut() {
        val track = Track(7, listOf(Point(0.40, 0.5), Point(0.5, 0.40), Point(0.60, 0.5)))
        val camera = Camera(Point(0.5, 0.5), 1000.0, 400, 240, 1.0)
        assertEquals(7, camera.pick(listOf(track), Point(150.0, 70.0), null))
        assertEquals(7, camera.pick(listOf(track), Point(250.0, 70.0), null))
        assertNull(camera.pick(listOf(track), Point(200.0, 120.0), null))
    }

    @Test
    fun fitKeepsTilesAndPathsAlignedAcrossDensitiesAndFractionalZooms() {
        val tracks = projectTracks(
            listOf(sprint(1, GeoPoint(45.1234, 12.9876), GeoPoint(45.1239, 12.9879))),
        )
        for (density in listOf(1.0, 1.5, 2.625, 4.0)) {
            val fit = Camera.fit(tracks, 1080, 650, density)
            for (factor in listOf(1.0, 1.03, 1.15)) {
                val camera = fit.transform(Point(540.0, 325.0), Point(0.0, 0.0), factor, fit.worldPx)
                val tiles = camera.tiles(VisibleArea(0.0, 0.0, 1080.0, 650.0))
                for (p in tracks.single().points) {
                    val screen = camera.screen(p)
                    val tile = tiles.single {
                        screen.x >= it.x && screen.x < it.x + it.side &&
                            screen.y >= it.y && screen.y < it.y + it.side
                    }
                    val columns = 1 shl tile.id.z
                    assertEquals(screen.x, tile.x + (p.x * columns - tile.id.x) * tile.side, 1e-5)
                    assertEquals(screen.y, tile.y + (p.y * columns - tile.id.y) * tile.side, 1e-5)
                }
            }
        }
    }

    @Test
    fun zoomKeepsThePivotInPlaceAndPanFollowsTheFingers() {
        val camera = Camera(Point(0.5, 0.5), 1024.0, 500, 300, 1.0)
        val p = Point(0.45, 0.55)
        val pivot = camera.screen(p)
        val zoomed = camera.transform(pivot, Point(5.0, 10.0), 2.0, 1024.0)
        assertEquals(pivot.x + 5, zoomed.screen(p).x, 1e-8)
        assertEquals(pivot.y + 10, zoomed.screen(p).y, 1e-8)
        assertEquals(1024.0, zoomed.transform(pivot, Point(0.0, 0.0), 0.2, 1024.0).worldPx)
    }

    @Test
    fun tileRequestContainsOnlyPublicTileCoordinatesAndIdentifiesTheApp() {
        val request = TileId(12, 144, 221).asRequest()
        assertEquals("https://tile.openstreetmap.org/12/144/221.png", request.url.toString())
        assertEquals("ScattiAndroid/1.0 (+https://github.com/DenisLantero/scatti)", request.header("User-Agent"))
        assertNull(request.header("Referer"))
        assertFalse(request.cacheControl.noCache)
        assertNull(request.body)
    }
}
