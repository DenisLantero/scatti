package it.scatti.map

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal val ink = Color(0xFF182016)
internal val lime = Color(0xFFC4F54D)
internal val paper = Color(0xFFF7F7EF)
private val streetFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.65f) })
private const val copyright = "https://www.openstreetmap.org/copyright"

@Composable
internal fun MapSurface(
    modifier: Modifier,
    content: @Composable BoxScope.(IntSize, VisibleArea) -> Unit,
) {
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
        if (size.width > 0 && size.height > 0) content(size, area)
    }
}

@Composable
internal fun BoxScope.MapLayers(
    camera: Camera,
    area: VisibleArea,
    streets: Boolean = true,
    overlay: @Composable BoxScope.() -> Unit,
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val enabled = streets && lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    var attempt by remember { mutableIntStateOf(0) }
    val visible = remember(camera, area, enabled) { camera.tiles(area, enabled) }
    val images = if (visible.isEmpty()) emptyMap() else tileImages(visible, attempt)
    Canvas(Modifier.matchParentSize().graphicsLayer {}) { drawStreets(visible, images) }
    overlay()
    if (streets) {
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

internal fun Offset.point() = Point(x.toDouble(), y.toDouble())
internal fun Point.offset() = Offset(x.toFloat(), y.toFloat())
