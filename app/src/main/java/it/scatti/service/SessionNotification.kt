package it.scatti.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import it.scatti.GpsStatus
import it.scatti.MainActivity
import it.scatti.R
import it.scatti.core.Phase
import it.scatti.core.SessionState

internal class SessionNotification(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val actions = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    init {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Serie in corso", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Pausa e ripresa degli scatti dalla schermata di blocco"
                setShowBadge(false)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(null, null)
            },
        )
    }

    private var lastText = ""

    fun build(state: SessionState, gps: GpsStatus = GpsStatus()): Notification {
        val paused = state.phase == Phase.PAUSED
        val open = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), actions,
        )
        val action = if (paused) TrainingService.RESUME else TrainingService.PAUSE
        val control = PendingIntent.getService(
            context, 2, Intent(context, TrainingService::class.java).setAction(action), actions,
        )
        lastText = label(state, gps)
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Scatto ${state.currentRep} di ${state.config.repetitions} · ${state.config.distanceM} m")
            .setContentText(lastText)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(open)
            .addAction(0, if (paused) "Riprendi" else "Pausa", control)
            .build()
    }

    private fun label(state: SessionState, gps: GpsStatus): String = when (state.phase) {
        Phase.SEEKING -> "In attesa del GPS · ${gps.waitedSec} s"
        Phase.COUNTDOWN -> "Via tra ${state.secondsLeft} s"
        Phase.SPRINT -> "In corsa · ${state.sprintElapsedMs / 1000} s"
        Phase.RECOVERY -> "Recupero · ${state.secondsLeft} s"
        Phase.PAUSED -> when {
            gps.timedOut -> "GPS non acquisito · Riprova all’aperto"
            state.pausedForGps -> "GPS perso · Scatto da ripetere"
            else -> "Serie in pausa"
        }
        Phase.FINISHED -> "Serie terminata"
    }

    fun update(state: SessionState, gps: GpsStatus) {
        if (label(state, gps) != lastText && manager.areNotificationsEnabled()) manager.notify(ID, build(state, gps))
    }

    companion object {
        const val ID = 101
        const val CHANNEL_ID = "allenamento"
    }
}
