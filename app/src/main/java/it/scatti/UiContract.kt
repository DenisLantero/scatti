package it.scatti

import it.scatti.core.SessionState
import it.scatti.core.WorkoutConfig
import it.scatti.core.WorkoutRecord

data class AppState(
    val session: SessionState? = null,
    val history: List<WorkoutRecord> = emptyList(),
    val openResultId: Long? = null,
    val audioWarning: String? = null,
    val error: String? = null,
    val initialConfig: WorkoutConfig = WorkoutConfig.presets.first(),
)

interface AppActions {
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
