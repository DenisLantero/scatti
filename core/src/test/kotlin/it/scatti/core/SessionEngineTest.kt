package it.scatti.core

import kotlin.test.*

class SessionEngineTest {
    @Test
    fun allThreeProgrammesRunHandsFreeWithoutATrailingRest() {
        val programmes = listOf(WorkoutConfig(100, 10, 60), WorkoutConfig(200, 10, 60), WorkoutConfig(400, 5, 60))
        assertEquals(programmes, WorkoutConfig.presets)
        for (config in programmes) {
            val engine = SessionEngine(config)
            val cues = mutableListOf<Cue>()
            var elapsed = 0L
            var east = 0.0
            var state = SessionState(config)
            fun sample() {
                val update = engine.sample(elapsed, east)
                state = update.state
                cues += update.cues
                elapsed += 1_000
            }
            repeat(11) { sample() }
            repeat(config.repetitions) { index ->
                assertEquals(Phase.SPRINT, state.phase)
                assertEquals(index + 1, state.currentRep)
                val direction = if (index % 2 == 0) 1 else -1
                repeat(config.distanceM / 5) {
                    east += 5.0 * direction
                    sample()
                }
                assertEquals(index + 1, state.results.size)
                assertEquals(config.distanceM * 200L, state.results.last().elapsedMs)
                assertFalse(state.results.last().weakGps)
                if (index < config.repetitions - 1) {
                    assertEquals(Phase.RECOVERY, state.phase)
                    repeat(config.recoverySec) { sample() }
                }
            }
            assertEquals(Phase.FINISHED, state.phase)
            assertEquals(config.repetitions * 10, cues.count { it == Cue.TICK })
            assertEquals(config.repetitions, cues.count { it == Cue.GO })
            assertEquals(config.repetitions - 1, cues.count { it == Cue.ARRIVAL })
            assertEquals(1, cues.count { it == Cue.COMPLETE })
            assertEquals(Cue.COMPLETE, cues.last())
        }
    }

    @Test
    fun waitsForAnAccurateFixAndEmitsExactlyTenTicks() {
        val engine = SessionEngine(WorkoutConfig.presets.first())
        assertEquals(Phase.SEEKING, engine.tick(0).state.phase)
        assertEquals(Signal.WEAK, engine.sample(100, accuracy = 12.0).state.signal)
        assertEquals(Phase.SEEKING, engine.tick(15_000).state.phase)
        for (i in 0..9) {
            val t = 20_000L + i * 1_000
            val update = engine.sample(t)
            assertEquals(Phase.COUNTDOWN, update.state.phase)
            assertEquals(10 - i, update.state.secondsLeft)
            assertEquals(listOf(Cue.TICK), update.cues)
            assertTrue(engine.tick(t).cues.isEmpty())
            assertTrue(engine.tick(t + 999).cues.isEmpty())
        }
        val go = engine.tick(30_000)
        assertEquals(listOf(Cue.GO), go.cues)
        assertEquals(Phase.SPRINT, go.state.phase)
        assertEquals(0, go.state.sprintElapsedMs)
        assertTrue(engine.sample(30_000).cues.isEmpty())
        assertEquals(654L, engine.tick(30_654).state.sprintElapsedMs)
    }

    @Test
    fun missedTicksDoNotPlayBackAndLateGoUsesActualCueTime() {
        val engine = SessionEngine(WorkoutConfig(10, 1, 60))
        assertEquals(listOf(Cue.TICK), engine.sample(0).cues)
        assertEquals(listOf(Cue.TICK), engine.sample(2_100).cues)
        assertEquals(8, engine.tick(2_101).state.secondsLeft)
        assertTrue(engine.sample(3_950).cues.isEmpty())
        for (i in 4..9) engine.sample(i * 1_000L)
        val delayed = engine.sample(10_430)
        assertEquals(listOf(Cue.GO), delayed.cues)
        assertEquals(0L, delayed.state.sprintElapsedMs)
        engine.sample(11_430, 5.0)
        val result = engine.sample(12_430, 10.0)
        assertEquals(2_000L, result.state.results.single().elapsedMs)
    }

    @Test
    fun reactionCountsAndArrivalIsInterpolatedBetweenFixes() {
        val engine = started(100)
        engine.sample(11_000)
        engine.sample(12_000)
        for (step in 1..16) {
            val now = 12_000L + step * 1_000
            val u = engine.sample(now, step * 6.0)
            assertEquals(Phase.SPRINT, u.state.phase)
            assertEquals(6.0 * step, u.state.distanceM, 1e-5)
        }
        val done = engine.sample(29_000, 102.0, delay = 400)
        val result = done.state.results.single()
        assertEquals(18_667L, result.elapsedMs)
        assertEquals(100.0, result.path.last().eastM, 1e-5)
        assertEquals(0.0, result.path.first().eastM, 1e-5)
        assertFalse(result.weakGps)
        assertEquals(listOf(Cue.COMPLETE), done.cues)
        assertEquals(Phase.FINISHED, done.state.phase)
        assertEquals(SessionUpdate(done.state), engine.sample(30_000, 109.0))
        assertEquals(SessionUpdate(done.state), engine.finish(30_100))
        assertEquals(SessionUpdate(done.state), engine.pause(30_200))
        assertEquals(SessionUpdate(done.state), engine.gpsLost(30_300))
        assertEquals(SessionUpdate(done.state), engine.resume(30_400))
    }

    @Test
    fun countdownIsInsideRecoveryAndWalkingDoesNotEnterEitherTrack() {
        val engine = started(20, repetitions = 2)
        for (i in 1..3) engine.sample(10_000L + i * 1_000, i * 6.0)
        val arrival = engine.sample(14_000, 24.0, delay = 200)
        assertEquals(listOf(Cue.ARRIVAL), arrival.cues)
        assertEquals(Phase.RECOVERY, arrival.state.phase)
        assertEquals(60, arrival.state.secondsLeft)
        assertEquals(2, arrival.state.currentRep)
        assertEquals(3_333, arrival.state.results.single().elapsedMs)
        val next = (1..60).map { i ->
            engine.sample(14_200L + i * 1_000, 24.0 + i)
        }
        assertTrue(next.take(49).all { it.state.phase == Phase.RECOVERY && it.cues.isEmpty() })
        assertEquals((10 downTo 1).toList(), next.slice(49..58).map { it.state.secondsLeft })
        assertEquals(List(10) { Cue.TICK } + Cue.GO, next.flatMap { it.cues })
        assertEquals(0.0, next.last().state.distanceM)
        for (i in 1..4) engine.sample(74_200L + i * 1_000, 84.0 - i * 4)
        val end = engine.sample(79_200, 64.0)
        assertEquals(listOf(Cue.COMPLETE), end.cues)
        assertEquals(2, end.state.results.size)
        val (first, second) = end.state.results
        assertEquals(20.0, first.path.last().eastM, 1e-5)
        assertEquals(2, second.number)
        assertEquals(5_000, second.elapsedMs)
        assertEquals(84.0, second.path.first().eastM, 1e-5)
        assertEquals(64.0, second.path.last().eastM, 1e-5)
    }

    @Test
    fun shortestRestDoesNotPlayTickOverArrival() {
        val engine = started(10, repetitions = 2, recovery = 10)
        engine.sample(11_000, 5.0)
        val arrival = engine.sample(12_000, 10.0)
        assertEquals(listOf(Cue.ARRIVAL), arrival.cues)
        assertEquals(Phase.COUNTDOWN, arrival.state.phase)
        assertEquals(10, arrival.state.secondsLeft)
        assertTrue(engine.tick(12_001).cues.isEmpty())
        for (i in 1..9) assertEquals(listOf(Cue.TICK), engine.sample(12_000L + i * 1_000, 10.0).cues)
        assertEquals(listOf(Cue.GO), engine.sample(22_000, 10.0).cues)
    }

    @Test
    fun pauseBeforeStartDisarmsCountdownAndRequiresFreshAcquisition() {
        val engine = SessionEngine(WorkoutConfig(100, 2, 60))
        for (i in 0..7) engine.sample(i * 1_000L)
        val paused = engine.pause(7_050)
        assertEquals(Phase.PAUSED, paused.state.phase)
        assertFalse(paused.state.pausedForGps)
        assertEquals(paused, engine.tick(15_000))
        assertEquals(paused, engine.sample(16_000, 150.0))
        assertEquals(Phase.SEEKING, engine.resume(17_000).state.phase)
        assertEquals(Phase.SEEKING, engine.sample(16_900, 155.0, delay = 300).state.phase)
        assertEquals(Phase.SEEKING, engine.tick(18_000).state.phase)
        assertEquals(10, engine.sample(18_500, 300.0).state.secondsLeft)
        assertEquals(Phase.COUNTDOWN, engine.resume(18_600).state.phase)
        for (i in 1..9) engine.sample(18_500L + i * 1_000, 300.0)
        assertEquals(listOf(Cue.GO), engine.tick(28_500).cues)
    }

    @Test
    fun interruptedSprintIsRepeatedWithTheSameNumberFromANewPosition() {
        val engine = started(10, repetitions = 2)
        engine.sample(11_000, 6.0)
        val pause = engine.pause(11_001)
        assertEquals(0.0, pause.state.distanceM)
        assertTrue(pause.state.results.isEmpty())
        engine.resume(11_700)
        engine.warmUp(12_000, 120.0)
        engine.sample(23_000, 125.0)
        val result = engine.sample(24_000, 130.0)
        assertEquals(1, result.state.results.single().number)
        assertEquals(120.0, result.state.results.single().path.first().eastM, 1e-5)
        assertEquals(2_000L, result.state.results.single().elapsedMs)
        val restPause = engine.pause(24_500)
        assertEquals(2, restPause.state.currentRep)
        assertEquals(Phase.SEEKING, engine.resume(25_000).state.phase)
        engine.warmUp(25_000, 130.0)
        engine.sample(36_000, 136.0)
        val partial = engine.finish(36_500)
        assertEquals(Phase.FINISHED, partial.state.phase)
        assertEquals(result.state.results, partial.state.results)
        assertEquals(0.0, partial.state.distanceM)
        assertTrue(partial.cues.isEmpty())
    }

    @Test
    fun lossAlarmsOnceThenWaitsForManualResume() {
        val engine = started(20)
        engine.sample(11_000, 7.0)
        assertEquals(Signal.WEAK, engine.tick(13_501).state.signal)
        assertEquals(Phase.SPRINT, engine.tick(15_999).state.phase)
        val loss = engine.tick(16_000)
        assertEquals(Phase.PAUSED, loss.state.phase)
        assertEquals(Signal.LOST, loss.state.signal)
        assertEquals(listOf(Cue.GPS_LOST), loss.cues)
        assertTrue(loss.state.pausedForGps)
        assertTrue(loss.state.results.isEmpty())
        assertEquals(SessionUpdate(loss.state), engine.gpsLost(16_050))
        assertEquals(SessionUpdate(loss.state), engine.sample(16_200, 28.0))
        assertEquals(Phase.SEEKING, engine.resume(16_250).state.phase)
        engine.warmUp(17_000, 28.0)
        for (i in 1..4) engine.sample(27_000L + i * 1_000, 28.0 + i * 5)
        val retry = engine.tick(31_001).state.results.single()
        assertEquals(4_000L, retry.elapsedMs)
        assertFalse(retry.weakGps)
    }

    @Test
    fun aFreshPointCannotHideALongGapBetweenCallbacks() {
        val engine = started(20)
        val loss = engine.sample(16_000, 30.0)
        assertEquals(Phase.PAUSED, loss.state.phase)
        assertEquals(listOf(Cue.GPS_LOST), loss.cues)
        assertTrue(loss.state.results.isEmpty())
    }

    @Test
    fun anOutdatedOriginCannotStartASprintAtTheEndOfCountdown() {
        val engine = SessionEngine(WorkoutConfig(100, 1, 60))
        for (i in 0..7) engine.sample(i * 1_000L)
        val blocked = engine.tick(10_000)
        assertEquals(listOf(Cue.GPS_LOST), blocked.cues)
        assertEquals(Phase.PAUSED, blocked.state.phase)
        assertTrue(blocked.state.results.isEmpty())
    }

    @Test
    fun unusableFixesCannotKeepAnActiveSprintAlive() {
        val engine = started(100)
        for (i in 1..4) {
            val invalid = engine.sample(10_000L + i * 1_000, east = i * 6.0, accuracy = 25.0)
            assertEquals(0.0, invalid.state.distanceM)
            assertEquals(Signal.WEAK, invalid.state.signal)
            assertTrue(invalid.cues.isEmpty())
        }
        val loss = engine.sample(15_000, 30.0, accuracy = 25.0)
        assertEquals(Phase.PAUSED, loss.state.phase)
        assertEquals(listOf(Cue.GPS_LOST), loss.cues)
    }

    @Test
    fun qualityCutoffsIncludeTheBoundaryValues() {
        val engine = SessionEngine(WorkoutConfig(20, 1, 60))
        assertEquals(Phase.SEEKING, engine.sample(0, accuracy = 8.01).state.phase)
        assertEquals(Phase.COUNTDOWN, engine.sample(1_000, accuracy = 8.0).state.phase)
        for (i in 2..11) engine.sample(i * 1_000L)
        val weak = engine.sample(12_000, east = 9.0, accuracy = 20.0)
        assertEquals(Signal.WEAK, weak.state.signal)
        assertEquals(9.0, weak.state.distanceM, 1e-5)
        assertEquals(9.0, engine.sample(13_000, 17.0, accuracy = 20.01).state.distanceM, 1e-5)
        assertTrue(engine.sample(14_000, 25.0).state.results.single().weakGps)
    }

    @Test
    fun disabledProviderInterruptsAnyActivePhaseWithoutLosingCompletedResults() {
        val engine = SessionEngine(WorkoutConfig(10, 3, 60))
        assertEquals(listOf(Cue.GPS_LOST), engine.gpsLost(0).cues)
        engine.resume(1)
        engine.sample(100)
        assertEquals(listOf(Cue.GPS_LOST), engine.gpsLost(150).cues)
        engine.resume(200)
        engine.warmUp(1_000)
        engine.sample(12_000, 10.0)
        val loss = engine.gpsLost(12_100)
        assertEquals(1, loss.state.results.size)
        assertEquals(2, loss.state.currentRep)
        assertEquals(Phase.PAUSED, loss.state.phase)
        assertEquals(loss.state.results, engine.finish(12_200).state.results)
    }

    @Test
    fun weakFixIsRememberedEvenAfterSignalRecovers() {
        val engine = started(20)
        assertEquals(Signal.WEAK, engine.sample(11_000, 6.0, accuracy = 13.0).state.signal)
        assertEquals(Signal.GOOD, engine.sample(12_000, 12.0).state.signal)
        engine.sample(13_000, 18.0)
        val result = engine.sample(14_000, 24.0).state.results.single()
        assertTrue(result.weakGps)
        assertEquals(3_333L, result.elapsedMs)
    }

    @Test
    fun shortDropoutCanFinishWithAWarning() {
        val engine = started(20)
        engine.sample(11_000, 5.0)
        val result = engine.sample(14_500, 22.5)
        assertEquals(listOf(Cue.COMPLETE), result.cues)
        assertTrue(result.state.results.single().weakGps)
        assertEquals(4_000L, result.state.results.single().elapsedMs)
    }

    @Test
    fun staleRepeatedAndOutOfOrderSamplesDoNotAdvanceDistanceOrClockTwice() {
        val engine = started(20)
        engine.sample(11_000, 5.0)
        val repeated = engine.sample(11_000, 15.0)
        assertEquals(5.0, repeated.state.distanceM, 1e-5)
        val late = engine.sample(10_200, 20.0, delay = 1_500)
        assertEquals(5.0, late.state.distanceM, 1e-5)
        val future = engine.onFix(fix(14_000, 20.0), 11_800)
        assertEquals(5.0, future.state.distanceM, 1e-5)
        val stale = engine.sample(11_100, 20.0, delay = 2_100)
        assertEquals(5.0, stale.state.distanceM, 1e-5)
        assertEquals(3_200L, engine.tick(13_000).state.sprintElapsedMs)
    }

    @Test
    fun jumpIsRejectedAndDoesNotPoisonTheNextPosition() {
        val engine = started(20)
        engine.sample(11_000, 7.0)
        val jump = engine.sample(12_000, 150.0)
        assertEquals(Phase.SPRINT, jump.state.phase)
        assertEquals(Signal.WEAK, jump.state.signal)
        assertEquals(7.0, jump.state.distanceM, 1e-5)
        val result = engine.sample(13_000, 21.0).state.results.single()
        assertEquals(2_857, result.elapsedMs)
        assertTrue(result.path.all { it.eastM <= 20.01 })
        assertTrue(result.weakGps)
    }

    @Test
    fun malformedAndVeryInaccuratePositionsNeverBecomeAnOrigin() {
        val engine = SessionEngine(WorkoutConfig(10, 1, 60))
        val bad = listOf(
            fix(0).copy(point = GeoPoint(95.0, 0.0)),
            fix(0).copy(point = GeoPoint(Double.NaN, 0.0)),
            fix(0).copy(point = GeoPoint(30.0, Double.POSITIVE_INFINITY)),
            fix(0, accuracy = Double.NaN), fix(0, accuracy = -1.0), fix(0, accuracy = 0.0),
            fix(0, accuracy = 30.0), fix(-1),
        )
        for (f in bad) {
            val update = engine.onFix(f, 0)
            assertEquals(Phase.SEEKING, update.state.phase)
            assertTrue(update.cues.isEmpty())
        }
        assertEquals(Phase.SEEKING, engine.sample(1_000, delay = 3_000).state.phase)
        assertEquals(Phase.COUNTDOWN, engine.sample(4_000).state.phase)
    }
}

internal fun started(distance: Int, repetitions: Int = 1, recovery: Int = 60) =
    SessionEngine(WorkoutConfig(distance, repetitions, recovery)).apply { warmUp() }

private fun SessionEngine.warmUp(start: Long = 0, east: Double = 0.0) {
    for (i in 0..9) sample(start + i * 1_000L, east)
    assertEquals(listOf(Cue.GO), sample(start + 10_000, east).cues)
}

internal fun SessionEngine.sample(
    t: Long, east: Double = 0.0, north: Double = 0.0, accuracy: Double = 3.0, delay: Long = 0,
) = onFix(fix(t, east, north, accuracy), t + delay)

internal fun fix(t: Long, east: Double = 0.0, north: Double = 0.0, accuracy: Double = 3.0) =
    GpsFix(GeoPoint(Math.toDegrees(north / RADIUS), Math.toDegrees(east / RADIUS)), t, accuracy)

private const val RADIUS = 6_371_008.8
internal val GeoPoint.eastM get() = Math.toRadians(longitude) * RADIUS
internal val GeoPoint.northM get() = Math.toRadians(latitude) * RADIUS
