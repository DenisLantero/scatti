package it.scatti.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import it.scatti.GpsStatus
import it.scatti.LocationIssue
import it.scatti.core.GeoPoint
import it.scatti.core.GpsFix
import it.scatti.core.WalkingHeading

internal const val ACQUISITION_SECONDS = 45

/** A single owner, either the visible preview or the foreground workout service. */
internal class GpsReceiver(
    private val context: Context,
    private val report: (GpsStatus) -> Unit,
    private val onFix: (GpsFix, Long) -> Unit = { _, _ -> },
    private val onFailure: () -> Unit = {},
) : LocationListener {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var startedMs = 0L
    private var last: GpsFix? = null
    private val movement = WalkingHeading()
    private var bearing: Double? = null
    private var visible: Int? = null
    private var used: Int? = null
    private var registered = false
    private val satellites = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            if (!running) return
            visible = status.satelliteCount
            used = (0 until status.satelliteCount).count { status.usedInFix(it) }
            sendStatus()
        }
    }

    private val clock = object : Runnable {
        override fun run() {
            if (!running) return
            sendStatus()
            handler.postDelayed(this, 1000)
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun start() {
        if (running) return
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return fail(LocationIssue.PERMISSION)
        }
        try {
            if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) return fail(LocationIssue.DISABLED)
            startedMs = SystemClock.elapsedRealtime()
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f, this, handler.looper)
            running = true
        } catch (_: SecurityException) {
            return fail(LocationIssue.PERMISSION)
        } catch (_: IllegalArgumentException) {
            return fail(LocationIssue.UNAVAILABLE)
        }
        // Some devices provide fixes but no satellite diagnostics.
        registered = runCatching { manager.registerGnssStatusCallback(satellites, handler) }.getOrDefault(false)
        clock.run()
    }

    fun close() {
        if (!running) return
        running = false
        handler.removeCallbacks(clock)
        runCatching { manager.removeUpdates(this) }
        if (registered) runCatching { manager.unregisterGnssStatusCallback(satellites) }
        last = null
        visible = null
        used = null
    }

    private fun fail(reason: LocationIssue) {
        close()
        report(GpsStatus(issue = reason))
        onFailure()
    }

    private fun sendStatus() {
        val now = SystemClock.elapsedRealtime()
        val current = last?.takeIf { now - it.elapsedMs in 0L..2500L }
        report(
            GpsStatus(
                point = current?.point, accuracyM = current?.accuracyM,
                waitedSec = ((now - startedMs) / 1000).toInt(),
                visibleSatellites = visible, usedSatellites = used,
                movementBearing = bearing.takeIf { current != null },
            ),
        )
    }

    override fun onLocationChanged(location: Location) {
        if (!running || location.provider != LocationManager.GPS_PROVIDER) return
        val now = SystemClock.elapsedRealtime()
        val sample = location.toGpsFix()
        // The engine must never start on a cached fix predating this request.
        if (sample.elapsedMs < startedMs || now - sample.elapsedMs !in 0L..2000L) return
        if (sample.elapsedMs <= (last?.elapsedMs ?: -1L)) return
        if (sample.point.isUsable() && sample.accuracyM.isFinite() && sample.accuracyM > 0) {
            last = sample
            bearing = movement.add(sample)
            sendStatus()
        }
        onFix(sample, now)
    }

    override fun onProviderDisabled(provider: String) {
        if (running && provider == LocationManager.GPS_PROVIDER) fail(LocationIssue.DISABLED)
    }

    override fun onProviderEnabled(provider: String) = Unit

    @Deprecated("Needed for Android 8 and 9")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
}

internal fun GeoPoint.isUsable() = latitude in -90.0..90.0 && longitude in -180.0..180.0

internal fun Location.toGpsFix() = GpsFix(
    point = GeoPoint(latitude, longitude),
    elapsedMs = elapsedRealtimeNanos / 1_000_000L,
    accuracyM = if (hasAccuracy()) accuracy.toDouble() else Double.POSITIVE_INFINITY,
    speedMps = if (hasSpeed()) speed.toDouble() else null,
    speedAccuracyMps = if (hasSpeedAccuracy()) speedAccuracyMetersPerSecond.toDouble() else null,
)
