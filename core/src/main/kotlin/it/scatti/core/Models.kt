package it.scatti.core

data class WorkoutConfig(val distanceM: Int, val repetitions: Int, val recoverySec: Int) {
    init {
        require(distanceM in 10..5000)
        require(repetitions in 1..50)
        require(recoverySec in 10..900)
    }

    companion object {
        val presets = listOf(WorkoutConfig(100, 10, 60), WorkoutConfig(200, 10, 60), WorkoutConfig(400, 5, 60))
    }
}

data class GeoPoint(val latitude: Double, val longitude: Double)

data class GpsFix(
    val point: GeoPoint,
    val elapsedMs: Long,
    val accuracyM: Double,
    val speedMps: Double? = null,
    val speedAccuracyMps: Double? = null,
)

data class SprintResult(
    val number: Int,
    val elapsedMs: Long,
    val weakGps: Boolean,
    val path: List<GeoPoint>,
)

data class WorkoutRecord(
    val startedAtMs: Long,
    val config: WorkoutConfig,
    val results: List<SprintResult>,
) {
    val complete: Boolean get() = results.size == config.repetitions
    val reliable: List<SprintResult> get() = results.filterNot { it.weakGps }
}

enum class Phase { SEEKING, COUNTDOWN, SPRINT, RECOVERY, PAUSED, FINISHED }
enum class Cue { TICK, GO, ARRIVAL, COMPLETE, GPS_LOST }
enum class Signal { SEARCHING, GOOD, WEAK, LOST }

data class SessionState(
    val config: WorkoutConfig,
    val phase: Phase = Phase.SEEKING,
    val signal: Signal = Signal.SEARCHING,
    val currentRep: Int = 1,
    val secondsLeft: Int = 0,
    val distanceM: Double = 0.0,
    val sprintElapsedMs: Long = 0L,
    val results: List<SprintResult> = emptyList(),
    val pausedForGps: Boolean = false,
    val livePath: List<GeoPoint> = emptyList(),
    val lastFix: GpsFix? = null,
)

data class SessionUpdate(val state: SessionState, val cues: List<Cue> = emptyList())
