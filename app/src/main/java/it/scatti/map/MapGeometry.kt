package it.scatti.map

import it.scatti.core.GeoPoint
import it.scatti.core.SprintResult
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.min
import kotlin.math.round
import kotlin.math.tan

internal data class Point(val x: Double, val y: Double)
internal data class Track(val number: Int, val points: List<Point>)
internal data class TileId(val z: Int, val x: Int, val y: Int)
internal data class Tile(val id: TileId, val x: Double, val y: Double, val side: Double)
internal data class VisibleArea(val left: Double, val top: Double, val right: Double, val bottom: Double)

// Web Mercator, normalized to a world of width 1. Keep doubles until the final canvas transform.
// https://wiki.openstreetmap.org/wiki/Slippy_map_tilenames
internal fun GeoPoint.project(): Point {
    val lat = Math.toRadians(latitude.coerceIn(-85.05112878, 85.05112878))
    return Point((longitude + 180.0) / 360.0, ((1 - asinh(tan(lat)) / PI) / 2).coerceIn(0.0, 1.0))
}

internal fun projectTracks(results: List<SprintResult>): List<Track> {
    var anchor: Double? = null
    return results.mapNotNull { result ->
        val points = result.path.mapNotNull point@{ fix ->
            if (fix.latitude !in -90.0..90.0 || fix.longitude !in -180.0..180.0) {
                return@point null
            }
            val p = fix.project()
            // Longitudes on opposite sides of the date line can be just a few metres apart.
            val start = anchor ?: p.x.also { anchor = it }
            p.copy(x = p.x + round(start - p.x))
        }
        if (points.isEmpty()) null else Track(result.number, points)
    }
}

internal data class Camera(
    val center: Point,
    val worldPx: Double,
    val width: Int,
    val height: Int,
    val density: Double,
) {
    fun screen(p: Point) = Point(
        width / 2.0 + (p.x - center.x) * worldPx,
        height / 2.0 + (p.y - center.y) * worldPx,
    )

    fun transform(pivot: Point, pan: Point, zoom: Double, minimum: Double): Camera {
        val scale = (worldPx * zoom).coerceIn(minimum, maxOf(minimum, maxScale(density)))
        val dx = (pivot.x - width / 2.0) * (1 / worldPx - 1 / scale) - pan.x / scale
        val dy = (pivot.y - height / 2.0) * (1 / worldPx - 1 / scale) - pan.y / scale
        return copy(center = Point(center.x + dx, (center.y + dy).coerceIn(0.0, 1.0)), worldPx = scale)
    }

    /** Return only tiles intersecting the visible part of this map. */
    fun tiles(visible: VisibleArea, enabled: Boolean = true, zoom: Int? = null): List<Tile> {
        if (!enabled) return emptyList()
        val left = visible.left.coerceAtLeast(0.0)
        val top = visible.top.coerceAtLeast(0.0)
        val right = visible.right.coerceAtMost(width.toDouble())
        val bottom = visible.bottom.coerceAtMost(height.toDouble())
        if (left >= right || top >= bottom) return emptyList()

        val z = zoom ?: ceil(log2(worldPx / (256 * density))).toInt().coerceIn(0, 19)
        val count = 1 shl z
        val side = worldPx / count
        val originX = center.x * count - width / (2 * side)
        val originY = center.y * count - height / (2 * side)
        val x0 = floor(originX + left / side).toInt()
        val x1 = ceil(originX + right / side).toInt()
        val y0 = floor(originY + top / side).toInt().coerceAtLeast(0)
        val y1 = ceil(originY + bottom / side).toInt().coerceAtMost(count)
        return buildList {
            for (x in x0 until x1) for (y in y0 until y1) {
                val id = TileId(z, Math.floorMod(x, count), y)
                add(Tile(id, (x - originX) * side, (y - originY) * side, side))
            }
        }
    }

    companion object {
        // A very short sprint can magnify the level-19 image, never request a higher zoom.
        private fun maxScale(density: Double) = 256.0 * density * (1 shl 21)

        fun fit(tracks: List<Track>, width: Int, height: Int, density: Double): Camera {
            require(width > 0 && height > 0 && density > 0)
            var left = Double.POSITIVE_INFINITY
            var right = Double.NEGATIVE_INFINITY
            var top = Double.POSITIVE_INFINITY
            var bottom = Double.NEGATIVE_INFINITY
            for (track in tracks) for (p in track.points) {
                left = minOf(left, p.x)
                right = maxOf(right, p.x)
                top = minOf(top, p.y)
                bottom = maxOf(bottom, p.y)
            }
            require(left <= right && top <= bottom)
            val usableWidth = maxOf(width * 0.4, width - 68 * density)
            val usableHeight = maxOf(height * 0.4, height - 108 * density)
            val scale = min(usableWidth / (right - left), usableHeight / (bottom - top))
            val center = Point((left + right) / 2, (top + bottom) / 2)
            return Camera(center, scale.coerceAtMost(maxScale(density)), width, height, density)
        }
    }
}

/** Cycle through near-identical lines on repeated taps, including opposite-direction returns. */
internal fun Camera.pick(
    tracks: List<Track>,
    tap: Point,
    selected: Int?,
): Int? {
    val target = Point(
        center.x + (tap.x - width / 2.0) / worldPx,
        center.y + (tap.y - height / 2.0) / worldPx,
    )
    val distances = tracks.map { track ->
        var previous = track.points.first()
        val distanceSq = track.points.minOf { point ->
            val distance = distanceToSegmentSq(target, previous, point)
            previous = point
            distance
        }
        track.number to kotlin.math.sqrt(distanceSq) * worldPx / density
    }
    val nearest = distances.minOfOrNull { it.second } ?: return null
    if (nearest > 22.0) return null
    val candidates = distances.filter { it.second <= min(22.0, nearest + 3.0) }
    val index = candidates.indexOfFirst { it.first == selected }
    return if (index < 0) candidates.minBy { it.second }.first else candidates[(index + 1) % candidates.size].first
}

internal fun distanceToSegmentSq(p: Point, a: Point, b: Point): Double {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val lengthSq = dx * dx + dy * dy
    val t = if (lengthSq == 0.0) 0.0 else {
        (((p.x - a.x) * dx + (p.y - a.y) * dy) / lengthSq).coerceIn(0.0, 1.0)
    }
    val x = p.x - a.x - t * dx
    val y = p.y - a.y - t * dy
    return x * x + y * y
}
