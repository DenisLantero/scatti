package it.scatti.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class RoadLine(
    val points: List<GeoPoint>,
    val name: String? = null,
    val kind: String = "",
    val level: Int = 0,
)

data class RoadCourse(
    val path: List<GeoPoint>,
    val bearing: Double,
    val name: String?,
    val lengthM: Double,
)

/**
 * Local, bidirectional pedestrian previews. The graph follows each polyline in order.
 * Only at its ends do we look for a continuation, including overlaps at tile seams.
 */
class RoadNetwork(lines: List<RoadLine>) {
    private val plane = LocalPlane(
        lines.asSequence().flatMap { it.points.asSequence() }.firstOrNull { it.isValidPosition() }
            ?: GeoPoint(0.0, 0.0),
    )
    private val index = SegmentGrid()

    init {
        for (line in lines) {
            val kind = line.kind.trim().lowercase()
            if (kind in EXCLUDED) continue
            val street = Street(line.name?.trim()?.takeIf { it.isNotEmpty() }, kind, line.level)
            var previous: Vertex? = null
            var last: Segment? = null
            for (point in line.points) {
                if (!point.isValidPosition()) {
                    previous = null
                    last = null
                    continue
                }
                val next = plane.project(point)
                if (previous != null) {
                    if (previous.distance(next) < EPS_M) continue
                    val edge = Segment(street, previous, next)
                    edge.previous = last
                    last?.next = edge
                    index.add(edge)
                    last = edge
                }
                previous = next
            }
        }
    }

    /** At most two courses. A short lengthM means that the available road ended. */
    fun choices(point: GeoPoint, distanceM: Double, bearing: Double? = null): List<RoadCourse> {
        if (!point.isValidPosition() || !distanceM.isFinite() || distanceM <= 0.0) return emptyList()
        val hint = bearing?.takeIf { it.isFinite() }?.wrapDegrees()
        val origin = plane.project(point)
        val nearby = mutableMapOf<Street, Snap>()
        index.near(origin) { segment ->
            val snap = segment.snap(origin)
            if (snap.gap <= SNAP_M && snap.gap < (nearby[segment.street]?.gap ?: Double.POSITIVE_INFINITY)) {
                nearby[segment.street] = snap
            }
        }
        // First project onto the closest part of each line. A bearing must never
        // advance the start along a bend merely because the next leg aligns better.
        val start = nearby.values.minByOrNull { snap ->
            val angle = hint?.let { abs(bearingChange(it, snap.segment.heading)) } ?: 0.0
            snap.gap + snap.segment.street.penalty + min(angle, 180.0 - angle) * 0.065
        } ?: return emptyList()
        val courses = listOfNotNull(
            trace(start, true, distanceM),
            trace(start, false, distanceM),
        )
        if (courses.size == 2 && abs(bearingChange(courses[0].bearing, courses[1].bearing)) < 5.0) {
            return listOf(courses.maxBy { it.lengthM })
        }
        return if (hint == null) courses else courses.sortedBy { abs(bearingChange(hint, it.bearing)) }
    }

    private fun trace(start: Snap, forward: Boolean, target: Double): RoadCourse? {
        val path = mutableListOf(start.point)
        val used = mutableSetOf<Segment>()
        val first = Step(start.segment, forward)
        var step = first
        var name = step.edge.street.name
        var lastName = step.edge.street.key
        var length = 0.0
        while (true) {
            // A closed path can pass the start once, including the untraversed part
            // of the initial segment. Never manufacture extra laps to fill a request.
            val closing = !used.add(step.edge)
            if (closing && step != first) break
            val end = if (closing) start.point else step.to.point
            val from = path.last()
            val metres = from.distanceTo(end)
            if (metres > EPS_M) {
                val remaining = target - length
                if (metres + 1e-5 >= remaining) {
                    path += if (abs(metres - remaining) < 1e-5) end else from.along(end, remaining / metres)
                    length = target
                    break
                }
                path += end
                length += metres
            }
            if (closing) break
            val adjacent = step.following
            step = if (adjacent != null && abs(bearingChange(step.heading, adjacent.heading)) < 155.0) {
                adjacent
            } else {
                continuation(step, used, first, lastName) ?: break
            }
            // Some tiles carry geometry without a matching name label.
            if (step.edge.street.key != null) lastName = step.edge.street.key
            if (name == null) name = step.edge.street.name
        }
        if (path.size < 2) return null
        return RoadCourse(path, path[0].headingTo(path[1]), name, length)
    }

    private fun continuation(incoming: Step, used: Set<Segment>, first: Step, lastName: String?): Step? {
        val road = incoming.edge.street
        var best: Step? = null
        var bestCost = Double.POSITIVE_INFINITY
        index.near(incoming.to) { segment ->
            if (segment === incoming.edge || (segment in used && segment !== first.edge)) return@near
            val snap = segment.snap(incoming.to)
            if (snap.gap > JOIN_M) return@near
            val other = segment.street
            val named = lastName != null && lastName == other.key
            val conflictingNames = !named && lastName != null && other.key != null
            val sameKind = road.kind == other.kind
            val differentLevel = road.level != other.level
            // A small gap at two matching ends can be a clipping artefact. A gap to
            // the side of another street must not become a shortcut to a parallel lane.
            if (snap.gap > SIDE_JOIN_M && (conflictingNames || snap.fraction > 0.0 && snap.fraction < 1.0)) {
                return@near
            }
            for (direction in DIRECTIONS) {
                if (segment === first.edge && direction != first.forward) continue
                val next = Step(segment, direction)
                val available = if (direction) 1.0 - snap.fraction else snap.fraction
                if (available * segment.length < EPS_M) continue
                val angle = abs(bearingChange(incoming.heading, next.heading))
                if (angle > (if (named) 135.0 else 105.0)) continue
                // A bridge can begin at the end of a ground-level street, but two
                // streets crossing at different heights are never an intersection.
                if (differentLevel) {
                    if (next.before != null || incoming.following != null || angle > 50.0 ||
                        incoming.to.distance(next.from) > LEVEL_JOIN_M ||
                        conflictingNames || (!named && !sameKind)
                    ) continue
                }
                // At a split, the named street can turn while a side street goes straight.
                val cost = angle + snap.gap * 12 + other.penalty * 2 -
                    (if (named) 110 else 0) - (if (sameKind) 15 else 0)
                if (cost < bestCost) {
                    bestCost = cost
                    best = next
                }
            }
        }
        return best
    }

    private class Street(val name: String?, val kind: String, val level: Int) {
        val key = name?.lowercase()
        val penalty = when (kind) {
            "footway", "pedestrian", "path", "sidewalk" -> 0.0
            "cycleway", "track", "living_street" -> 0.7
            "secondary", "tertiary", "primary" -> 5.0
            "steps" -> 7.0
            else -> 2.0
        }
    }

    private class Segment(val street: Street, val a: Vertex, val b: Vertex) {
        var next: Segment? = null
        var previous: Segment? = null
        val length = a.distance(b)
        val heading = a.point.headingTo(b.point)

        fun snap(p: Vertex): Snap {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / (length * length)).coerceIn(0.0, 1.0)
            val gap = kotlin.math.hypot(a.x - p.x + t * dx, a.y - p.y + t * dy)
            return Snap(this, t, gap)
        }
    }

    private class Snap(val segment: Segment, val fraction: Double, val gap: Double) {
        val point get() = segment.a.point.along(segment.b.point, fraction)
    }

    private data class Step(val edge: Segment, val forward: Boolean) {
        val from get() = if (forward) edge.a else edge.b
        val to get() = if (forward) edge.b else edge.a
        val heading get() = if (forward) edge.heading else (edge.heading + 180.0) % 360.0
        val before get() = if (forward) edge.previous else edge.next
        val following get() = (if (forward) edge.next else edge.previous)?.let { Step(it, forward) }
    }

    /** Sample each edge into a fixed grid. Even a long edge can be found near its middle. */
    private class SegmentGrid {
        private val buckets = mutableMapOf<Long, MutableList<Segment>>()
        private val longEdges = mutableListOf<Segment>()

        fun add(edge: Segment) {
            val dx = edge.b.x - edge.a.x
            val dy = edge.b.y - edge.a.y
            val steps = ceil(max(abs(dx), abs(dy)) / CELL_M).toInt().coerceAtLeast(1)
            if (steps > 256) {
                longEdges += edge
                return
            }
            var last = Long.MIN_VALUE
            for (i in 0..steps) {
                val key = key(cell(edge.a.x + dx * i / steps), cell(edge.a.y + dy * i / steps))
                if (key != last) buckets.getOrPut(key) { mutableListOf() } += edge
                last = key
            }
        }

        fun near(p: Vertex, visit: (Segment) -> Unit) {
            val x = cell(p.x)
            val y = cell(p.y)
            val seen = mutableSetOf<Segment>()
            for (i in x - 1..x + 1) for (j in y - 1..y + 1) {
                val edges = buckets[key(i, j)] ?: continue
                for (edge in edges) if (seen.add(edge)) visit(edge)
            }
            longEdges.forEach(visit)
        }

        private fun cell(x: Double) = floor(x / CELL_M).toInt()
        private fun key(x: Int, y: Int) = (x.toLong() shl 32) or (y.toLong() and 0xffff_ffffL)
    }

    private companion object {
        const val EPS_M = 0.02
        const val SNAP_M = 25.0
        const val CELL_M = 64.0 // Half a cell between samples plus the snap radius fits in one cell.
        const val JOIN_M = 2.0
        const val SIDE_JOIN_M = 0.75
        const val LEVEL_JOIN_M = 1.25
        val DIRECTIONS = booleanArrayOf(true, false)
        val EXCLUDED = setOf("motorway", "motorway_link", "trunk", "trunk_link", "construction", "proposed")
    }
}
