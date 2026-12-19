package it.scatti.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Use the receiver's speed to reduce the effect of sideways position noise.
 * https://developer.android.com/reference/android/location/Location#getSpeed()
 */
internal class SpeedEstimate {
    private var integratedM = 0.0
    private var offsetM = 0.0
    private var divergenceSec = 0.0
    var inconsistent = false
        private set

    fun estimate(previous: GpsFix, fix: GpsFix, positionM: Double, lastPositionM: Double, lastM: Double): Double {
        val duration = (fix.elapsedMs - previous.elapsedMs) / 1000.0
        val from = previous.trustedSpeed()
        val to = fix.trustedSpeed()
        if (from == null || to == null || duration !in 0.001..2.0) {
            // Preserve earned distance when switching back to position samples.
            integratedM = lastM + (positionM - lastPositionM)
            offsetM = integratedM - positionM
            divergenceSec = 0.0
            return integratedM
        }
        if (from <= 0.6 && to <= 0.6) {
            integratedM = lastM
            offsetM = lastM - positionM
            return lastM
        }
        integratedM += ((from + to) / 2.0) * duration
        val position = positionM + offsetM
        val accuracy = max(previous.accuracyM, fix.accuracyM)
        val allowance = (2 * accuracy + 0.02 * position).coerceIn(6.0, 20.0)
        val error = integratedM - position
        // A single discrepancy can be caused by one jittery sample. A sustained
        // disagreement makes the result uncertain, even with a small reported radius.
        divergenceSec = if (abs(error) > allowance) divergenceSec + duration else 0.0
        if (divergenceSec >= 3.0) inconsistent = true
        // A frozen coordinate with a stale, nonzero speed cannot trigger an arrival.
        if (positionM < 3.0 || positionM <= lastPositionM) return lastM
        val weight = if (requireNotNull(fix.speedAccuracyMps) <= 0.35) 0.75 else 0.5
        val correction = (weight * error).coerceIn(-allowance, min(allowance, positionM * 0.1))
        return max(lastM, position + correction)
    }

    private fun GpsFix.trustedSpeed(): Double? =
        speedMps?.takeIf { it in 0.0..14.0 && speedAccuracyMps != null && speedAccuracyMps in 0.0..0.65 }
}
