package it.scatti.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import it.scatti.AreaHint
import it.scatti.core.GpsFix

/** Recent, approximate data may center the preview. It has no path to the workout clock. */
internal fun chooseArea(fixes: Collection<GpsFix>, nowMs: Long): AreaHint? {
    val fix = fixes.filter {
        it.point.isUsable() && it.accuracyM > 0.0 && it.accuracyM <= 2_000.0 &&
            nowMs - it.elapsedMs in 0L..600_000L
    }.minByOrNull {
        // Prefer a fresh area over a precise location from several minutes ago.
        it.accuracyM + (nowMs - it.elapsedMs) / 1000.0 * 1.5
    } ?: return null
    return AreaHint(fix.point, fix.accuracyM, ((nowMs - fix.elapsedMs) / 1000L).toInt())
}

/** Active only while the user is looking at a map and has not started running. */
internal class MapLocation(
    private val context: Context,
    private val report: (AreaHint?) -> Unit,
) : LocationListener {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private val candidates = mutableMapOf<String, GpsFix>()

    private val updateAge = object : Runnable {
        override fun run() {
            if (!running) return
            report(chooseArea(candidates.values, SystemClock.elapsedRealtime()))
            handler.postDelayed(this, 5000L)
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        running = true
        val providers = buildList {
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
        }
        // Providers may be absent, disabled, or blocked by the current permission.
        for (provider in providers) {
            runCatching {
                if (manager.isProviderEnabled(provider)) {
                    manager.getLastKnownLocation(provider)?.let(::onLocationChanged)
                    if (provider != LocationManager.GPS_PROVIDER) {
                        manager.requestLocationUpdates(provider, 3000L, 0f, this, handler.looper)
                    }
                }
            }
        }
        updateAge.run()
    }

    override fun onLocationChanged(location: Location) {
        update(location.provider ?: return, location.toGpsFix(), SystemClock.elapsedRealtime())
    }

    // Keep the most recent walked position as the hint if reception briefly drops.
    // The preview already receives GPS updates, so no second GPS request is needed.
    fun previewFix(fix: GpsFix, now: Long) = update(LocationManager.GPS_PROVIDER, fix, now)

    private fun update(source: String, fix: GpsFix, now: Long) {
        if (!running) return
        if (fix.elapsedMs <= (candidates[source]?.elapsedMs ?: -1L)) return
        if (chooseArea(listOf(fix), now) == null) return
        candidates[source] = fix
        report(chooseArea(candidates.values, now))
    }

    override fun onProviderDisabled(provider: String) {
        if (!running) return
        candidates.remove(provider)
        report(chooseArea(candidates.values, SystemClock.elapsedRealtime()))
    }

    override fun onProviderEnabled(provider: String) = Unit

    @Deprecated("Needed for Android 8 and 9")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    fun close() {
        running = false
        handler.removeCallbacks(updateAge)
        runCatching { manager.removeUpdates(this) }
        candidates.clear()
        report(null)
    }
}
