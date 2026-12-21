package it.scatti.ui

import it.scatti.core.WorkoutConfig
import it.scatti.core.WorkoutRecord
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal const val DAYS_PER_WEEK = 5

internal data class TrainingDay(val date: LocalDate, val sessions: List<WorkoutRecord>)

internal data class TrainingWeek(
    val number: Int,
    val distanceM: Int,
    val days: List<TrainingDay>,
)

internal data class WorkoutHistory(
    val weeks: List<TrainingWeek>,
    val custom: List<WorkoutRecord>,
    val latestFirst: List<WorkoutRecord>,
)

/** Day numbers are derived from the archive so old, partial and edited presets work alike. */
internal fun workoutHistory(records: List<WorkoutRecord>, zone: ZoneId): WorkoutHistory {
    val chronological = records.sortedBy { it.startedAtMs }
    val byDistance = chronological.groupBy { it.config.distanceM }
    val weeks = WorkoutConfig.presets.mapIndexed { index, preset ->
        val days = byDistance[preset.distanceM].orEmpty()
            .groupBy { Instant.ofEpochMilli(it.startedAtMs).atZone(zone).toLocalDate() }
            .map { (date, sessions) -> TrainingDay(date, sessions) }
        TrainingWeek(number = index + 1, distanceM = preset.distanceM, days = days)
    }
    val latestFirst = chronological.asReversed()
    val custom = latestFirst.filter { record -> weeks.none { it.distanceM == record.config.distanceM } }
    return WorkoutHistory(weeks, custom, latestFirst)
}
