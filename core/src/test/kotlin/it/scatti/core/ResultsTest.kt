package it.scatti.core

import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class ResultsTest {
    @Test
    fun tenthsRoundAcrossMinuteBoundary() {
        assertEquals("16,4 s", formatTime(16_360))
        assertEquals("59,9 s", formatTime(59_949))
        assertEquals("1:00,0", formatTime(59_950))
        assertEquals("1:05,2", formatTime(65_201))
    }

    @Test
    fun textContainsOnlyResultFieldsInOrder() {
        val track = listOf(GeoPoint(13.123456, 15.987654), GeoPoint(13.123456, 15.987652))
        val rep = SprintResult(1, 16_360, weakGps = false, path = track)
        val record = WorkoutRecord(0, WorkoutConfig(100, 3, 60), listOf(rep, rep.copy(number = 2, weakGps = true)))
        val text = record.exportText(ZoneOffset.UTC)
        assertEquals(
            """
            Scatti · 01/01/1970 00:00
            3 × 100 m · Recupero 60 s
            Serie parziale · 2 di 3
            1. 16,4 s
            2. 16,4 s (GPS debole)
            """.trimIndent(),
            text,
        )
        assertFalse("13.123456" in text)
        assertFalse("15.987654" in text)
    }

    @Test
    fun aSingleSprintHasNoRecovery() {
        val record = WorkoutRecord(0, WorkoutConfig(50, 1, 60), listOf(SprintResult(1, 8900, false, emptyList())))
        assertFalse("Recupero" in record.exportText())
    }

    @Test
    fun configRequiresEnoughTimeForTheCountdown() {
        assertFailsWith<IllegalArgumentException> { WorkoutConfig(100, 10, 9) }
        assertEquals(listOf(10, 10, 5), WorkoutConfig.presets.map { it.repetitions })
        assertEquals(listOf(100, 200, 400), WorkoutConfig.presets.map { it.distanceM })
    }
}
