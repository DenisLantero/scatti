package it.scatti.map

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import it.scatti.core.GeoPoint
import it.scatti.core.SprintResult
import it.scatti.core.WorkoutConfig
import it.scatti.core.WorkoutRecord
import java.io.File
import java.time.Instant
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkoutCardTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val samples = InstrumentationRegistry.getArguments().getString("saveCardSamples") == "true"

    @Test
    fun tenOutAndBackSprintsRequestOnlyVisibleTilesAndRetainBothDirections() = runBlocking {
        val record = example(10, 100, backAndForth = true)
        val requested = ConcurrentLinkedQueue<TileId>()
        val bitmap = workoutCard(context, record) {
            requested.add(it)
            null
        }
        assertEquals(cardMap(record.results).tiles.map { it.id }.distinct().toSet(), requested.toSet())
        assertEquals(requested.size, requested.toSet().size)
        verifyImage(bitmap, 10)
        if (samples) {
            save(bitmap, "card-offline")
            val online = renderWorkoutCard(context, record)
            save(online, "card-10")
            online.recycle()
        }
        bitmap.recycle()
    }

    @Test
    fun partialWithFiveDifferentTracksAndFiftyResultsStayLegible() = runBlocking {
        val partial = example(5, 200, planned = 10)
        val small = workoutCard(context, partial) { null }
        verifyImage(small, 5)
        if (samples) {
            val online = renderWorkoutCard(context, partial)
            save(online, "card-5")
            online.recycle()
        }
        small.recycle()
        val long = workoutCard(context, example(50, 400, backAndForth = true)) { null }
        verifyImage(long, 50)
        if (samples) save(long, "card-50")
        long.recycle()
        if (samples) {
            val dense = workoutCard(context, example(50, 100)) { null }
            save(dense, "card-dense")
            dense.recycle()
        }
    }

    @Test
    fun missingTracksKeepAllTimesWithoutAnyNetworkRequests() = runBlocking {
        val recorded = example(5, 400)
        val record = recorded.copy(results = recorded.results.map { it.copy(path = emptyList()) })
        val bitmap = workoutCard(context, record) { error("No tiles needed") }
        verifyImage(bitmap, 5)
        if (samples) save(bitmap, "card-no-path")
        bitmap.recycle()
    }

    private fun verifyImage(bitmap: Bitmap, n: Int) {
        val layout = CardLayout(n)
        assertEquals(CARD_WIDTH, bitmap.width)
        assertEquals(layout.height, bitmap.height)
        // Every row, including the last result in the second column, has a numbered marker.
        for (i in 0 until n) {
            val cx = 81 + i / layout.rows * 516
            val cy = layout.timesTop + (i % layout.rows) * layout.rowHeight + layout.rowHeight / 2
            assertTrue(bitmap.getPixel(cx - 20, cy) != bitmap.getPixel(10, cy))
        }
    }

    private fun save(bitmap: Bitmap, stem: String) {
        val file = File(context.cacheDir, "$stem.png")
        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        assertEquals(bitmap.height, bounds.outHeight)
        assertEquals(bitmap.width, bounds.outWidth)
    }

    private fun example(n: Int, metres: Int, planned: Int = n, backAndForth: Boolean = false): WorkoutRecord {
        val origin = GeoPoint(45.4734, 9.1740)
        val results = (1..n).map { number ->
            val start = if (backAndForth) 0.0 else (number - (n + 1) / 2) * metres * 1.08
            val path = (0..20).map { i ->
                val t = if (backAndForth && number % 2 == 0) 1 - i / 20.0 else i / 20.0
                val at = start + (t - 0.5) * metres
                val angle = if (at < 0) 245.0 else 65.0
                val point = origin.destination(angle, kotlin.math.abs(at))
                point.destination(335.0, 0.04 * metres * (1 + sin((at / metres) * 2.6)))
            }
            SprintResult(number, metres * 158L + (number * 457L) % 1580L, number % 4 == 0, path)
        }
        return WorkoutRecord(Instant.parse("2026-12-19T13:55:00Z").toEpochMilli(),
            WorkoutConfig(metres, planned, 60), results)
    }
}
