package it.scatti

import it.scatti.core.GeoPoint
import it.scatti.core.SessionState
import it.scatti.core.WorkoutConfig
import it.scatti.core.WorkoutRecord

enum class LocationIssue { PERMISSION, DISABLED, UNAVAILABLE }

/** Diagnostics for the current fix. Only fresh satellite fixes enter SessionEngine. */
data class GpsStatus(
    val point: GeoPoint? = null,
    val accuracyM: Double? = null,
    val waitedSec: Int = 0,
    val visibleSatellites: Int? = null,
    val usedSatellites: Int? = null,
    val timedOut: Boolean = false,
    val issue: LocationIssue? = null,
)

/** Approximate or cached position used exclusively to center the map. */
data class AreaHint(val point: GeoPoint, val accuracyM: Double, val ageSec: Int)

data class AppState(
    val session: SessionState? = null,
    val preview: WorkoutConfig? = null,
    val example: Boolean = false,
    val gps: GpsStatus = GpsStatus(),
    val mapEnabled: Boolean = false,
    val bearing: Double? = null,
    val areaHint: AreaHint? = null,
    val history: List<WorkoutRecord> = emptyList(),
    val openResultId: Long? = null,
    val audioWarning: String? = null,
    val error: String? = null,
    val initialConfig: WorkoutConfig = WorkoutConfig.presets.first(),
)

interface AppActions {
    fun openMap(config: WorkoutConfig)
    fun closeMap()
    fun showExample(enabled: Boolean)
    fun showLiveMap(enabled: Boolean)
    fun setBearing(degrees: Double?)
    fun locationSettings()
    fun start(config: WorkoutConfig)
    fun testSound()
    fun pause()
    fun resume()
    fun finishSession()
    fun share(record: WorkoutRecord)
    fun delete(record: WorkoutRecord)
    fun resultShown()
    fun dismissError()
}
