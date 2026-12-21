package it.scatti.service

import it.scatti.core.Cue
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CueWaveTest {
    @Test
    fun bothFinishCuesLastNearlyTwoSecondsAndVibrateOnEachBeat() {
        for (cue in Cue.entries) {
            val samples = CueWave.samples(cue)
            val duration = CueWave.durationMs(cue)
            assertEquals(duration * CueWave.RATE / 1_000, samples.size.toLong())
            if (cue != Cue.ARRIVAL && cue != Cue.COMPLETE) {
                assertNull(CueWave.vibration(cue))
                continue
            }
            assertEquals(1920L, duration)
            val pattern = assertNotNull(CueWave.vibration(cue))
            assertEquals(if (cue == Cue.ARRIVAL) 4 else 6, pattern.size)
            assertTrue(pattern.sum() <= duration)
            var startMs = 0L
            for ((i, ms) in pattern.withIndex()) {
                if (i % 2 == 1) {
                    val start = (startMs * CueWave.RATE / 1000).toInt()
                    assertTrue(samples.sliceArray(start until start + 4800).count { it.toInt() != 0 } > 4000)
                }
                startMs += ms
            }
        }
    }

    @Test
    fun shortestRestCanPlayTheNextTickBetweenArrivalTones() {
        val samples = CueWave.samples(Cue.ARRIVAL)
        assertTrue(samples.sliceArray(48_000 until 55_200).all { it.toInt() == 0 })
    }

    @Test
    fun eachCueStartsAndEndsAtZeroAndStaysBelowClipping() {
        for (cue in Cue.entries) {
            val samples = CueWave.samples(cue)
            assertEquals(0, samples.first().toInt())
            assertEquals(0, samples.last().toInt())
            assertTrue(samples.maxOf { abs(it.toInt()) } in 22000..29000)
        }
    }

    @Test
    fun cuesHaveDifferentRhythmsAndLossDescendsWhileCompletionRises() {
        val envelopes = Cue.entries.associateWith { cue ->
            CueWave.samples(cue).toList().chunked(CueWave.RATE / 100)
                .map { block -> block.count { it.toInt() != 0 } > 150 }
        }
        assertEquals(5, envelopes.values.toSet().size)
        assertTrue(envelopes.getValue(Cue.TICK).size <= 15)
        assertEquals(2, envelopes.getValue(Cue.ARRIVAL).zipWithNext().count { !it.first && it.second } + 1)
        for (cue in listOf(Cue.COMPLETE, Cue.GPS_LOST)) {
            val samples = CueWave.samples(cue).toList()
            val n = CueWave.RATE / 10
            fun crossings(part: List<Short>) = part.zipWithNext().count { (a, b) -> a <= 0 && b > 0 }
            val change = crossings(samples.takeLast(n)) - crossings(samples.take(n))
            assertTrue(if (cue == Cue.COMPLETE) change > 20 else change < -20)
        }
    }
}
