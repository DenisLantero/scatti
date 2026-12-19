package it.scatti.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

fun formatTime(elapsedMs: Long): String {
    val tenths = (elapsedMs.coerceAtLeast(0) / 100.0).roundToLong()
    val seconds = tenths / 10
    val decimals = tenths % 10
    if (seconds < 60) return "$seconds,$decimals s"
    val withinMinute = (seconds % 60).toString().padStart(2, '0')
    return "${seconds / 60}:$withinMinute,$decimals"
}

/** Accept only result fields here. The position and underlying GPS samples never enter the export. */
fun WorkoutRecord.exportText(zone: ZoneId = ZoneId.systemDefault()): String = buildString {
    val date = Instant.ofEpochMilli(startedAtMs).atZone(zone)
    append("Scatti · ").append(date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.ITALY)))
    append("\n${config.repetitions} × ${config.distanceM} m")
    if (config.repetitions > 1) append(" · Recupero ${config.recoverySec} s")
    if (!complete) append("\nSerie parziale · ${results.size} di ${config.repetitions}")
    for (result in results) {
        append("\n${result.number}. ${formatTime(result.elapsedMs)}")
        if (result.weakGps) append(" (GPS debole)")
    }
}
