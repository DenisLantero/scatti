package it.scatti.map

import it.scatti.core.SprintResult
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

private val routeColors = intArrayOf(
    0xff00655a.toInt(), 0xffb13e15.toInt(), 0xff254aae.toInt(), 0xff813793.toInt(),
    0xff745403.toInt(), 0xff316b17.toInt(), 0xffa52f58.toInt(), 0xff275676.toInt(),
)
internal fun routeColor(index: Int) = routeColors[index % routeColors.size]

internal const val CARD_WIDTH = 1080
internal const val MAP_WIDTH = 984
internal const val MAP_HEIGHT = 576

internal data class CardLayout(val count: Int) {
    val columns = if (count > 5) 2 else 1
    val rows = (count + columns - 1) / columns
    val rowHeight = if (count <= 12) 100 else 78
    val timesTop = 966
    val height = timesTop + max(rows, 1) * rowHeight + 112
}

internal data class CardMap(val camera: Camera?, val routes: List<CardRoute>) {
    val tiles = camera?.tiles(VisibleArea(0.0, 0.0, MAP_WIDTH.toDouble(), MAP_HEIGHT.toDouble())).orEmpty()
    val byNumber = routes.flatMap { route -> route.numbers.map { it to route } }.toMap()
}

internal data class CardRoute(
    val numbers: List<Int>,
    val lanes: List<List<Point>>,
    val arrow: Point,
    val direction: Double,
    val directions: Map<Int, Double>,
    val marker: Point,
    val label: String,
    val labelWidth: Double,
    val colorIndex: Int,
) {
    fun compass(number: Int) = listOf("E", "SE", "S", "SO", "O", "NO", "N", "NE")[
        ((directions.getValue(number) + 360.0) / 45.0).roundToInt() % 8
    ]
}

private operator fun Point.plus(other: Point) = Point(x + other.x, y + other.y)
private operator fun Point.minus(other: Point) = Point(x - other.x, y - other.y)
private operator fun Point.times(factor: Double) = Point(x * factor, y * factor)
private fun Point.length() = hypot(x, y)

private class CardLine(val number: Int, val points: List<Point>) {
    val length = (1..points.lastIndex).sumOf { (points[it] - points[it - 1]).length() }

    // Sample by distance along the route, even when GPS fixes are unevenly spaced.
    fun at(fraction: Double): Point {
        var remaining = length * fraction
        for (i in 1..points.lastIndex) {
            val delta = points[i] - points[i - 1]
            val step = delta.length()
            if (step > 0 && step >= remaining) return points[i - 1] + delta * (remaining / step)
            remaining -= step
        }
        return points.last()
    }

    val midpoint = at(0.5)
    val tangent = (at(0.66) - at(0.52)).let { delta ->
        val v = if (delta.length() < 0.01) points.last() - points.first() else delta
        v * (1.0 / v.length().coerceAtLeast(1e-8))
    }
    val normal = Point(tangent.y, -tangent.x)
    val direction = Math.toDegrees(atan2(tangent.y, tangent.x))

    fun follows(other: CardLine, reversed: Boolean = false): Boolean {
        val tolerance = (minOf(length, other.length) * 0.13).coerceIn(0.5, 60.0)
        val start = if (reversed) other.points.last() else other.points.first()
        val end = if (reversed) other.points.first() else other.points.last()
        return (start - points.first()).length() <= tolerance &&
            (end - points.last()).length() <= tolerance &&
            (midpoint - other.midpoint).length() <= tolerance &&
            (at(0.25) - other.at(if (reversed) 0.75 else 0.25)).length() <= tolerance &&
            (at(0.75) - other.at(if (reversed) 0.25 else 0.75)).length() <= tolerance &&
            (if (reversed) (tangent + other.tangent) else (tangent - other.tangent)).length() < 0.85
    }

    fun continues(previous: CardLine): Boolean =
        number == previous.number + 1 && length < 56 && previous.length < 56 &&
            (points.first() - previous.points.last()).length() < 24 &&
            (tangent - previous.tangent).length() < 0.8

    // Walked recoveries often shift the start of the return leg. Keep both strokes
    // visible along their common section, including when their endpoints differ.
    fun overlapsReturn(other: CardLine): Boolean {
        if ((tangent + other.tangent).length() >= 0.85) return false
        if (follows(other, reversed = true)) return true
        if (minOf(length, other.length) < 56) return false
        var matches = 0
        for (i in 0..10) {
            val point = at(i / 10.0)
            val close = (1 until other.points.size).any { j ->
                distanceToSegmentSq(point, other.points[j - 1], other.points[j]) < 12.0 * 12.0
            }
            if (close && ++matches >= 3) return true
            if (!close) matches = 0
        }
        return false
    }
}

private data class Band(val lines: List<CardLine>, val parallel: Boolean) {
    val middle get() = lines[lines.size / 2]
}

private fun List<Track>.withLength() = filter { track -> track.points.any { it != track.points.first() } }

/** Classify once in a common frame so the overview and export agree at any screen density. */
private fun groupLines(tracks: List<Track>, camera: Camera): List<Band> {
    val lines = tracks.map { CardLine(it.number, it.points.map(camera::screen)) }
    val groups = mutableListOf<MutableList<CardLine>>()
    for (line in lines) {
        val group = groups.find { it.first().follows(line) } ?: mutableListOf<CardLine>().also(groups::add)
        group.add(line)
    }
    // At low map scale, share a numbered marker for a short run of adjacent segments.
    // The lines stay separate and every table row keeps its own direction.
    val bands = mutableListOf<MutableList<CardLine>>()
    for (group in groups) {
        val previous = bands.lastOrNull()
        if (group.size == 1 && previous != null && previous.size < 5 &&
            group.first().continues(previous.last()) &&
            previous.zipWithNext().all { (a, b) -> b.continues(a) }
        ) {
            previous.add(group.first())
        } else {
            bands.add(group.toMutableList())
        }
    }
    return bands.map { band ->
        val line = band[band.size / 2]
        Band(band, groups.any { line.overlapsReturn(it.first()) })
    }
}

internal data class TrackStyle(
    val color: Int,
    val offsetDp: Point,
    val representative: Boolean,
    val anchor: Point,
    val tangent: Point,
    val length: Double,
) {
    fun shift(camera: Camera): Point = offsetDp * (camera.density / camera.worldPx)
}

internal fun overviewStyles(input: List<Track>): Map<Int, TrackStyle> {
    val tracks = input.withLength()
    if (tracks.isEmpty()) return emptyMap()
    val frame = Camera.fit(tracks, MAP_WIDTH, MAP_HEIGHT, density = 2.2)
    return buildMap {
        groupLines(tracks, frame).forEachIndexed { index, band ->
            val offset = band.middle.normal * if (band.parallel) 4.5 else 0.0
            for (line in band.lines) {
                val anchor = frame.center + (line.at(0.60) - frame.screen(frame.center)) * (1 / frame.worldPx)
                put(line.number, TrackStyle(
                    routeColor(index), offset, line == band.middle, anchor, line.tangent, line.length / frame.worldPx,
                ))
            }
        }
    }
}

/** Only the overview separates return lanes. Focusing a sprint reveals its measured positions. */
internal fun Track.inOverview(camera: Camera, style: TrackStyle?): Track {
    if (style == null || style.offsetDp.length() == 0.0) return this
    val shift = style.shift(camera)
    return copy(points = points.map { it + shift })
}

/** Parallel out-and-back strokes get opposite screen offsets. Recovery gaps never become paths. */
internal fun cardMap(results: List<SprintResult>): CardMap {
    val tracks = projectTracks(results).withLength()
    if (tracks.isEmpty()) return CardMap(null, emptyList())
    val camera = Camera.fit(tracks, MAP_WIDTH, MAP_HEIGHT, density = 2.2)
    val routes = mutableListOf<CardRoute>()
    for ((index, band) in groupLines(tracks, camera).withIndex()) {
        val group = band.lines
        val line = band.middle
        val numbers = group.map { it.number }
        val offset = line.normal * if (band.parallel) 9.0 else 0.0
        val label = groupLabel(numbers)
        val width = maxOf(54.0, label.length * 13.5 + 24)
        val arrow = line.at(0.60) + offset
        val marker = placeMarker(arrow, line.normal, width, routes)
        routes += CardRoute(
            numbers, group.map { leg -> leg.points.map { it + offset } }.distinct(), arrow,
            line.direction, group.associate { it.number to it.direction }, marker, label, width, index,
        )
    }
    return CardMap(camera, routes)
}

private fun groupLabel(numbers: List<Int>): String {
    val range = "${numbers.first()}–${numbers.last()}"
    return when {
        numbers.size == 1 -> numbers.first().toString()
        numbers.zipWithNext().all { (a, b) -> b == a + 1 } -> range
        numbers.size <= 5 -> numbers.joinToString(" · ")
        numbers.zipWithNext().all { (a, b) -> b == a + 2 } ->
            "$range " + if (numbers.first() % 2 == 0) "pari" else "dispari"
        else -> "${numbers.first()} +${numbers.size - 1}"
    }
}

private fun placeMarker(arrow: Point, normal: Point, width: Double, assigned: List<CardRoute>): Point {
    val margin = width / 2 + 8
    fun fits(p: Point) = p.x in margin..(MAP_WIDTH - margin) && p.y in 39.0..(MAP_HEIGHT - 84.0) &&
        (p.x + margin < MAP_WIDTH - 85 || p.y > 107) &&
        assigned.none {
            abs(it.marker.x - p.x) < margin + it.labelWidth / 2 && abs(it.marker.y - p.y) < 60
        }
    val distance = 57.0 + abs(normal.x) * (width / 2 - 27)
    for (gap in listOf(distance, distance + 54, distance + 108)) {
        for (side in listOf(1, -1)) {
            val position = arrow + normal * (gap * side)
            if (fits(position)) return position
        }
    }
    // A dense cluster can force a label away from the preferred side of its line.
    return (44..MAP_HEIGHT - 84 step 16).asSequence().flatMap { y ->
        (margin.toInt() + 1..MAP_WIDTH - margin.toInt() - 1 step 16).asSequence().map { x ->
            Point(x.toDouble(), y.toDouble())
        }
    }.filter(::fits).minByOrNull { (it - arrow).length() }
        ?: Point(arrow.x.coerceIn(margin, MAP_WIDTH - margin), arrow.y.coerceIn(39.0, MAP_HEIGHT - 84.0))
}
