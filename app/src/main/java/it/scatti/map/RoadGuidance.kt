package it.scatti.map

import it.scatti.core.GeoPoint
import it.scatti.core.RoadCourse
import it.scatti.core.RoadNetwork
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun angleBetween(a: Double, b: Double): Double = abs((a - b + 540.0) % 360.0 - 180.0)

internal fun compassLabel(degrees: Double): String = listOf(
    "Nord", "Nord-est", "Est", "Sud-est", "Sud", "Sud-ovest", "Ovest", "Nord-ovest",
)[(degrees / 45.0).roundToInt().mod(8)]

internal data class RoadGuidance(
    val choices: List<RoadCourse> = emptyList(),
    val selected: RoadCourse? = null,
    val remainingM: Double = 0.0,
) {
    val incomplete get() = selected != null && selected.lengthM + 0.1 < remainingM
    val reverseBearing: Double? get() = selected?.let { forward ->
        choices.firstOrNull { it != forward }?.bearing ?: (forward.bearing + 180.0) % 360.0
    }

    /** A tap on a bend follows the whole line even when its end points behind the start. */
    fun pick(camera: Camera, current: Point, tap: Point): Double {
        val heading = directionFromTap(camera.screen(current), tap)
        if (choices.isEmpty()) return heading
        val tracks = choices.mapIndexed { index, route ->
            Track(index, route.path.map { it.near(current) })
        }
        val closest = camera.pick(tracks, tap, null)
        val nearOrigin = camera.screen(current).let { hypot(it.x - tap.x, it.y - tap.y) < 20 * camera.density }
        if (closest != null && !nearOrigin) return choices[closest].bearing
        return choices.minBy { angleBetween(it.bearing, heading) }.bearing
    }
}

internal fun guidance(
    network: RoadNetwork?,
    current: GeoPoint,
    remainingM: Double,
    direction: Double?,
): RoadGuidance {
    if (network == null || remainingM <= 0) return RoadGuidance()
    val choices = network.choices(current, remainingM, direction)
    val road = choices.firstOrNull()?.path?.first() ?: return RoadGuidance()
    // At short distances the gap to a parallel street can exceed the remaining run.
    // In that case the measured heading is a better estimate than the road.
    val here = current.project()
    val snap = road.near(here)
    val gap = hypot(snap.x - here.x, snap.y - here.y) / current.worldUnitsPerMetre()
    if (gap > remainingM * 0.25) return RoadGuidance()
    // Keep the buttons in the same order when the selection changes. In motion, an
    // estimate behind the runner at a dead end would point them back along their track.
    val selected = choices.firstOrNull()?.takeIf {
        direction != null && angleBetween(direction, it.bearing) < 110
    }
    val ordered = choices.sortedBy {
        val radians = Math.toRadians(it.bearing)
        val x = sin(radians)
        if (abs(x) < 0.25) -cos(radians) else x
    }
    return RoadGuidance(ordered, selected, remainingM)
}

/** Use the tangent of a previously chosen bend while the start walks along that bend. */
internal fun RoadCourse.headingAt(point: GeoPoint): Double? {
    val here = point.project()
    var best = Double.POSITIVE_INFINITY
    var bearing: Double? = null
    var previous = path.first().near(here)
    for (i in 1 until path.size) {
        val next = path[i].near(here)
        val dx = next.x - previous.x
        val dy = next.y - previous.y
        val squared = dx * dx + dy * dy
        if (squared > 0) {
            val t = (((here.x - previous.x) * dx + (here.y - previous.y) * dy) / squared).coerceIn(0.0, 1.0)
            val gap = hypot(here.x - previous.x - t * dx, here.y - previous.y - t * dy)
            if (gap < best) {
                best = gap
                bearing = directionFromTap(previous, next)
            }
        }
        previous = next
    }
    return bearing?.takeIf { best < point.worldUnitsPerMetre() * 15 }
}

/** Keep the screen fixed for short walks so the blue dot visibly moves between GPS fixes. */
internal fun SprintProjection.walkingCamera(previous: Camera?, width: Int, height: Int, density: Double): Camera {
    val base = camera(width, height, density)
    val smallerSide = min(width, height).toDouble()
    val inset = min(40 * density, smallerSide * 0.22)
    val travel = min(26 * density, smallerSide * 0.095)
    val zoom = (smallerSide * 0.5 - inset - travel) / (courseRadius * 1.02)
    val frame = base.copy(worldPx = zoom)
    if (previous == null || previous.width != width || previous.height != height ||
        previous.density != density || abs(previous.worldPx / frame.worldPx - 1) > 0.01
    ) return frame
    val shiftPx = hypot(previous.center.x - current.x, previous.center.y - current.y) * previous.worldPx
    return if (shiftPx <= travel) previous else frame
}

/** Use the visible portion of the map, never request a ring of surrounding tiles. */
internal fun Camera.streetTiles(area: VisibleArea, position: Point, distanceM: Int): List<TileId> {
    val zoom = if (distanceM <= 1200) 14 else 13
    val current = screen(position)
    val limit = (1 shl zoom).toDouble()
    val side = worldPx / limit
    // At high latitudes or on a very wide display, restrict work to nearby visible tiles.
    val clipped = VisibleArea(
        maxOf(area.left, current.x - side), maxOf(area.top, current.y - side),
        minOf(area.right, current.x + side), minOf(area.bottom, current.y + side),
    )
    return tiles(clipped, zoom = zoom).map { it.id }.distinct()
}
