package it.scatti.core

import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpeedEstimateTest {
    @Test
    fun noisyPositionsDoNotTriggerAnEarlyArrivalWhenSpeedCorroboratesThePace() {
        val engine = started(100)
        // The first step has no velocity estimate. Subsequent samples report a steady 5 m/s.
        for (i in 1..21) {
            val t = 10_000L + i * 1_000L
            val point = fix(t, i * 5.0, north = if ((i / 4) % 2 == 0) 0.0 else 6.0, accuracy = 4.0)
                .copy(speedMps = 5.0, speedAccuracyMps = 0.2)
            engine.onFix(point, t)
        }
        val result = engine.tick(31_100L).state.results.single()
        assertTrue(abs(result.elapsedMs - 20_000L) < 400L)
        assertFalse(result.weakGps)
    }

    @Test
    fun missingOrUncertainSpeedUsesPositionsAndDoesNotJumpWhenTheSourceChanges() {
        val engine = started(80)
        for (i in 1..16) {
            val t = 10_000L + i * 1_000L
            val sample = when (i % 5) {
                0 -> fix(t, i * 5.0).copy(speedMps = 11.0, speedAccuracyMps = 3.0)
                1 -> fix(t, i * 5.0).copy(speedMps = Double.NaN, speedAccuracyMps = 0.3)
                2 -> fix(t, i * 5.0)
                else -> fix(t, i * 5.0).copy(speedMps = 5.0, speedAccuracyMps = 0.2)
            }
            engine.onFix(sample, t)
        }
        assertEquals(16_000, engine.tick(26_010).state.results.single().elapsedMs)
    }

    @Test
    fun staleSpeedCannotFinishAStoppedRunnerAndTheConflictIsFlagged() {
        val engine = started(100)
        for (i in 1..28) {
            val t = 10_000L + i * 1_000
            val sample = fix(t, minOf(i, 19) * 5.0).copy(speedMps = 5.0, speedAccuracyMps = 0.2)
            val state = engine.onFix(sample, t).state
            assertEquals(Phase.SPRINT, state.phase)
            assertTrue(state.distanceM <= 95.01)
        }
        assertTrue(engine.sample(39_000L, 101.0).state.results.single().weakGps)
    }

    @Test
    fun aTurnImmediatelyAfterAnAnchorStillCountsTheReturnLeg() {
        val engine = started(100)
        repeat(20) { i ->
            val total = (i + 1) * 5.0
            val east = if (total <= 45) total else 90 - total
            engine.sample(11_000L + i * 1_000L, east)
        }
        val result = engine.tick(30_001L).state.results.single()
        assertEquals(20_000L, result.elapsedMs)
        assertEquals(-10.0, result.path.last().eastM, 1e-4)
    }

    @Test
    fun twoMinutesOfStationaryNoiseDoNotBecomeA100MetreSprint() {
        // Seeded drift across the edge of the reported accuracy circle. No speed is available.
        for (correlation in listOf(0.0, 0.7)) {
            val random = Random(1451)
            repeat(500) {
                val engine = SessionEngine(WorkoutConfig(100, 1, 60))
                var x = random.nextGaussian() * 5
                var y = random.nextGaussian() * 5
                val residual = sqrt(max(0.0, 1.0 - correlation * correlation)) * 5
                for (i in 0..130) {
                    x = correlation * x + residual * random.nextGaussian()
                    y = correlation * y + residual * random.nextGaussian()
                    val state = engine.sample(i * 1_000L, x, y, 7.5).state
                    assertTrue(state.results.isEmpty(), "Unexpected crossing at sample $i")
                }
            }
        }
    }
}
