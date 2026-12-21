package it.scatti.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.scatti.core.GeoPoint
import it.scatti.core.RoadCourse
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

private val estimate = Color(0xFF005A55)
private val positionBlue = Color(0xFF1454BB)

/** Measured positions drive the solid trace. Road suggestions only affect the dashed estimate. */
@Composable
internal fun LiveSprintMap(
    origin: GeoPoint,
    distanceM: Int,
    bearing: Double?,
    onBearing: (Double) -> Unit,
    modifier: Modifier = Modifier,
    path: List<GeoPoint> = emptyList(),
    remainingM: Double = distanceM.toDouble(),
    accuracyM: Double? = null,
    interactive: Boolean = true,
    streets: Boolean = true,
    followRoads: Boolean = false,
    movement: Double? = null,
    lastDirection: Double? = null,
    footer: @Composable (RoadGuidance, StreetMapData, () -> Unit) -> Unit = { _, _, _ -> },
) {
    val density = LocalDensity.current.density.toDouble()
    val onDirection by rememberUpdatedState(onBearing)
    var visible by remember { mutableStateOf(emptyList<TileId>()) }
    var attempt by remember { mutableIntStateOf(0) }
    val fetchRoads = followRoads && streets && (accuracyM == null || accuracyM <= 25.0)
    val data = rememberStreetMap(if (fetchRoads) visible else emptyList(), attempt)
    val current = path.lastOrNull() ?: origin
    val manual = remember(bearing, interactive, fetchRoads) { CourseMemory() }
    val estimateHeading = remember(current, bearing, interactive, movement, lastDirection, manual) {
        if (bearing != null && interactive) manual.selected?.headingAt(current) ?: bearing
        else bearing ?: movement ?: lastDirection
    }
    val course = remember(origin, distanceM, estimateHeading, path, remainingM, accuracyM) {
        projectSprint(origin, distanceM, estimateHeading, path, remainingM, accuracyM)
    }
    val guide = remember(data.network, current, remainingM, course.heading) {
        guidance(data.network, current, remainingM, course.heading)
    }
    SideEffect { manual.selected = guide.selected }
    MapSurface(modifier) { size, area ->
        if (origin.latitude !in -90.0..90.0 || origin.longitude !in -180.0..180.0) {
            Text("Posizione non disponibile", Modifier.align(Alignment.Center), color = ink)
            return@MapSurface
        }
        val routes = remember(guide, course.current) {
            guide.choices.associateWith { road -> road.path.map { it.near(course.current) } }
        }
        val selected = routes[guide.selected].orEmpty()
        val future = when {
            selected.isNotEmpty() -> selected
            course.finish != null -> listOf(course.current, course.finish)
            else -> emptyList()
        }
        var previous by remember(distanceM, interactive, streets) { mutableStateOf<Camera?>(null) }
        val camera = remember(course, size, density, interactive, future) {
            if (interactive) course.walkingCamera(previous, size.width, size.height, density)
            else course.copy(finish = future.lastOrNull()).runningCamera(size.width, size.height, density, future)
        }
        val ids = remember(camera, area, fetchRoads, course.current) {
            if (fetchRoads) camera.streetTiles(area, course.current, distanceM) else emptyList()
        }
        SideEffect {
            if (interactive) previous = camera
            visible = ids
        }
        val onTap by rememberUpdatedState { tap: Offset ->
            onDirection(guide.pick(camera, course.current, tap.point()))
        }
        MapLayers(camera, area, streets) {
            val taps = if (interactive) {
                Modifier.pointerInput(Unit) { detectTapGestures { tap -> onTap(tap) } }
            } else Modifier
            Canvas(
                Modifier.matchParentSize().then(taps).semantics {
                    contentDescription = buildString {
                        append("Mappa dello scatto. Nord in alto. ")
                        val heading = guide.selected?.bearing ?: course.heading
                        val left = ceil(course.remainingMetres).toInt()
                        when {
                            guide.incomplete -> append("Strada tracciata per ${guide.selected?.lengthM?.toInt()} metri.")
                            heading != null -> {
                                append("Traguardo stimato a $left metri, direzione ${compassLabel(heading)}.")
                                if (guide.selected != null) append(" Percorso su strada.")
                            }
                            guide.choices.isNotEmpty() -> append("Scegli il senso di marcia per $left metri.")
                            else -> append("Raggio di $left metri.")
                        }
                        if (movement != null) append(" Ti muovi verso ${compassLabel(movement)}.")
                        if (interactive) append(" Tocca la mappa per scegliere la direzione.")
                    }
                    if (interactive) {
                        val directions = guide.choices.map { it.bearing }.ifEmpty { listOf(0.0, 90.0, 180.0, 270.0) }
                        customActions = directions.map { direction ->
                            CustomAccessibilityAction("Verso ${compassLabel(direction)}") {
                                onDirection(direction)
                                true
                            }
                        }
                    }
                },
            ) {
                val here = camera.screen(course.current).offset()
                val accuracy = (course.accuracyRadius * camera.worldPx).toFloat()
                if (accuracy > 0) {
                    val radius = minOf(accuracy, this.size.width + this.size.height)
                    drawCircle(positionBlue.copy(alpha = 0.13f), maxOf(radius, 12.dp.toPx()), here)
                    drawCircle(positionBlue.copy(alpha = 0.45f), radius, here, style = Stroke(1.dp.toPx()))
                }
                if (interactive) {
                    for ((road, points) in routes) {
                        if (road != guide.selected) drawEstimate(points, camera, subdued = guide.selected != null)
                    }
                }
                if (future.isEmpty() && (!interactive || routes.isEmpty())) {
                    drawRange(here, (course.remainingRadius * camera.worldPx).toFloat())
                }
                if (course.trail.size > 1) drawTravelled(course.trail, camera)
                if (future.isNotEmpty()) {
                    drawEstimate(future, camera, subdued = false)
                    if (!guide.incomplete) drawFinish(camera.screen(future.last()).offset())
                }
                drawPosition(here, movement)
            }
            NorthIndicator(Modifier.align(Alignment.TopEnd).padding(10.dp))
        }
    }
    footer(guide, data) { attempt++ }
}

private class CourseMemory {
    var selected: RoadCourse? = null
}

private fun List<Point>.onMap(camera: Camera) = map { camera.screen(it).offset() }

private fun List<Offset>.asPath() = Path().apply {
    moveTo(first().x, first().y)
    for (i in 1 until size) lineTo(get(i).x, get(i).y)
}

private fun DrawScope.drawTravelled(trail: List<Point>, camera: Camera) {
    val points = trail.onMap(camera)
    val route = points.asPath()
    fun stroke(dp: Float) = Stroke(dp * this.density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(route, Color.White, style = stroke(10f))
    drawPath(route, ink, style = stroke(8f))
    drawPath(route, lime, style = stroke(4f))
    drawCircle(Color.White, 7.dp.toPx(), points.first())
    drawCircle(ink, 5.dp.toPx(), points.first())
    drawCircle(lime, 2.5.dp.toPx(), points.first())
}

private fun DrawScope.drawEstimate(route: List<Point>, camera: Camera, subdued: Boolean) {
    val points = route.onMap(camera)
    val path = points.asPath()
    val dash = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 6.dp.toPx()))
    fun stroke(dp: Float) = Stroke(dp * density, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash)
    val color = if (subdued) Color(0xFF6D776F) else estimate
    drawPath(path, Color.White, style = stroke(if (subdued) 4.5f else 7f))
    drawPath(path, color, style = stroke(if (subdued) 2f else 4f))
    val length = (1 until points.size).sumOf { (points[it] - points[it - 1]).getDistance().toDouble() }.toFloat()
    if (length < 42.dp.toPx()) return
    var offset = length * 0.55f
    for (i in 1 until points.size) {
        val delta = points[i] - points[i - 1]
        val segment = delta.getDistance()
        if (offset > segment || segment == 0f) {
            offset -= segment
            continue
        }
        val center = points[i - 1] + delta * (offset / segment)
        drawArrow(center, delta / segment, color, if (subdued) 8.dp.toPx() else 10.dp.toPx())
        break
    }
}

internal fun DrawScope.drawArrow(center: Offset, direction: Offset, color: Color, radius: Float) {
    val forward = direction * radius
    val flank = Offset(-forward.y, forward.x) * 0.77f
    val nose = center + forward
    val tail = center - forward * 0.74f
    val path = Path().apply {
        moveTo(nose.x, nose.y)
        lineTo(tail.x + flank.x, tail.y + flank.y)
        lineTo(center.x - 0.37f * forward.x, center.y - 0.37f * forward.y)
        lineTo(tail.x - flank.x, tail.y - flank.y)
        close()
    }
    drawPath(path, Color.White, style = Stroke(4.dp.toPx(), join = StrokeJoin.Round))
    drawPath(path, color)
}

private fun DrawScope.drawPosition(at: Offset, movement: Double?) {
    drawCircle(ink.copy(alpha = 0.2f), 12.dp.toPx(), at)
    drawCircle(Color.White, 9.dp.toPx(), at)
    if (movement == null) {
        drawCircle(positionBlue, 6.dp.toPx(), at)
    } else {
        val angle = Math.toRadians(movement)
        drawArrow(at, Offset(sin(angle).toFloat(), -cos(angle).toFloat()), positionBlue, 13.dp.toPx())
    }
}

private fun DrawScope.drawRange(center: Offset, radius: Float) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
    drawCircle(estimate.copy(alpha = 0.06f), radius, center)
    drawCircle(Color.White, radius, center, style = Stroke(4.dp.toPx(), pathEffect = dash))
    drawCircle(estimate, radius, center, style = Stroke(2.dp.toPx(), pathEffect = dash))
    if (radius < 24.dp.toPx()) return
    // Direction marks make the whole circumference discoverable, including in grid-only mode.
    for (i in 0..7) {
        val angle = i * Math.PI / 4
        val unit = Offset(cos(angle).toFloat(), sin(angle).toFloat())
        val p = center + unit * radius
        val side = Offset(-unit.y, unit.x) * 4.dp.toPx()
        val base = p - unit * 5.dp.toPx()
        val tip = p + unit * 1.dp.toPx()
        drawCircle(Color.White, 7.dp.toPx(), p)
        drawLine(estimate, base + side, tip, 2.dp.toPx(), StrokeCap.Round)
        drawLine(estimate, base - side, tip, 2.dp.toPx(), StrokeCap.Round)
    }
}

private fun DrawScope.drawFinish(at: Offset) {
    val pole = at - Offset(0f, 25.dp.toPx())
    drawLine(Color.White, at, pole, 5.dp.toPx(), StrokeCap.Round)
    drawLine(ink, at, pole, 2.5.dp.toPx(), StrokeCap.Round)
    drawCircle(Color.White, 5.dp.toPx(), at)
    drawCircle(ink, 3.5.dp.toPx(), at)

    val cell = 4.dp.toPx()
    val padding = Offset(1.dp.toPx(), 1.dp.toPx())
    val size = Size(4 * cell, 3 * cell)
    drawRect(Color.White, pole - padding * 2f, Size(size.width + cell, size.height + cell))
    drawRect(ink, pole - padding, Size(size.width + cell / 2, size.height + cell / 2))
    for (x in 0..3) for (y in 0..2) {
        if ((x + y) % 2 == 0) drawRect(Color.White, pole + Offset(x * cell, y * cell), Size(cell, cell))
    }
}

@Composable
private fun NorthIndicator(modifier: Modifier) {
    Row(
        modifier.clearAndSetSemantics {}.background(ink, RoundedCornerShape(14.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(13.dp)) {
            drawPath(
                Path().apply {
                    moveTo(center.x, 0f)
                    lineTo(size.width * 0.9f, size.height)
                    lineTo(center.x, size.height * 0.74f)
                    lineTo(size.width * 0.1f, size.height)
                    close()
                },
                lime,
            )
        }
        Text("N", Modifier.padding(start = 3.dp), color = paper, fontSize = 12.sp,
            lineHeight = 15.sp, fontWeight = FontWeight.Bold)
    }
}
