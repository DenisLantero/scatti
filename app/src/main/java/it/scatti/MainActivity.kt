package it.scatti

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.LocationManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import it.scatti.core.Phase
import it.scatti.core.WorkoutConfig
import it.scatti.core.WorkoutRecord
import it.scatti.core.exportText
import it.scatti.service.CueAudio
import it.scatti.service.GpsReceiver
import it.scatti.service.MapLocation
import it.scatti.service.SessionNotification
import it.scatti.service.TrainingService
import it.scatti.service.audioWarning
import it.scatti.storage.CardShare
import it.scatti.ui.ScattiApp
import it.scatti.ui.ScattiColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity(), AppActions {
    private val store get() = (application as ScattiApplication).store
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private var preview: CueAudio? = null
    private var imageJob by mutableStateOf<Job?>(null)
    private var pending: WorkoutConfig? = null
    private var dialog by mutableStateOf<StartDialog?>(null)
    private var quietMessage by mutableStateOf("")
    private var acceptedNotificationsWarning = false
    private val deviceListener = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refreshAudio()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refreshAudio()
    }

    private var previewPermissionRevision by mutableIntStateOf(0)
    private val mapPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        previewPermissionRevision++
    }
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        preflight()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getIntArray("pending")?.let { pending = WorkoutConfig(it[0], it[1], it[2]) }
        savedInstanceState?.getString("dialog")?.let { dialog = StartDialog.valueOf(it) }
        quietMessage = savedInstanceState?.getString("warning").orEmpty()
        enableEdgeToEdge(
            SystemBarStyle.light(Color.TRANSPARENT, Color.LTGRAY),
            SystemBarStyle.light(Color.TRANSPARENT, Color.LTGRAY),
        )
        volumeControlStream = AudioManager.STREAM_MUSIC
        setContent {
            val state by store.state.collectAsStateWithLifecycle()
            val preview = state.preview != null
            if (state.mapEnabled && !state.example && (preview || state.session?.phase == Phase.SEEKING)) {
                LifecycleResumeEffect(previewPermissionRevision, preview) {
                    val hints = MapLocation(this@MainActivity, store::areaHint)
                    hints.start()
                    val receiver = if (preview) {
                        GpsReceiver(
                            this@MainActivity,
                            report = { status -> if (store.state.value.preview != null) store.gps(status) },
                            onFix = hints::previewFix,
                        ).also { it.start() }
                    } else null
                    onPauseOrDispose {
                        receiver?.close()
                        hints.close()
                    }
                }
            }
            ScattiApp(state.copy(sharingImage = imageJob != null), this)
            dialog?.let { notice ->
                MaterialTheme(colorScheme = ScattiColors) { PreflightDialog(notice) }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        pending?.let { outState.putIntArray("pending", intArrayOf(it.distanceM, it.repetitions, it.recoverySec)) }
        outState.putString("dialog", dialog?.name)
        outState.putString("warning", quietMessage)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        audio.registerAudioDeviceCallback(deviceListener, null)
    }

    override fun onResume() {
        super.onResume()
        refreshAudio()
    }

    override fun onStop() {
        cancelShareImage()
        audio.unregisterAudioDeviceCallback(deviceListener)
        stopPreview()
        super.onStop()
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val handled = super.onKeyUp(keyCode, event)
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
        ) refreshAudio()
        return handled
    }

    private fun refreshAudio() {
        store.audioWarning(audioWarning(this))
    }

    override fun testSound() {
        stopPreview()
        refreshAudio()
        preview = CueAudio(applicationContext) {
            store.error("Impossibile riprodurre i bip. Controlla l’uscita audio.")
        }.also { it.preview() }
    }

    private fun stopPreview() {
        preview?.release()
        preview = null
    }

    private fun granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    override fun openMap(config: WorkoutConfig) {
        if (store.state.value.session != null) return
        store.openMap(config)
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            mapPermissions.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
        }
    }

    override fun closeMap() = store.closeMap()
    override fun showExample(enabled: Boolean) = store.showExample(enabled)
    override fun setBearing(degrees: Double?) = store.setBearing(degrees)
    override fun followRoads(enabled: Boolean) = store.followRoads(enabled)
    override fun showLiveMap(enabled: Boolean) = store.showLiveMap(enabled)

    override fun locationSettings() {
        openSettings(if (granted(Manifest.permission.ACCESS_FINE_LOCATION)) StartDialog.GPS else StartDialog.PERMISSION)
    }

    override fun start(config: WorkoutConfig) {
        if (store.state.value.session != null) return
        stopPreview()
        pending = config
        acceptedNotificationsWarning = false
        val missing = buildList {
            if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (missing.isEmpty()) preflight() else permissions.launch(missing.toTypedArray())
    }

    private fun preflight(skipAudio: Boolean = false) {
        val config = pending ?: return
        val notifications = getSystemService(NotificationManager::class.java)
        val blocked = !notifications.areNotificationsEnabled() ||
            notifications.getNotificationChannel(SessionNotification.CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE
        refreshAudio()
        val warning = store.state.value.audioWarning
        dialog = when {
            !granted(Manifest.permission.ACCESS_FINE_LOCATION) -> StartDialog.PERMISSION
            !getSystemService(LocationManager::class.java).isProviderEnabled(LocationManager.GPS_PROVIDER) -> StartDialog.GPS
            blocked && !acceptedNotificationsWarning -> StartDialog.NOTIFICATIONS
            warning != null && !skipAudio -> {
                quietMessage = warning
                StartDialog.AUDIO
            }
            else -> null
        }
        if (dialog == null && store.state.value.session == null) {
            pending = null
            stopPreview()
            try {
                TrainingService.start(this, config)
            } catch (_: IllegalStateException) {
                store.error("Riapri Scatti e avvia la serie con lo schermo acceso.")
            } catch (_: SecurityException) {
                store.error("Per avviare la serie serve la posizione precisa.")
            }
        }
    }

    private fun dismiss() {
        pending = null
        dialog = null
    }

    @Composable
    private fun PreflightDialog(reason: StartDialog) {
        val title = when (reason) {
            StartDialog.PERMISSION -> "Attiva la posizione precisa"
            StartDialog.GPS -> "Attiva il GPS"
            StartDialog.NOTIFICATIONS -> "Notifiche disattivate"
            StartDialog.AUDIO -> "Controlla i bip"
        }
        val message = when (reason) {
            StartDialog.PERMISSION -> "Scatti usa il GPS durante la serie, anche a schermo spento. Nelle autorizzazioni scegli Posizione e attiva la posizione precisa durante l’uso."
            StartDialog.GPS -> "Per misurare la distanza all’aperto serve la posizione del telefono."
            StartDialog.NOTIFICATIONS -> "Con le notifiche disattivate puoi mettere in pausa solo dall’app. Attivale per trovare i comandi anche nella schermata di blocco."
            StartDialog.AUDIO -> quietMessage
        }
        AlertDialog(
            onDismissRequest = ::dismiss,
            title = { Text(title) },
            text = { Text(message, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = {
                    if (reason == StartDialog.AUDIO) {
                        preflight(skipAudio = true)
                    } else {
                        dismiss()
                        openSettings(reason)
                    }
                }) { Text(if (reason == StartDialog.AUDIO) "Avvia comunque" else "Impostazioni") }
            },
            dismissButton = {
                when (reason) {
                    StartDialog.NOTIFICATIONS -> TextButton(onClick = {
                        acceptedNotificationsWarning = true
                        preflight()
                    }) { Text("Continua senza") }
                    StartDialog.AUDIO -> TextButton(onClick = {
                        dismiss()
                        testSound()
                    }) { Text("Prova bip") }
                    else -> TextButton(onClick = ::dismiss) { Text("Annulla") }
                }
            },
        )
    }

    private fun openSettings(reason: StartDialog) {
        val intent = when (reason) {
            StartDialog.GPS -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            StartDialog.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            store.error("Apri le impostazioni del telefono e cerca Scatti.")
        }
    }

    override fun pause() = TrainingService.send(this, TrainingService.PAUSE)
    override fun resume() = TrainingService.send(this, TrainingService.RESUME)
    override fun finishSession() = TrainingService.send(this, TrainingService.FINISH)

    override fun share(record: WorkoutRecord) {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, record.exportText())
        startActivity(Intent.createChooser(intent, "Condividi tempi"))
    }

    override fun shareImage(record: WorkoutRecord) {
        if (imageJob != null) return
        val task = lifecycleScope.launch {
            try {
                val intent = CardShare(cacheDir).prepare(applicationContext, record)
                startActivity(Intent.createChooser(intent, "Condividi immagine"))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                store.error("Impossibile creare o condividere l’immagine. Riprova o condividi i tempi come testo.")
            }
        }
        imageJob = task
        task.invokeOnCompletion { runOnUiThread { if (imageJob === task) imageJob = null } }
    }

    override fun cancelShareImage() {
        imageJob?.cancel()
    }

    override fun delete(record: WorkoutRecord) = store.delete(record)
    override fun resultShown() = store.consumeResult()
    override fun dismissError() = store.error(null)

    private enum class StartDialog { PERMISSION, GPS, NOTIFICATIONS, AUDIO }
}
