package it.scatti.core

import kotlin.test.*

class AcquisitionTest {
    private val config = WorkoutConfig(20, 1, 60)

    @Test
    fun goodFixIsImmediateButWeakFixNeedsThreeCoherentSamples() {
        val immediate = SessionEngine(config).sample(0, accuracy = 8.0)
        assertEquals(Phase.COUNTDOWN, immediate.state.phase)
        assertEquals(Signal.GOOD, immediate.state.signal)
        assertEquals(listOf(Cue.TICK), immediate.cues)

        for (accuracy in listOf(8.01, 12.0, 20.0)) {
            val engine = SessionEngine(config)
            for (i in 0..1) {
                val point = fix(i * 1_000L, i * 1.5, accuracy = accuracy)
                val u = engine.onFix(point, point.elapsedMs)
                assertEquals(Phase.SEEKING, u.state.phase)
                assertEquals(Signal.WEAK, u.state.signal)
                assertEquals(point, u.state.lastFix)
                assertTrue(u.state.livePath.isEmpty())
                assertTrue(u.cues.isEmpty())
            }
            val confirmed = engine.sample(2_000, east = 3.0, accuracy = accuracy)
            assertEquals(Phase.COUNTDOWN, confirmed.state.phase)
            assertEquals(10, confirmed.state.secondsLeft)
            assertEquals(Signal.WEAK, confirmed.state.signal)
            assertEquals(listOf(Cue.TICK), confirmed.cues)
            assertTrue(engine.tick(2_001).cues.isEmpty())
        }
    }

    @Test
    fun accuracyWorseThanTwentyMetresNeverStartsCountdownOrMovesTheMarker() {
        val engine = SessionEngine(config)
        for (i in 0..15) {
            val update = engine.sample(i * 1_000L, accuracy = 20.01)
            assertEquals(Phase.SEEKING, update.state.phase)
            assertNull(update.state.lastFix)
            assertTrue(update.cues.isEmpty())
        }
        assertEquals(Phase.COUNTDOWN, engine.sample(16_000, accuracy = 7.0).state.phase)
    }

    @Test
    fun burstsDuplicatesAndOldPointsCannotSubstituteForIndependentReadings() {
        val engine = SessionEngine(config)
        for (t in listOf(0L, 10, 100, 100, 100, 2_000)) {
            assertEquals(Phase.SEEKING, engine.sample(t, accuracy = 10.0).state.phase)
        }
        val replay = engine.sample(1_000, east = 1.0, accuracy = 10.0, delay = 1_100)
        assertEquals(2_000L, replay.state.lastFix?.elapsedMs)
        assertEquals(Phase.SEEKING, replay.state.phase)
        assertEquals(Phase.COUNTDOWN, engine.sample(2_600, accuracy = 10.0).state.phase)
    }

    @Test
    fun aConsistentDeliveryDelayCanStillProvideThreeRecentSamples() {
        for (lag in listOf(1_500L, 1_501L)) {
            val engine = SessionEngine(config)
            for (i in 0..1) {
                engine.sample(i * 1_000L, accuracy = 11.0, delay = lag)
                engine.tick(i * 1_000L + lag + 900)
            }
            val state = engine.sample(2_000, accuracy = 11.0, delay = lag).state
            assertEquals(if (lag == 1_500L) Phase.COUNTDOWN else Phase.SEEKING, state.phase)
        }
    }

    @Test
    fun acquisitionWaitsAfterAGapAndStartsWithFreshEvidenceOnly() {
        val engine = SessionEngine(config)
        engine.sample(0, accuracy = 12.0)
        engine.sample(1_000, accuracy = 12.0)
        assertEquals(Phase.SEEKING, engine.tick(9_000).state.phase)
        val stale = engine.sample(2_000, accuracy = 8.0, delay = 7_100)
        assertEquals(Phase.SEEKING, stale.state.phase)
        assertEquals(1_000L, stale.state.lastFix?.elapsedMs)
        assertEquals(Phase.SEEKING, engine.sample(10_000, 100.0, accuracy = 12.0).state.phase)
        assertEquals(Phase.SEEKING, engine.sample(11_000, 100.0, accuracy = 12.0).state.phase)
        assertEquals(Phase.COUNTDOWN, engine.sample(12_000, 100.0, accuracy = 12.0).state.phase)
    }

    @Test
    fun isolatedOutlierOrRejectedRadiusBreaksTheSequence() {
        val outliers = listOf(
            fix(2_000, 14.0, accuracy = 13.0),
            fix(2_000, 90.0, accuracy = 13.0),
            fix(2_000, accuracy = 21.0),
        )
        for (outlier in outliers) {
            val engine = SessionEngine(config)
            engine.sample(0, accuracy = 13.0)
            val previous = engine.sample(1_000, accuracy = 13.0).state.lastFix
            val rejected = engine.onFix(outlier, 2_000)
            assertEquals(Phase.SEEKING, rejected.state.phase)
            assertSame(previous, rejected.state.lastFix)
            assertEquals(Phase.SEEKING, engine.sample(3_000, accuracy = 13.0).state.phase)
            assertEquals(Phase.SEEKING, engine.sample(4_000, accuracy = 13.0).state.phase)
            assertEquals(Phase.COUNTDOWN, engine.sample(5_000, accuracy = 13.0).state.phase)
        }
    }

    @Test
    fun resumeClearsWeakConfirmationAndRequiresSamplesAfterTheCommand() {
        val engine = SessionEngine(config)
        engine.sample(0, accuracy = 12.0)
        engine.sample(1_000, accuracy = 12.0)
        assertNull(engine.pause(1_200).state.lastFix)
        assertNull(engine.resume(1_800).state.lastFix)
        assertNull(engine.sample(1_700, accuracy = 7.0, delay = 200).state.lastFix)
        for (t in 2..3) {
            assertEquals(Phase.SEEKING, engine.sample(t * 1_000L, 50.0, accuracy = 12.0).state.phase)
        }
        val countdown = engine.sample(4_000, 50.0, accuracy = 12.0)
        assertEquals(listOf(Cue.TICK), countdown.cues)
        assertEquals(10, countdown.state.secondsLeft)
    }

    @Test
    fun sustainedWeakStartRecordsAnUncertainTimeAndLeavesTheNextSprintIndependent() {
        val engine = SessionEngine(WorkoutConfig(20, 2, 10))
        for (i in 0..12) engine.sample(i * 1_000L, accuracy = 20.0)
        for (i in 1..4) engine.sample(12_000L + i * 1_000, i * 5.0, accuracy = 20.0)
        val first = engine.tick(16_010).state.results.single()
        assertTrue(first.weakGps)
        assertEquals(4_000L, first.elapsedMs)
        for (i in 1..10) engine.sample(16_000L + i * 1_000, 20.0, accuracy = 5.0)
        for (i in 1..4) engine.sample(26_000L + i * 1_000, 20.0 + i * 5, accuracy = 5.0)
        val results = engine.tick(30_010).state.results
        assertEquals(2, results.size)
        assertFalse(results.last().weakGps)
    }

    @Test
    fun goodSignalDuringSprintCannotUndoAWeakStart() {
        assertTrue(finishAfterWeakAcquisition(firstGoodSecond = 13).weakGps)
        assertTrue(finishAfterWeakAcquisition(firstGoodSecond = 12).weakGps)
        assertFalse(finishAfterWeakAcquisition(firstGoodSecond = 11).weakGps)
    }

    private fun finishAfterWeakAcquisition(firstGoodSecond: Int): SprintResult {
        val engine = SessionEngine(config)
        val cues = mutableListOf<Cue>()
        for (i in 0..12) {
            cues += engine.sample(i * 1_000L, accuracy = if (i < firstGoodSecond) 12.0 else 4.0).cues
        }
        assertEquals(List(10) { Cue.TICK } + Cue.GO, cues)
        for (i in 1..4) engine.sample(12_000L + i * 1_000, i * 5.0)
        return engine.tick(16_100).state.results.single()
    }

    @Test
    fun invalidOrStaleFinalReadingBlocksGo() {
        val engine = SessionEngine(config)
        for (i in 0..9) engine.sample(i * 1_000L)
        val loss = engine.sample(10_000, accuracy = 21.0)
        assertEquals(listOf(Cue.GPS_LOST), loss.cues)
        assertEquals(Phase.PAUSED, loss.state.phase)
        assertTrue(loss.state.livePath.isEmpty())
        assertNull(loss.state.lastFix)

        val delayed = SessionEngine(config)
        for (i in 0..8) delayed.sample(i * 1_000L)
        assertEquals(listOf(Cue.GPS_LOST), delayed.tick(10_001).cues)
    }
}
