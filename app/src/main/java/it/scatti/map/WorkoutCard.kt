package it.scatti.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import it.scatti.R
import it.scatti.core.WorkoutRecord
import it.scatti.core.formatTime
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

internal suspend fun renderWorkoutCard(context: Context, record: WorkoutRecord): Bitmap =
    workoutCard(context, record) { id -> MapTiles.load(context, id)?.asAndroidBitmap() }

internal suspend fun workoutCard(
    context: Context,
    record: WorkoutRecord,
    load: suspend (TileId) -> Bitmap?,
): Bitmap = coroutineScope {
    val map = cardMap(record.results)
    // All requests share the same short waiting window. Keep successful cache hits if others time out.
    val tiles = map.tiles.map { it.id }.distinct().map { id ->
        async {
            val bitmap = try {
                withTimeoutOrNull(3500) { load(id) }
            } catch (_: IOException) {
                null
            }
            id to bitmap
        }
    }.awaitAll().toMap()
    CardPainter(record, map).draw(context, tiles)
}

private val CardRoute.color: Int get() = routeColor(colorIndex)
private val charcoal = ink.toArgb()
private val ivory = paper.toArgb()
private val green = lime.toArgb()
private val muted = 0xff566051.toInt()
private val rule = 0xffd5dace.toInt()
private val amber = 0xff934700.toInt()
private const val EDGE = 48f
private const val MAP_TOP = 220f

private class CardPainter(private val record: WorkoutRecord, private val map: CardMap) {
    private val layout = CardLayout(record.results.size)
    private val bitmap = createBitmap(CARD_WIDTH, layout.height)
    private val canvas = Canvas(bitmap)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val reliable = record.reliable
    private val best = reliable.minOfOrNull { it.elapsedMs }

    fun draw(context: Context, tiles: Map<TileId, Bitmap?>): Bitmap {
        canvas.drawColor(ivory)
        header(context)
        canvas.withTranslation(EDGE, MAP_TOP) {
            canvas.clipPath(Path().apply {
                addRoundRect(0f, 0f, MAP_WIDTH.toFloat(), MAP_HEIGHT.toFloat(), 32f, 32f, Path.Direction.CW)
            })
            background(tiles)
            for (route in map.routes) routeLine(route)
            for (route in map.routes) routeMarker(route)
        }
        times()
        return bitmap
    }

    private fun header(context: Context) {
        rectangle(0f, 0f, CARD_WIDTH.toFloat(), MAP_TOP + 55f, charcoal)
        repeat(6) { i ->
            val radius = 175f + i * 31f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (i == 2) 12f else 3f
            paint.color = 0xff293626.toInt()
            canvas.drawArc(1140 - radius, 300 - radius, 1140 + radius, 300 + radius, 180f, 90f, false, paint)
        }
        context.getDrawable(R.drawable.ic_lanes)?.mutate()?.let { mark ->
            mark.setBounds(24, 9, 126, 111)
            mark.setTint(green)
            mark.draw(canvas)
        }
        text("Scatti", 117f, 76f, 46f, green)
        val day = Instant.ofEpochMilli(record.startedAtMs).atZone(ZoneId.systemDefault())
        val date = day.format(DateTimeFormatter.ofPattern("d MMMM yyyy · HH:mm", Locale.ITALY))
        text(date, 1032f, 73f, 32f, ivory, Paint.Align.RIGHT, medium)
        val count = record.results.size
        val config = record.config
        text("$count × ${config.distanceM} m", EDGE, 181f, 94f, ivory, maxWidth = 590f)
        if (!record.complete) {
            text("Serie parziale · $count di ${config.repetitions}", 1032f, 138f, 31f,
                0xffffd999.toInt(), Paint.Align.RIGHT, maxWidth = 367f)
        } else {
            val total = String.format(Locale.ITALY, "%,d m totali", count * config.distanceM)
            text(total, 1032f, if (count > 1) 138f else 162f, 34f, green, Paint.Align.RIGHT)
        }
        if (config.repetitions > 1) {
            text("Recupero ${config.recoverySec} s", 1032f, 181f, 31f, ivory, Paint.Align.RIGHT, medium)
        }
    }

    private fun background(tiles: Map<TileId, Bitmap?>) {
        canvas.drawColor(0xffe6ebdf.toInt())
        for (x in 0..MAP_WIDTH step 48) line(x.toFloat(), 0f, x.toFloat(), MAP_HEIGHT.toFloat(), 2f, rule)
        for (y in 0..MAP_HEIGHT step 48) line(0f, y.toFloat(), MAP_WIDTH.toFloat(), y.toFloat(), 2f, rule)
        if (map.routes.isEmpty()) {
            text("Traccia GPS non disponibile", MAP_WIDTH / 2f, MAP_HEIGHT / 2f + 14f, 40f,
                muted, Paint.Align.CENTER)
            return
        }
        val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0.65f) })
        }
        for (tile in map.tiles) {
            val image = tiles[tile.id] ?: continue
            val rect = RectF(tile.x.toFloat(), tile.y.toFloat(), (tile.x + tile.side).toFloat(),
                (tile.y + tile.side).toFloat())
            canvas.drawBitmap(image, null, rect, tilePaint)
        }
        val available = tiles.values.count { it != null }
        if (available > 0) {
            val credit = "© OpenStreetMap · openstreetmap.org/copyright"
            rectangle(469f, 523f, 970f, 562f, ivory, 12f)
            text(credit, 720f, 550f, 21f, charcoal, Paint.Align.CENTER, medium, 477f)
        }
        if (available < tiles.size || tiles.isEmpty()) {
            rectangle(14f, 523f, 310f, 562f, ivory, 12f)
            text(if (available > 0) "Mappa parziale" else "Tracce senza sfondo",
                162f, 550f, 23f, charcoal, Paint.Align.CENTER, medium)
        }
        rectangle(884f, 20f, 964f, 71f, charcoal, 24f)
        arrow(906f, 45f, -90f, green, 0.6f)
        text("N", 941f, 55f, 27f, ivory, Paint.Align.CENTER)
    }

    private fun routeLine(route: CardRoute) {
        val path = Path().apply {
            for (lane in route.lanes) {
                moveTo(lane.first().x.toFloat(), lane.first().y.toFloat())
                for (i in 1 until lane.size) lineTo(lane[i].x.toFloat(), lane[i].y.toFloat())
            }
        }
        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 21f
        paint.color = Color.WHITE
        canvas.drawPath(path, paint)
        paint.strokeWidth = 13f
        paint.color = route.color
        canvas.drawPath(path, paint)
        val start = route.lanes.first().first()
        disk(start.x.toFloat(), start.y.toFloat(), 10f, route.color)
        disk(start.x.toFloat(), start.y.toFloat(), 4f, Color.WHITE)
    }

    private fun routeMarker(route: CardRoute) {
        val x = route.marker.x.toFloat()
        val y = route.marker.y.toFloat()
        val ax = route.arrow.x.toFloat()
        val ay = route.arrow.y.toFloat()
        line(x, y, ax, ay, 7f, Color.WHITE)
        line(x, y, ax, ay, 3f, route.color)
        arrow(ax, ay, route.direction.toFloat(), route.color, 1.25f, outline = true)
        val half = route.labelWidth.toFloat() / 2
        rectangle(x - half - 3, y - 30, x + half + 3, y + 30, Color.WHITE, 30f)
        rectangle(x - half, y - 27, x + half, y + 27, route.color, 27f)
        text(route.label, x, y + 10, 29f, Color.WHITE, Paint.Align.CENTER, maxWidth = half * 2 - 12)
    }

    private fun times() {
        text("Tempi", EDGE, 900f, 55f, charcoal)
        if (best != null) {
            val average = reliable.map { it.elapsedMs }.average().roundToLong()
            val stats = listOf("MIGLIORE" to best, "MEDIA" to average)
            for ((i, pair) in stats.withIndex()) {
                val x = if (i == 0) 750f else 1032f
                text(pair.first, x, 858f, 24f, muted, Paint.Align.RIGHT)
                text(formatTime(pair.second), x, 911f, 48f, charcoal, Paint.Align.RIGHT, maxWidth = 270f)
            }
        }
        val columnWidth = if (layout.columns == 2) 468f else MAP_WIDTH.toFloat()
        for ((i, result) in record.results.withIndex()) {
            val x = EDGE + (i / layout.rows) * (columnWidth + 48f)
            val top = (layout.timesTop + (i % layout.rows) * layout.rowHeight).toFloat()
            val cy = top + layout.rowHeight / 2f
            val route = map.byNumber[result.number]
            line(x, top, x + columnWidth, top, 2f, rule)
            disk(x + 33, cy, 27f, route?.color ?: muted)
            text(result.number.toString(), x + 33, cy + 10, 29f, Color.WHITE, Paint.Align.CENTER)
            if (route != null) {
                arrow(x + 112f, cy, route.directions.getValue(result.number).toFloat(), route.color, 0.93f)
                text(route.compass(result.number), x + 150f, cy + 11, 32f, route.color, type = medium)
            } else {
                text("Senza traccia", x + 80f, cy + 9f, 25f, muted, type = medium, maxWidth = 150f)
            }
            if (layout.columns == 1) {
                text("${record.config.distanceM} m", x + 445f, cy + 12, 35f, muted, type = medium)
            }
            val time = formatTime(result.elapsedMs) + if (result.weakGps) "*" else ""
            val right = x + columnWidth - 10
            val maxWidth = if (layout.columns == 1) 300f else 205f
            if (result.elapsedMs == best && !result.weakGps) {
                paint.typeface = bold
                paint.textSize = 48f
                val width = minOf(maxWidth, paint.measureText(time))
                rectangle(right - width - 12, cy - 31, right + 10, cy + 31, green, 12f)
            }
            text(time, right, cy + 17, 48f, if (result.weakGps) amber else charcoal,
                Paint.Align.RIGHT, maxWidth = maxWidth)
        }
        if (record.results.isEmpty()) {
            text("Nessuno scatto completato", EDGE, layout.timesTop + 57f, 37f, muted)
        }
        val bottom = layout.height - 112f
        line(EDGE, bottom, 1032f, bottom, 2f, rule)
        val weak = record.results.any { it.weakGps }
        val note = if (weak) "* GPS debole · Escluso dal calcolo di media e miglior tempo" else "Tempi stimati con il GPS"
        text(note, EDGE, bottom + 65, 29f, if (weak) amber else muted, type = medium, maxWidth = 978f)
    }

    private fun text(
        value: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.LEFT,
        type: Typeface = bold, maxWidth: Float = Float.POSITIVE_INFINITY,
    ) {
        paint.style = Paint.Style.FILL
        paint.color = color
        paint.typeface = type
        paint.textAlign = align
        paint.textSize = size
        val width = paint.measureText(value)
        if (width > maxWidth) paint.textSize = size * maxWidth / width
        canvas.drawText(value, x, y, paint)
    }

    private fun rectangle(x: Float, y: Float, right: Float, bottom: Float, color: Int, radius: Float = 0f) {
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawRoundRect(x, y, right, bottom, radius, radius, paint)
    }

    private fun disk(x: Float, y: Float, radius: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawCircle(x, y, radius, paint)
    }

    private fun line(x: Float, y: Float, right: Float, bottom: Float, width: Float, color: Int) {
        paint.color = color
        paint.strokeWidth = width
        canvas.drawLine(x, y, right, bottom, paint)
    }

    private fun arrow(x: Float, y: Float, degrees: Float, color: Int, scale: Float, outline: Boolean = false) {
        canvas.withTranslation(x, y) {
            canvas.rotate(degrees)
            canvas.scale(scale, scale)
            val path = Path().apply {
                moveTo(20f, 0f)
                lineTo(-15f, -14f)
                lineTo(-8f, 0f)
                lineTo(-15f, 14f)
                close()
            }
            if (outline) {
                paint.strokeWidth = 6f
                paint.style = Paint.Style.STROKE
                paint.color = Color.WHITE
                canvas.drawPath(path, paint)
            }
            paint.color = color
            paint.style = Paint.Style.FILL
            canvas.drawPath(path, paint)
        }
    }
}
