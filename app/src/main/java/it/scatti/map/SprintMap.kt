package it.scatti.map

import android.widget.Toast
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.scatti.core.SprintResult
import it.scatti.core.formatTime
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val ink = Color(0xFF182016)
private val lime = Color(0xFFC4F54D)
private val paper = Color(0xFFF7F7EF)
private val trackColors = listOf(Color(0xFF006758), Color(0xFF2756AC), Color(0xFFAD411F), Color(0xFF7F3DA8))
private val streetFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.65f) })
private const val copyright = "https://www.openstreetmap.org/copyright"

@Composable
fun SprintMap(
    results: List<SprintResult>,
    selectedNumber: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tracks = remember(results) { projectTracks(results) }
    val density = LocalDensity.current.density.toDouble()
    var size by remember { mutableStateOf(IntSize.Zero) }
    var area by remember { mutableStateOf(VisibleArea(0.0, 0.0, 0.0, 0.0)) }
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFFE9EDE1))
            .onGloballyPositioned { coordinates ->
                size = coordinates.size
                val bounds = coordinates.boundsInWindow()
                val origin = coordinates.positionInWindow()
                area = VisibleArea(
                    (bounds.left - origin.x).toDouble(),
                    (bounds.top - origin.y).toDouble(),
                    (bounds.right - origin.x).toDouble(),
                    (bounds.bottom - origin.y).toDouble(),
                )
            },
    ) {
        if (tracks.isEmpty()) {
            Text("Traccia non disponibile", Modifier.align(Alignment.Center), color = ink)
            return@Box
        }
        if (size.width <= 0 || size.height <= 0) return@Box

        val focus = remember(tracks, selectedNumber) {
            tracks.filter { it.number == selectedNumber }.ifEmpty { tracks }
        }
        val fit = remember(focus, size, density) { Camera.fit(focus, size.width, size.height, density) }
        var camera by remember(fit, selectedNumber) { mutableStateOf(fit) }
        var attempt by remember { mutableIntStateOf(0) }
        val visible = remember(camera, area) { camera.tiles(area) }
        val images = tileImages(visible, attempt)
        val lines = remember(camera, tracks, selectedNumber) {
            tracks.sortedBy { it.number == selectedNumber }.map { camera.trace(it) }
        }
        val selected = results.find { it.number == selectedNumber } ?: results.singleOrNull()
        val onPick by rememberUpdatedState(onSelect)
        val label = selected?.let {
            val quality = if (it.weakGps) " · GPS debole" else ""
            "Scatto ${it.number} · ${formatTime(it.elapsedMs)}$quality"
        }
        Canvas(
            Modifier
                .matchParentSize()
                .semantics { contentDescription = "Mappa degli scatti. Tocca una traccia per selezionarla." }
                .pointerInput(fit, selectedNumber, tracks) {
                    detectTapGestures(
                        onTap = { tap -> camera.pick(tracks, tap.point(), selectedNumber)?.let(onPick) },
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
            drawStreets(visible, images)
            for (line in lines) drawTrace(line, selected?.number)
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
        val missing = images.values.count { it == null }
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(9.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = if (missing > 0) Arrangement.SpaceBetween else Arrangement.End,
        ) {
            if (missing > 0) {
                Text(
                    if (missing == images.size) "Sfondo assente · Riprova" else "Mappa parziale · Riprova",
                    Modifier.weight(1f, fill = false).clip(RoundedCornerShape(8.dp)).background(ink)
                        .clickable(role = Role.Button) { attempt++ }
                        .padding(horizontal = 7.dp, vertical = 5.dp),
                    color = paper, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium,
                )
            }
            Attribution()
        }
    }
}

@Composable
private fun Attribution() {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    Text(
        "© OpenStreetMap",
        Modifier.padding(start = 4.dp).clip(RoundedCornerShape(7.dp)).background(paper)
            .clickable {
                try {
                    uriHandler.openUri(copyright)
                } catch (_: IllegalArgumentException) {
                    Toast.makeText(context, copyright, Toast.LENGTH_LONG).show()
                }
            }
            .padding(horizontal = 7.dp, vertical = 5.dp),
        textDecoration = TextDecoration.Underline,
        color = ink, fontSize = 11.sp, lineHeight = 14.sp,
    )
}

private data class TileResult(val image: ImageBitmap?)

@Composable
private fun tileImages(tiles: List<Tile>, attempt: Int): Map<TileId, ImageBitmap?> {
    val context = LocalContext.current.applicationContext
    val images = mutableMapOf<TileId, ImageBitmap?>()
    for (id in tiles.map { it.id }.distinct()) {
        key(id, attempt) {
            val result by produceState<TileResult?>(null) {
                // A short delay avoids requests for intermediate zoom levels during a pinch.
                delay(150)
                value = TileResult(MapTiles.load(context, id))
            }
            result?.let { images[id] = it.image }
        }
    }
    return images
}

private fun DrawScope.drawStreets(visible: List<Tile>, images: Map<TileId, ImageBitmap?>) {
    val spacing = 26.dp.toPx()
    var x = 0f
    while (x <= size.width) {
        drawLine(ink.copy(alpha = 0.06f), Offset(x, 0f), Offset(x, size.height))
        x += spacing
    }
    var y = 0f
    while (y <= size.height) {
        drawLine(ink.copy(alpha = 0.06f), Offset(0f, y), Offset(size.width, y))
        y += spacing
    }
    for (tile in visible) {
        val image = images[tile.id] ?: continue
        val left = tile.x.roundToInt()
        val top = tile.y.roundToInt()
        drawImage(
            image = image,
            dstOffset = IntOffset(left, top),
            dstSize = IntSize((tile.x + tile.side).roundToInt() - left, (tile.y + tile.side).roundToInt() - top),
            colorFilter = streetFilter,
        )
    }
}

private data class Trace(val number: Int, val path: Path, val start: Offset, val end: Offset)

private fun Offset.point() = Point(x.toDouble(), y.toDouble())
private fun Point.offset() = Offset(x.toFloat(), y.toFloat())

private fun Camera.trace(track: Track): Trace {
    val start = screen(track.points.first()).offset()
    val path = Path().apply {
        moveTo(start.x, start.y)
        for (index in 1 until track.points.size) {
            val p = screen(track.points[index])
            lineTo(p.x.toFloat(), p.y.toFloat())
        }
    }
    return Trace(track.number, path, start, screen(track.points.last()).offset())
}

private fun DrawScope.drawTrace(line: Trace, selection: Int?) {
    val picked = line.number == selection
    val dim = selection != null && !picked
    val color = if (picked) lime else trackColors[(line.number - 1) % trackColors.size]
    fun stroke(width: Float) = Stroke(width * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    if (!dim) drawPath(line.path, Color.White, style = stroke(if (picked) 10f else 7f))
    if (picked) drawPath(line.path, ink, style = stroke(8f))
    drawPath(line.path, color, alpha = if (dim) 0.4f else 1f, style = stroke(if (dim) 3f else 4f))
    if (dim) return

    val radius = if (picked) 8.dp.toPx() else 6.dp.toPx()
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
