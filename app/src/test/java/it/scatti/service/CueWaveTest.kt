package it.scatti.service

import it.scatti.core.Cue
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CueWaveTest {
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
