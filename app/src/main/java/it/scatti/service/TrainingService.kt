package it.scatti.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import it.scatti.ScattiApplication
import it.scatti.core.Cue
import it.scatti.core.GeoPoint
import it.scatti.core.GpsFix
import it.scatti.core.Phase
import it.scatti.core.SessionEngine
import it.scatti.core.SessionState
import it.scatti.core.SessionUpdate
import it.scatti.core.WorkoutConfig
import it.scatti.core.WorkoutRecord

class TrainingService : Service(), LocationListener {
    private val store get() = (application as ScattiApplication).store
    private val handler = Handler(Looper.getMainLooper())
    private val locations by lazy { getSystemService(LocationManager::class.java) }
    private val notification by lazy { SessionNotification(this) }
    private val wakeLock by lazy {
        getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Scatti:Serie")
            .apply { setReferenceCounted(false) }
    }

    private var engine: SessionEngine? = null
    private var sound: CueAudio? = null
    private var startedAt = 0L
    private var savedCount = 0
    private var seekingSince = 0L
    private var renewAt = 0L
    private var tracking = false
    private val heartbeat = object : Runnable {
        override fun run() {
            if (!tracking) return
            val now = SystemClock.elapsedRealtime()
            val active = engine ?: return
            if (now >= renewAt) holdCpu(now)
            val waiting = store.state.value.session?.phase == Phase.SEEKING
            if (waiting && now - seekingSince >= 90_000L) {
                handle(active.gpsLost(now))
            } else {
                handle(active.tick(now))
            }
            if (tracking) handler.postDelayed(this, 80)
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val active = engine
        val now = SystemClock.elapsedRealtime()
        if (intent?.action == START && active == null) {
            val config = WorkoutConfig(
                intent.getIntExtra(METERS, 100), intent.getIntExtra(REPS, 10), intent.getIntExtra(REST, 60),
            )
            begin(config)
        } else if (active == null) {
            stopSelf(startId)
        } else {
            when (intent?.action) {
                PAUSE -> handle(active.pause(now))
                RESUME -> if (store.state.value.session?.phase == Phase.PAUSED) {
                    handle(active.resume(now))
                    startTracking()
                }
                FINISH -> handle(active.finish(now))
            }
        }
        // A killed process leaves previously saved repetitions in history. Never auto-start a new sprint.
        return START_NOT_STICKY
    }

    private fun begin(config: WorkoutConfig) {
        try {
            ServiceCompat.startForeground(
                this, SessionNotification.ID, notification.build(SessionState(config)),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
            )
        } catch (_: RuntimeException) {
            store.publish(null)
            store.error("Impossibile avviare la serie. Controlla la posizione precisa e riapri Scatti.")
            stopSelf()
            return
        }
        savedCount = 0
        startedAt = System.currentTimeMillis()
        engine = SessionEngine(config)
        store.start(config)
        sound = CueAudio(applicationContext) {
            store.error("Impossibile riprodurre i bip. Controlla l’uscita audio.")
        }.also { it.prepare() }
        startTracking()
    }

    private fun holdCpu(now: Long) {
        // App timing is required with the display off. Drop the lock immediately when paused.
        wakeLock.acquire(30 * 60_000L)
        renewAt = now + 25 * 60_000L
    }

    @SuppressLint("MissingPermission")
    private fun startTracking() {
        val active = engine ?: return
        if (tracking) return
        seekingSince = SystemClock.elapsedRealtime()
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED ||
            !locations.isProviderEnabled(LocationManager.GPS_PROVIDER)
        ) {
            handle(active.gpsLost(seekingSince))
            return
        }
        try {
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f, this, Looper.getMainLooper())
            tracking = true
            holdCpu(seekingSince)
            handler.post(heartbeat)
        } catch (_: SecurityException) {
            handle(active.gpsLost(seekingSince))
        } catch (_: IllegalArgumentException) {
            handle(active.gpsLost(seekingSince))
        }
    }

    private fun stopTracking() {
        if (!tracking) return
        tracking = false
        handler.removeCallbacks(heartbeat)
        try {
            locations.removeUpdates(this)
        } catch (_: SecurityException) {
            // Access was revoked while the session was active.
        }
        if (wakeLock.isHeld) wakeLock.release()
    }

    override fun onLocationChanged(location: Location) {
        val active = engine ?: return
        if (!tracking || location.provider != LocationManager.GPS_PROVIDER) return
        val fix = GpsFix(
            point = GeoPoint(location.latitude, location.longitude),
            elapsedMs = location.elapsedRealtimeNanos / 1_000_000L,
            accuracyM = if (location.hasAccuracy()) location.accuracy.toDouble() else Double.POSITIVE_INFINITY,
            speedMps = if (location.hasSpeed()) location.speed.toDouble() else null,
            speedAccuracyMps = if (location.hasSpeedAccuracy()) location.speedAccuracyMetersPerSecond.toDouble() else null,
        )
        handle(active.onFix(fix, SystemClock.elapsedRealtime()))
    }

    override fun onProviderDisabled(provider: String) {
        if (tracking && provider == LocationManager.GPS_PROVIDER) {
            engine?.let { handle(it.gpsLost(SystemClock.elapsedRealtime())) }
        }
    }

    override fun onProviderEnabled(provider: String) = Unit

    @Deprecated("Needed for Android 8 and 9")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    private fun handle(update: SessionUpdate) {
        update.cues.forEach { sound?.play(it) }
        val state = update.state
        val done = state.phase == Phase.FINISHED
        if (done || state.phase == Phase.PAUSED) stopTracking()
        if (!done) {
            store.publish(state)
            notification.update(state)
        }
        if (state.results.isNotEmpty() && (state.results.size > savedCount || done)) {
            store.save(WorkoutRecord(startedAt, state.config, state.results), done)
            savedCount = state.results.size
        }
        if (done) {
            if (state.results.isEmpty()) store.publish(null)
            sound?.release(letLastCueFinish = Cue.COMPLETE in update.cues)
            sound = null
            engine = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        stopTracking()
        sound?.release()
        if (engine != null) store.publish(null)
        super.onDestroy()
    }

    companion object {
        const val PAUSE = "it.scatti.PAUSE"
        const val RESUME = "it.scatti.RESUME"
        const val FINISH = "it.scatti.FINISH"
        private const val START = "it.scatti.START"
        private const val METERS = "meters"
        private const val REPS = "repetitions"
        private const val REST = "recovery"

        fun start(context: Context, config: WorkoutConfig) {
            val intent = Intent(context, TrainingService::class.java).setAction(START)
                .putExtra(METERS, config.distanceM)
                .putExtra(REPS, config.repetitions)
                .putExtra(REST, config.recoverySec)
            context.startForegroundService(intent)
        }

        fun send(context: Context, action: String) {
            context.startService(Intent(context, TrainingService::class.java).setAction(action))
        }
    }
}
