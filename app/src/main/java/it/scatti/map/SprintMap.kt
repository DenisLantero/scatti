package it.scatti.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.scatti.core.SprintResult
import it.scatti.core.formatTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SprintMap(
    results: List<SprintResult>,
    selectedNumber: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tracks = remember(results) { projectTracks(results) }
    val styles by produceState(emptyMap<Int, TrackStyle>(), tracks) {
        value = withContext(Dispatchers.Default) { overviewStyles(tracks) }
    }
    val density = LocalDensity.current.density.toDouble()
    MapSurface(modifier) { size, area ->
        if (tracks.isEmpty()) {
            Text("Traccia non disponibile", Modifier.align(Alignment.Center), color = ink)
            return@MapSurface
        }
        val focus = remember(tracks, selectedNumber) {
            tracks.filter { it.number == selectedNumber }.ifEmpty { tracks }
        }
        val fit = remember(focus, size, density) { Camera.fit(focus, size.width, size.height, density) }
        var camera by remember(fit, selectedNumber) { mutableStateOf(fit) }
        val selected = results.find { it.number == selectedNumber } ?: results.singleOrNull()
        val visibleTracks = remember(tracks, styles, camera.worldPx, density, selected) {
            if (selected == null) tracks.map { it.inOverview(camera, styles[it.number]) } else tracks
        }
        val tapTargets by rememberUpdatedState(visibleTracks)
        val lines = remember(camera, visibleTracks, styles, selected) {
            visibleTracks.sortedBy { it.number == selected?.number }.map {
                camera.trace(it, styles[it.number], selected?.number)
            }
        }
        val onPick by rememberUpdatedState(onSelect)
        val label = selected?.let {
            val quality = if (it.weakGps) " · GPS debole" else ""
            "Scatto ${it.number} · ${formatTime(it.elapsedMs)}$quality"
        }
        MapLayers(camera, area) {
            Canvas(
                Modifier
                    .matchParentSize()
                    .semantics { contentDescription = "Mappa degli scatti. Tocca una traccia per selezionarla." }
                    .pointerInput(fit, selectedNumber, tracks) {
                        detectTapGestures(
                            onTap = { tap -> camera.pick(tapTargets, tap.point(), selectedNumber)?.let(onPick) },
                            onDoubleTap = { tap ->
                                camera = camera.transform(tap.point(), Point(0.0, 0.0), 2.0, fit.worldPx)
                            },
                        )
                    }
                    .pointerInput(fit, selectedNumber) {
                        // One finger scrolls the results. Only two-finger gestures take over the map.
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                if (event.changes.count { it.pressed } >= 2) {
                                    val pivot = event.calculateCentroid(useCurrent = false)
                                    if (pivot.isSpecified) {
                                        camera = camera.transform(
                                            pivot.point(),
                                            event.calculatePan().point(),
                                            event.calculateZoom().toDouble(),
                                            fit.worldPx,
                                        )
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    },
            ) {
                for (line in lines) drawTrace(line, selected?.number)
                for (line in lines) {
                    if (line.arrow != null) {
                        val color = if (selected == null) line.color else ink
                        drawArrow(line.arrow, line.direction, color, 9.dp.toPx())
                    }
                }
            }

            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (label == null) Arrangement.End else Arrangement.SpaceBetween,
            ) {
                if (label != null) {
                    Text(
                        label,
                        Modifier.weight(1f, fill = false).background(ink, RoundedCornerShape(10.dp))
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        color = lime, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 17.sp,
                    )
                }
                if (camera != fit) {
                    Text(
                        "Ricentra",
                        Modifier.padding(start = 4.dp).clip(RoundedCornerShape(10.dp)).background(paper)
                            .clickable(role = Role.Button) { camera = fit }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        color = ink, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp,
                    )
                }
            }
        }
    }
}

private data class Trace(
    val number: Int,
    val path: Path,
    val start: Offset,
    val end: Offset,
    val color: Color,
    val arrow: Offset?,
    val direction: Offset,
    val paired: Boolean,
)

private fun Camera.trace(track: Track, style: TrackStyle?, selected: Int?): Trace {
    val start = screen(track.points.first()).offset()
    val path = Path().apply {
        moveTo(start.x, start.y)
        for (index in 1 until track.points.size) {
            val p = screen(track.points[index])
            lineTo(p.x.toFloat(), p.y.toFloat())
        }
    }
    val arrow = style?.takeIf {
        (if (selected == null) it.representative else track.number == selected) &&
            it.length * worldPx > 40 * density
    }?.let {
        val offset = if (selected == null) it.offsetDp.offset() * density.toFloat() else Offset.Zero
        screen(it.anchor).offset() + offset
    }
    return Trace(
        track.number, path, start, screen(track.points.last()).offset(),
        Color(style?.color ?: routeColor(track.number - 1)), arrow,
        style?.tangent?.offset() ?: Offset.Zero, style != null && style.offsetDp != Point(0.0, 0.0),
    )
}

private fun DrawScope.drawTrace(line: Trace, selection: Int?) {
    val picked = line.number == selection
    val dim = selection != null && !picked
    val color = if (picked) lime else line.color
    fun stroke(width: Float) = Stroke(width * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    if (!dim) drawPath(line.path, Color.White, style = stroke(if (picked) 10f else 7f))
    if (picked) drawPath(line.path, ink, style = stroke(8f))
    drawPath(line.path, color, alpha = if (dim) 0.4f else 1f, style = stroke(if (dim) 3f else 4f))
    if (dim) return

    val radius = when {
        picked -> 8.dp
        line.paired -> 4.dp
        else -> 6.dp
    }.toPx()
    drawCircle(ink, radius, line.start)
    drawCircle(color, radius * 0.67f, line.start)
    drawCircle(Color.White, radius * 0.32f, line.start)
    val corner = line.end - Offset(radius, radius)
    drawRect(ink, corner, Size(radius * 2, radius * 2))
    val cell = radius * 0.5f
    for (i in 0..2) for (j in 0..2) {
        if ((i + j) % 2 == 0) {
            drawRect(Color.White, corner + Offset(cell * (i + 0.5f), cell * (j + 0.5f)), Size(cell, cell))
        }
    }
}
