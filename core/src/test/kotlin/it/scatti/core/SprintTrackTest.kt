package it.scatti.core

import kotlin.math.*
import kotlin.test.*

class SprintTrackTest {
    @Test
    fun noisyStationaryReceiverDoesNotAccumulateLapDistance() {
        val engine = started(10)
        repeat(150) { index ->
            val t = 11_000L + index * 1_000
            val east = if (index % 2 == 0) 2.9 else -2.9
            val update = engine.sample(t, east)
            assertEquals(Phase.SPRINT, update.state.phase)
            assertEquals(0.0, update.state.distanceM)
        }
    }

    @Test
    fun jitterAroundAnOffCentreOriginNeverLooksLikeRepeatedUTurns() {
        val engine = started(10)
        repeat(60) { index ->
            val t = 11_000L + index * 1_000
            // The first sample was on the west edge of a 3.5 m error radius.
            val east = if (index % 2 == 0) 7.0 else 0.0
            val update = engine.sample(t, east)
            assertEquals(Phase.SPRINT, update.state.phase)
            assertTrue(update.state.distanceM <= 7.01)
        }
    }

    @Test
    fun occasionalPositionSpikesCannotBecomeRepeatedTurnsAtRest() {
        val engine = started(100)
        repeat(90) { index ->
            val east = if (index % 3 == 0) 11.0 else 0.0
            val state = engine.sample(11_000L + index * 1_000, east).state
            assertEquals(Phase.SPRINT, state.phase)
            assertTrue(state.distanceM <= 11.01)
        }
    }

    @Test
    fun reliableZeroSpeedRejectsApparentDrift() {
        val engine = SessionEngine(WorkoutConfig(20, 1, 60))
        for (i in 0..40) {
            val t = i * 1_000L
            val point = fix(t, (i - 10).coerceAtLeast(0) * 1.6).copy(speedMps = 0.2, speedAccuracyMps = 0.3)
            val state = engine.onFix(point, t).state
            assertEquals(0.0, state.distanceM)
        }
    }

    @Test
    fun zeroSpeedWithoutUncertaintyFallsBackToPositions() {
        val engine = started(20)
        for (i in 1..4) {
            val t = 10_000L + i * 1_000
            engine.onFix(fix(t, i * 5.0).copy(speedMps = 0.0), t)
        }
        assertEquals(4_000L, engine.tick(14_000).state.results.single().elapsedMs)
    }

    @Test
    fun straightAtHighFrequencyStillClipsTheFirstCrossing() {
        val engine = started(100)
        for (i in 1..200) {
            val update = engine.sample(10_000L + i * 100, i * 0.5)
            if (i < 200) assertTrue(update.state.results.isEmpty())
            else {
                val result = update.state.results.single()
                assertEquals(20_000L, result.elapsedMs)
                assertEquals(100.0, result.path.last().eastM, 1e-5)
                assertTrue(result.path.size <= 102)
            }
        }
    }

    @Test
    fun targetShortlyAfterAnAnchorDoesNotRequireExtraMetres() {
        val engine = started(17)
        for (i in 1..17) engine.sample(10_000L + i * 200, i * 1.0)
        assertEquals(3_400L, engine.tick(13_400).state.results.single().elapsedMs)
    }

    @Test
    fun stationaryCountdownPreservesFirstStrideWhenNoFixCoincidesWithGo() {
        val engine = SessionEngine(WorkoutConfig(10, 1, 60))
        for (i in 0..9) engine.sample(i * 1_000L)
        assertEquals(listOf(Cue.GO), engine.tick(10_000).cues)
        assertEquals(5.0, engine.sample(11_000, east = 5.0).state.distanceM, 1e-5)
        val result = engine.sample(12_000, east = 10.0).state.results.single()
        assertEquals(2_000, result.elapsedMs)
        assertEquals(0.0, result.path.first().eastM, 1e-5)
    }

    @Test
    fun positionAtGoExcludesMovementDuringTheLastPartOfCountdown() {
        val engine = SessionEngine(WorkoutConfig(10, 1, 60))
        engine.sample(0, -20.0)
        for (i in 1..10) engine.sample(i * 1_000L - 500, -21.0 + i * 2)
        assertEquals(listOf(Cue.GO), engine.tick(10_000).cues)
        engine.sample(10_500, 1.0)
        engine.sample(11_500, 6.0)
        val result = engine.sample(12_500, 11.0).state.results.single()
        assertEquals(0.0, result.path.first().eastM, 1e-5)
        assertEquals(10.0, result.path.last().eastM, 1e-5)
        assertEquals(2_300L, result.elapsedMs)
    }

    @Test
    fun rightAngleAndUTurnCountTheRouteNotTheDistanceFromTheStart() {
        for (turn in listOf(90, 180)) {
            val engine = started(100)
            for (i in 1..10) engine.sample(10_000L + i * 1_000, i * 5.0)
            for (i in 1..10) {
                val east = if (turn == 90) 50.0 else 50.0 - i * 5
                val north = if (turn == 90) i * 5.0 else 0.0
                engine.sample(20_000L + i * 1_000, east, north)
            }
            val result = engine.tick(30_001).state.results.single()
            assertEquals(20_000L, result.elapsedMs)
            assertTrue(result.path.any { abs(it.eastM - 50.0) < 1e-5 && abs(it.northM) < 1e-5 })
            assertEquals(if (turn == 90) 50.0 else 0.0, result.path.last().northM, 1e-5)
        }
    }

    @Test
    fun estimatesAFull400MetreLoopDespiteFinishingNearTheStart() {
        val engine = started(400)
        val radius = 400.0 / (2 * PI)
        for (i in 1..81) {
            val angle = 2 * PI * i / 80
            engine.sample(10_000L + i * 1_000, radius * sin(angle), radius * (1 - cos(angle)))
        }
        val result = engine.tick(91_001).state.results.single()
        assertTrue(abs(result.elapsedMs - 80_000L) < 1_000L)
        assertTrue(abs(result.path.last().eastM) < 5.0)
        assertTrue(result.path.maxOf { it.northM } > 120.0)
        assertFalse(result.weakGps)
    }

    @Test
    fun interpolationCrossesTheAntimeridianByTheShortRoute() {
        val engine = SessionEngine(WorkoutConfig(10, 1, 60))
        val metresToDegrees = Math.toDegrees(1.0 / 6_371_008.8)
        for (i in 0..12) {
            val x = -6.0 + (i - 10).coerceAtLeast(0) * 6.5
            val longitude = if (x < 0) 180.0 + x * metresToDegrees else -180.0 + x * metresToDegrees
            val t = i * 1_000L
            engine.onFix(GpsFix(GeoPoint(0.0, longitude), t, 3.0), t)
        }
        val result = engine.tick(12_000).state.results.single()
        assertEquals(-180.0 + 4.0 * metresToDegrees, result.path.last().longitude, 1e-8)
        assertEquals(1_538L, result.elapsedMs)
    }
}
