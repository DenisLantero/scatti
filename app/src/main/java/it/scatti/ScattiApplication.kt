package it.scatti

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import it.scatti.core.SessionState
import it.scatti.core.WorkoutConfig
import it.scatti.core.WorkoutRecord
import it.scatti.storage.CardShare
import it.scatti.storage.WorkoutArchive
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class ScattiApplication : Application() {
    lateinit var store: TrainingStore
        private set

    override fun onCreate() {
        super.onCreate()
        store = TrainingStore(this)
    }
}

class TrainingStore(context: Context) {
    private val preferences = context.getSharedPreferences("serie", Context.MODE_PRIVATE)
    private val archive = WorkoutArchive(File(context.noBackupFilesDir, "serie"))
    private val cards = CardShare(context.cacheDir)
    private val disk = Executors.newSingleThreadExecutor()
    private val mutable = MutableStateFlow(AppState(initialConfig = lastConfig()))
    val state = mutable.asStateFlow()

    init {
        disk.execute {
            cards.clean()
            try {
                val history = archive.load()
                mutable.update { old ->
                    val existing = old.history.map { it.startedAtMs }.toSet()
                    old.copy(history = old.history + history.records.filterNot { it.startedAtMs in existing })
                }
                if (history.unreadable > 0) error("Alcune serie salvate non sono leggibili.")
            } catch (_: Exception) {
                error("Impossibile leggere lo storico sul telefono.")
            }
        }
    }

    private fun lastConfig(): WorkoutConfig = try {
        WorkoutConfig(
            preferences.getInt("metri", 100), preferences.getInt("numero", 10),
            preferences.getInt("recupero", 60),
        )
    } catch (_: IllegalArgumentException) {
        WorkoutConfig.presets.first()
    }

    fun openMap(config: WorkoutConfig) = mutable.update { old ->
        if (old.session != null) old else old.copy(
            preview = config, mapEnabled = true, gps = GpsStatus(), bearing = null, areaHint = null,
        )
    }

    fun showExample(enabled: Boolean) = mutable.update { old ->
        if (old.preview == null) old else old.copy(
            example = enabled, gps = GpsStatus(), areaHint = null,
        )
    }

    fun closeMap() = mutable.update { old ->
        if (old.preview == null) old else old.withoutMap()
    }

    fun showLiveMap(enabled: Boolean) = mutable.update { old ->
        if (old.session == null) old else old.copy(
            mapEnabled = enabled, areaHint = old.areaHint.takeIf { enabled },
        )
    }

    fun setBearing(degrees: Double?) = mutable.update { old ->
        if (!old.mapEnabled || degrees?.isFinite() == false) old
        else old.copy(
            bearing = degrees?.let { ((it % 360.0) + 360.0) % 360.0 },
            lastMovementBearing = if (degrees == null) old.gps.movementBearing else old.lastMovementBearing,
        )
    }

    fun followRoads(enabled: Boolean) = mutable.update { it.copy(followRoads = enabled) }

    fun gps(status: GpsStatus) = mutable.update { old ->
        if (old.preview == null && old.session == null) old else old.copy(
            gps = status,
            lastMovementBearing = if (old.mapEnabled && status.issue == null) {
                status.movementBearing ?: old.lastMovementBearing
            } else null,
        )
    }

    fun areaHint(hint: AreaHint?) = mutable.update { old ->
        if (old.mapEnabled) old.copy(areaHint = hint) else old
    }

    private fun AppState.withoutMap() = copy(
        preview = null, example = false, mapEnabled = false, bearing = null, gps = GpsStatus(), areaHint = null,
        followRoads = true, lastMovementBearing = null,
    )

    fun start(config: WorkoutConfig) {
        preferences.edit {
            putInt("metri", config.distanceM)
            putInt("numero", config.repetitions)
            putInt("recupero", config.recoverySec)
        }
        mutable.update { old ->
            old.copy(
                initialConfig = config, session = SessionState(config), openResultId = null, error = null,
                preview = null, example = false, gps = GpsStatus(),
            )
        }
    }

    fun publish(session: SessionState?) {
        mutable.update { if (session == null) it.withoutMap().copy(session = null) else it.withSession(session) }
    }

    fun save(record: WorkoutRecord, finished: Boolean) {
        mutable.update { old ->
            (if (finished) old.withoutMap() else old).copy(
                session = if (finished) null else old.session,
                history = listOf(record) + old.history.filterNot { it.startedAtMs == record.startedAtMs },
                openResultId = if (finished) record.startedAtMs else old.openResultId,
            )
        }
        disk.execute {
            try {
                archive.save(record)
            } catch (_: Exception) {
                error("Salvataggio non riuscito. I tempi sono ancora disponibili qui. Condividili prima di uscire.")
            }
        }
    }

    fun delete(record: WorkoutRecord) {
        disk.execute {
            try {
                archive.delete(record.startedAtMs)
                cards.clean(deletedId = record.startedAtMs)
                mutable.update { old ->
                    old.copy(
                        history = old.history.filterNot { it.startedAtMs == record.startedAtMs },
                        openResultId = old.openResultId?.takeUnless { it == record.startedAtMs },
                    )
                }
            } catch (_: Exception) {
                error("Impossibile eliminare questa serie. Riprova.")
            }
        }
    }

    fun consumeResult() = mutable.update { it.copy(openResultId = null) }
    fun audioWarning(text: String?) = mutable.update { it.copy(audioWarning = text) }
    fun error(text: String?) = mutable.update { it.copy(error = text) }
}
