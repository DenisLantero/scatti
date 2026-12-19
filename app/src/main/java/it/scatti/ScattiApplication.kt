package it.scatti

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import it.scatti.core.SessionState
import it.scatti.core.WorkoutConfig
import it.scatti.core.WorkoutRecord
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
    private val disk = Executors.newSingleThreadExecutor()
    private val mutable = MutableStateFlow(AppState(initialConfig = lastConfig()))
    val state = mutable.asStateFlow()

    init {
        disk.execute {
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

    fun start(config: WorkoutConfig) {
        preferences.edit {
            putInt("metri", config.distanceM)
            putInt("numero", config.repetitions)
            putInt("recupero", config.recoverySec)
        }
        mutable.update { it.copy(initialConfig = config, session = SessionState(config), openResultId = null, error = null) }
    }

    fun publish(session: SessionState?) {
        mutable.update { it.copy(session = session) }
    }

    fun save(record: WorkoutRecord, finished: Boolean) {
        mutable.update { old ->
            old.copy(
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
