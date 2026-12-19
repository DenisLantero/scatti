package it.scatti.core

import kotlin.test.*

class LiveTrackTest {
    @Test
    fun goPublishesTheOriginAndNoTimeTickCopiesTheTrace() {
        val engine = SessionEngine(WorkoutConfig(100, 1, 60))
        for (i in 0..9) {
            val state = engine.sample(i * 1_000L, i * 1.0).state
            assertTrue(state.livePath.isEmpty())
            assertEquals(i * 1_000L, state.lastFix?.elapsedMs)
        }
        val start = engine.sample(10_000, 10.0).state
        assertEquals(Phase.SPRINT, start.phase)
        assertEquals(listOf(fix(10_000, 10.0).point), start.livePath)
        for (i in 1..9) assertSame(start.livePath, engine.tick(10_000L + i * 100).state.livePath)
        val next = engine.sample(11_000, 15.0).state
        assertEquals(2, next.livePath.size)
        assertEquals(1, start.livePath.size)
        assertEquals(next.lastFix?.point, next.livePath.last())
        assertSame(next.livePath, engine.tick(11_100).state.livePath)
        assertSame(next.livePath, engine.sample(12_000, 15.0).state.livePath)
    }

    @Test
    fun rejectedPositionsNeverChangeThePathOrLatestAcceptedFix() {
        val engine = started(100)
        val running = engine.sample(11_000, 5.0).state
        for (bad in listOf(fix(11_000, 8.0), fix(10_500), fix(12_000, 300.0), fix(12_100, 10.0, accuracy = 25.0))) {
            val update = engine.onFix(bad, 12_200).state
            assertSame(running.lastFix, update.lastFix)
            assertSame(running.livePath, update.livePath)
        }
        val good = engine.sample(13_000, 15.0).state
        assertEquals(listOf(fix(10_000).point, fix(11_000, 5.0).point, fix(13_000, 15.0).point), good.livePath)
        assertEquals(13_000L, good.lastFix?.elapsedMs)
    }

    @Test
    fun movingStartRefinesTheOriginWithoutRecordingCountdownTravel() {
        val engine = SessionEngine(WorkoutConfig(100, 1, 60))
        for (i in 0..9) engine.sample(i * 1_000L, i * 2.0)
        val go = engine.tick(10_000).state
        assertEquals(18.0, go.livePath.single().eastM, 1e-5)
        val late = engine.sample(9_500, 19.0, delay = 600).state
        assertEquals(19.0, late.livePath.single().eastM, 1e-5)
        val moving = engine.sample(10_500, 21.0).state
        assertEquals(20.0, moving.livePath.first().eastM, 1e-5)
        assertEquals(18.0, go.livePath.single().eastM, 1e-5)
    }

    @Test
    fun recoveryKeepsTheLatestPositionAndStartsAnIndependentTrace() {
        val engine = started(10, repetitions = 2, recovery = 10)
        val one = engine.sample(11_000, 6.0).state.livePath
        val arrival = engine.sample(12_000, 12.0).state
        assertTrue(arrival.livePath.isEmpty())
        assertEquals(12.0, requireNotNull(arrival.lastFix).point.eastM, 1e-5)
        assertEquals(10.0, arrival.results.single().path.last().eastM, 1e-5)
        assertEquals(6.0, one.last().eastM, 1e-5)
        for (i in 1..9) {
            val rest = engine.sample(12_000L + i * 1_000, 12.0 + i).state
            assertTrue(rest.livePath.isEmpty())
            assertEquals(12.0 + i, requireNotNull(rest.lastFix).point.eastM, 1e-5)
        }
        val two = engine.sample(22_000, 22.0).state
        assertEquals(22.0, two.livePath.single().eastM, 1e-5)
        engine.sample(23_000, 28.0)
        val end = engine.sample(24_000, 34.0).state
        assertEquals(Phase.FINISHED, end.phase)
        assertTrue(end.livePath.isEmpty())
        assertNull(end.lastFix)
        assertEquals(2, end.results.size)
        assertEquals(22.0, end.results.last().path.first().eastM, 1e-5)
    }

    @Test
    fun pauseLossResumeAndManualFinishDiscardTheLiveTrace() {
        for (gpsLoss in listOf(false, true)) {
            val engine = started(100)
            val first = engine.sample(11_000, 5.0).state
            assertEquals(2, first.livePath.size)
            val paused = if (gpsLoss) engine.gpsLost(11_100) else engine.pause(11_100)
            val resumed = engine.resume(12_000)
            for (state in listOf(paused.state, resumed.state)) {
                assertTrue(state.livePath.isEmpty())
                assertNull(state.lastFix)
            }
            for (i in 0..10) engine.sample(12_100L + i * 1_000, 300.0)
            assertEquals(300.0, engine.tick(22_101).state.livePath.single().eastM, 1e-5)
            val end = engine.finish(22_200).state
            assertTrue(end.livePath.isEmpty())
            assertNull(end.lastFix)
            assertTrue(end.results.isEmpty())
        }
    }
}
