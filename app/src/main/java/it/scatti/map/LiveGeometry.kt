package it.scatti.map

import it.scatti.core.GeoPoint
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin

// Same spherical radius as the distance model. Nothing here feeds the session engine.
private const val EARTH_RADIUS_M = 6_371_008.8
private fun Double.degrees360() = ((Math.toDegrees(this) % 360.0) + 360.0) % 360.0

/** Web Mercator is conformal, with screen y increasing towards the south. */
internal fun directionFromTap(start: Point, tap: Point): Double {
    if (tap == start) return 0.0
    return atan2(tap.x - start.x, start.y - tap.y).degrees360()
}

internal fun GeoPoint.destination(bearing: Double, metres: Double): GeoPoint {
    if (metres <= 0.0) return this
    val angular = metres / EARTH_RADIUS_M
    val lat = Math.toRadians(latitude)
    val heading = Math.toRadians(bearing)
    val nextLat = asin(
        (sin(lat) * cos(angular) + cos(lat) * sin(angular) * cos(heading)).coerceIn(-1.0, 1.0),
    )
    val deltaLon = atan2(
        sin(heading) * sin(angular) * cos(lat),
        cos(angular) - sin(lat) * sin(nextLat),
    )
    return GeoPoint(Math.toDegrees(nextLat), (longitude + Math.toDegrees(deltaLon) + 540.0) % 360.0 - 180.0)
}

internal fun GeoPoint.worldUnitsPerMetre(): Double {
    val latitudeRad = Math.toRadians(latitude.coerceIn(-85.05112878, 85.05112878))
    return 1.0 / (2 * PI * EARTH_RADIUS_M * cos(latitudeRad))
}

/** A local projection keeps the trail continuous when it crosses the antimeridian. */
internal fun GeoPoint.near(start: Point): Point {
    val p = project()
    return p.copy(x = p.x + round(start.x - p.x))
}

internal data class SprintProjection(
    val trail: List<Point>,
    val finish: Point?,
    val heading: Double?,
    val remainingMetres: Double,
    val remainingRadius: Double,
    val accuracyRadius: Double,
    val courseRadius: Double,
) {
    val start get() = trail.first()
    val current get() = trail.last()

    /** In motion, fit the trail and flag. Keep the unzoomed circle when there is no heading yet. */
    fun runningCamera(width: Int, height: Int, density: Double, future: List<Point> = emptyList()): Camera {
        val wide = camera(width, height, density)
        val end = finish ?: return wide
        val route = Track(1, trail + future + end)
        val frame = Camera.fit(listOf(route), width, height, density)
        // Leave the corners free for the compass, the top of the flag and map attribution.
        // Stepped zoom avoids tiny scale changes between consecutive fixes on a straight.
        val ratio = (frame.worldPx * 0.88 / wide.worldPx).coerceIn(1.0, 3.0)
        if (ratio < 1.1) return wide
        val scale = wide.worldPx * floor(ratio * 10.0) / 10.0
        val grid = 4 * density / scale
        val center = Point(round(frame.center.x / grid) * grid, round(frame.center.y / grid) * grid)
        return wide.copy(center = center, worldPx = scale)
    }

    /** Frame every possible initial direction identically. Zoom out in steps only for GPS drift. */
    fun camera(width: Int, height: Int, density: Double): Camera {
        val usable = min(width, height).toDouble()
        val radiusPx = maxOf(usable * 0.25, usable / 2 - 40 * density)
        fun radius(p: Point) = hypot(p.x - start.x, p.y - start.y)
        val predicted = finish?.let(::radius) ?: (radius(current) + remainingRadius)
        val extent = maxOf(predicted, trail.maxOf(::radius))
        // 1% also covers the small change in Mercator scale over a 5 km sprint.
        val factor = if (extent <= courseRadius * 1.01) 1.01 else ceil(10 * extent / courseRadius) / 10
        return Camera(start, radiusPx / (courseRadius * factor), width, height, density)
    }
}

internal fun projectSprint(
    origin: GeoPoint,
    distanceM: Int,
    bearing: Double?,
    path: List<GeoPoint>,
    remainingM: Double,
    accuracyM: Double?,
): SprintProjection {
    val start = origin.project()
    var current = origin
    val trail = buildList {
        add(start)
        for (fix in path) {
            if (fix.latitude !in -90.0..90.0 || fix.longitude !in -180.0..180.0) continue
            if (fix != current) add(fix.near(start))
            current = fix
        }
    }
    val units = current.worldUnitsPerMetre()
    val accuracy = accuracyM?.takeIf { it.isFinite() && it > 0 } ?: 0.0
    val distance = distanceM.toDouble().coerceAtLeast(1.0)
    val remaining = if (remainingM.isFinite()) remainingM.coerceIn(0.0, distance) else distance
    val heading = recentDirection(trail, units * (accuracy * 1.25).coerceIn(5.0, 10.0))
        ?: bearing?.takeIf(Double::isFinite)?.let { ((it % 360.0) + 360.0) % 360.0 }
    val finish = when {
        remaining == 0.0 -> trail.last()
        heading != null -> current.destination(heading, remaining).near(start)
        else -> null
    }
    return SprintProjection(
        trail, finish, heading, remaining, remaining * units, accuracy * units,
        distance * origin.worldUnitsPerMetre(),
    )
}

/**
 * Walk backward in spatial steps instead of counting fixes, since GPS cadence varies.
 * Ignore tiny displacements. Average up to three recent directions, newest first.
 * At a bend sharper than 60 degrees, stop before the old leg can pull the flag back.
 */
private fun recentDirection(trail: List<Point>, step: Double): Double? {
    var end = trail.last()
    var x = 0.0
    var y = 0.0
    var count = 0
    for (i in trail.lastIndex - 1 downTo 0) {
        val p = trail[i]
        val dx = end.x - p.x
        val dy = end.y - p.y
        val length = hypot(dx, dy)
        if (length + 1e-14 < step) continue
        if (count > 0 && dx * x + dy * y < length * hypot(x, y) * 0.5) break
        val weight = 3 - count
        x += weight * dx / length
        y += weight * dy / length
        count++
        if (count == 3) break
        end = p
    }
    return if (count > 0) atan2(x, -y).degrees360() else null
}
