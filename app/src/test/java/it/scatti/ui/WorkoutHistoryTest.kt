package it.scatti.ui

import it.scatti.core.SprintResult
import it.scatti.core.WorkoutConfig
import it.scatti.core.WorkoutRecord
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WorkoutHistoryTest {
    private val zone = ZoneId.of("Europe/Rome")

    @Test
    fun emptyArchiveHasTheThreePlannedWeeks() {
        val history = workoutHistory(emptyList(), zone)
        assertEquals(listOf(1, 2, 3), history.weeks.map { it.number })
        assertEquals(listOf(100, 200, 400), history.weeks.map { it.distanceM })
        assertTrue(history.weeks.all { it.days.isEmpty() })
        assertTrue(history.custom.isEmpty())
        assertTrue(history.latestFirst.isEmpty())
    }

    @Test
    fun dateDependsOnLocalStartTimeAndRestOrRepsDoNotChangeWeek() {
        val evening = record("2026-01-08T22:59:59Z", 200)
        val morning = record("2026-01-08T23:00:00Z", 200, 3, 80)
        val later = record("2026-01-09T15:00:00Z", 200, 1, 90)
        val anotherDistance = record("2026-01-09T15:20:00Z", 400, 6, 70)
        val input = listOf(later, anotherDistance, morning, evening)
        val history = workoutHistory(input, zone)
        assertEquals(
            listOf(
                TrainingDay(LocalDate.of(2026, 1, 8), listOf(evening)),
                TrainingDay(LocalDate.of(2026, 1, 9), listOf(morning, later)),
            ),
            history.weeks[1].days,
        )
        assertEquals(listOf(anotherDistance), history.weeks[2].days.single().sessions)
        assertTrue(history.weeks.first().days.isEmpty())
        assertTrue(history.custom.isEmpty())
        assertEquals(listOf(anotherDistance, later, morning, evening), history.latestFirst)
        assertEquals(listOf(evening, morning), workoutHistory(input, ZoneId.of("UTC")).weeks[1].days.first().sessions)
    }

    @Test
    fun bothOccurrencesOfTheSameHourBelongToOneDayAcrossClockChange() {
        val first = record("2026-10-25T00:30:00Z", 100)
        val second = record("2026-10-25T01:30:00Z", 100)
        val history = workoutHistory(listOf(second, first), zone)
        assertEquals(listOf(first, second), history.weeks.first().days.single().sessions)
    }

    @Test
    fun keepsExtraDaysAndNonPresetDistancesIncludingMixedDays() {
        val sprints = (1..7).map { record("2026-05-0${it}T10:00:00Z", 100) }
        val a = record("2026-05-03T11:00:00Z", 125)
        val b = record("2026-05-08T17:00:00Z", 700)
        val records = listOf(a, b) + sprints.reversed()
        val history = workoutHistory(records, zone)
        val days = history.weeks.first().days
        assertEquals(sprints, days.flatMap { it.sessions })
        assertEquals(sprints.drop(5), days.drop(DAYS_PER_WEEK).flatMap { it.sessions })
        assertEquals(listOf(b, a), history.custom)
        assertEquals(records.sortedByDescending { it.startedAtMs }, history.latestFirst)
        val afterDeletion = workoutHistory(records - sprints.first(), zone)
        assertEquals(sprints[1], afterDeletion.weeks.first().days.first().sessions.single())
    }

    private fun record(time: String, distance: Int, reps: Int = 10, recovery: Int = 60) =
        WorkoutRecord(
            startedAtMs = Instant.parse(time).toEpochMilli(),
            config = WorkoutConfig(distance, reps, recovery),
            results = listOf(SprintResult(1, 20_000, false, emptyList())),
        )
}
