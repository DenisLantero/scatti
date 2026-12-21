package it.scatti.core

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot

internal fun GeoPoint.isValidPosition() = latitude in -90.0..90.0 && longitude in -180.0..180.0

internal fun Double.wrapDegrees(): Double = (this % 360.0 + 360.0) % 360.0
internal fun bearingChange(from: Double, to: Double) = (to - from + 180.0).wrapDegrees() - 180.0

internal fun GeoPoint.headingTo(other: GeoPoint): Double {
    val dx = bearingChange(longitude, other.longitude) * cos(Math.toRadians((latitude + other.latitude) / 2))
    return Math.toDegrees(atan2(dx, other.latitude - latitude)).wrapDegrees()
}

internal fun GeoPoint.along(other: GeoPoint, fraction: Double): GeoPoint = when {
    fraction <= 0.0 -> this
    fraction >= 1.0 -> other
    else -> GeoPoint(
        latitude + (other.latitude - latitude) * fraction,
        (longitude + bearingChange(longitude, other.longitude) * fraction + 180.0).wrapDegrees() - 180.0,
    )
}

// A local plane for nearby vector tiles. Final course lengths use GeoPoint.distanceTo.
internal class LocalPlane(private val origin: GeoPoint) {
    private val north = Math.PI * 6_371_008.8 / 180.0
    private val east = north * cos(Math.toRadians(origin.latitude))

    fun project(point: GeoPoint) = Vertex(
        point, bearingChange(origin.longitude, point.longitude) * east,
        (point.latitude - origin.latitude) * north,
    )
}

internal class Vertex(val point: GeoPoint, val x: Double, val y: Double) {
    fun distance(other: Vertex): Double = hypot(x - other.x, y - other.y)
}
