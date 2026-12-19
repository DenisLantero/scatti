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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val estimate = Color(0xFF005A55)
private val positionBlue = Color(0xFF1454BB)

/** The map projects a possible finish. The session engine alone decides when a sprint ends. */
@Composable
fun LiveSprintMap(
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
) {
    val density = LocalDensity.current.density.toDouble()
    val onDirection by rememberUpdatedState(onBearing)
    MapSurface(modifier) { size, area ->
        if (origin.latitude !in -90.0..90.0 || origin.longitude !in -180.0..180.0) {
            Text("Posizione non disponibile", Modifier.align(Alignment.Center), color = ink)
            return@MapSurface
        }

        // Clock ticks do not change the trail, its projection or the visible tile set.
        val course = remember(origin, distanceM, bearing, path, remainingM, accuracyM) {
            projectSprint(origin, distanceM, bearing, path, remainingM, accuracyM)
        }
        val camera = remember(course, size, density, interactive) {
            if (interactive) course.camera(size.width, size.height, density)
            else course.runningCamera(size.width, size.height, density)
        }
        val start = camera.screen(course.start)
        val route = remember(course, camera) {
            Path().apply {
                moveTo(start.x.toFloat(), start.y.toFloat())
                for (i in 1 until course.trail.size) {
                    val point = camera.screen(course.trail[i])
                    lineTo(point.x.toFloat(), point.y.toFloat())
                }
            }
        }
        MapLayers(camera, area, streets) {
            val taps = if (interactive) {
                Modifier.pointerInput(start) {
                    detectTapGestures { tap -> onDirection(directionFromTap(start, tap.point())) }
                }
            } else Modifier
            Canvas(
                Modifier.matchParentSize().then(taps).semantics {
                    contentDescription = buildString {
                        append("Mappa dello scatto. Nord in alto. ")
                        val heading = course.heading
                        val metresLeft = ceil(course.remainingMetres).toInt()
                        if (heading != null) {
                            append("Traguardo stimato a $metresLeft metri, ")
                            append("direzione ${heading.roundToInt() % 360} gradi.")
                        } else {
                            append("Raggio di $metresLeft metri.")
                        }
                        if (interactive) append(" Tocca la mappa per scegliere la direzione.")
                    }
                    if (interactive) {
                        customActions = listOf("nord", "est", "sud", "ovest").mapIndexed { index, label ->
                            CustomAccessibilityAction("Verso $label") {
                                onDirection(index * 90.0)
                                true
                            }
                        }
                    }
                },
            ) {
                val current = camera.screen(course.current).offset()
                val finish = course.finish?.let { camera.screen(it).offset() }
                val accuracy = (course.accuracyRadius * camera.worldPx).toFloat()
                if (accuracy > 0) {
                    val radius = minOf(accuracy, this.size.width + this.size.height)
                    drawCircle(positionBlue.copy(alpha = 0.13f), maxOf(radius, 12.dp.toPx()), current)
                    drawCircle(positionBlue.copy(alpha = 0.45f), radius, current, style = Stroke(1.dp.toPx()))
                }
                if (finish == null) {
                    drawRange(current, (course.remainingRadius * camera.worldPx).toFloat())
                }
                if (course.trail.size > 1) {
                    fun stroke(dp: Float) = Stroke(dp * this.density, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    drawPath(route, Color.White, style = stroke(10f))
                    drawPath(route, ink, style = stroke(8f))
                    drawPath(route, lime, style = stroke(4f))
                    drawCircle(Color.White, 7.dp.toPx(), start.offset())
                    drawCircle(ink, 5.dp.toPx(), start.offset())
                    drawCircle(lime, 2.5.dp.toPx(), start.offset())
                }
                if (finish != null) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 7.dp.toPx()))
                    drawLine(Color.White, current, finish, 6.dp.toPx(), StrokeCap.Round, dash)
                    drawLine(estimate, current, finish, 3.5.dp.toPx(), StrokeCap.Round, dash)
                    drawFinish(finish)
                }
                drawCircle(ink.copy(alpha = 0.24f), 10.dp.toPx(), current)
                drawCircle(Color.White, 8.dp.toPx(), current)
                drawCircle(positionBlue, 5.5.dp.toPx(), current)
            }
            NorthIndicator(Modifier.align(Alignment.TopEnd).padding(10.dp))
        }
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
