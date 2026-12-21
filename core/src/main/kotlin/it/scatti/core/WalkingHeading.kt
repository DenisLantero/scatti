package it.scatti.core

import kotlin.math.abs
import kotlin.math.max

/** Estimates the direction of travel from recent positions, independently of phone orientation. */
class WalkingHeading {
    private val samples = ArrayDeque<GpsFix>()
    private var heading: Double? = null
    private var movingAt = 0L
    private var previous: GpsFix? = null

    /** Clockwise from north. Null until there is sustained movement or after a stop. */
    fun add(fix: GpsFix): Double? {
        val prior = previous
        if (prior != null && fix.elapsedMs <= prior.elapsedMs) return heading
        if (fix.elapsedMs < 0 || !fix.point.isValidPosition() || !fix.accuracyM.isFinite() ||
            fix.accuracyM <= 0.0 || fix.accuracyM > 20.0
        ) {
            reset()
            return null
        }
        if (prior != null && fix.elapsedMs - prior.elapsedMs >= GAP_MS) {
            reset()
        } else if (prior != null && fix.isJumpFrom(prior)) {
            reset()
            return null
        }
        if (prior != null && fix.elapsedMs - prior.elapsedMs < 250L) return heading

        val stopped = fix.stationary(previous)
        previous = fix
        if (fix.stationary()) samples.clear()
        while (samples.isNotEmpty() && fix.elapsedMs - samples.first().elapsedMs > WINDOW_MS) {
            samples.removeFirst()
        }
        samples.addLast(fix)
        val estimate = if (stopped) null else direction(fix)
        if (estimate != null) {
            val delta = heading?.let { bearingChange(it, estimate) }
            // Smooth small changes across north. A confirmed turn should take effect immediately.
            heading = if (delta != null && abs(delta) < 60.0) (estimate - 0.6 * delta).wrapDegrees() else estimate
            movingAt = fix.elapsedMs
        } else if (heading != null && fix.elapsedMs - movingAt >= STALL_MS) {
            reset()
            previous = fix
            samples.addLast(fix)
        }
        return heading
    }

    private fun reset() {
        samples.clear()
        previous = null
        heading = null
    }

    private fun direction(end: GpsFix): Double? {
        var walked = 0.0
        var accuracy = end.accuracyM
        val movingSpeed = end.speedMps != null && end.speedMps in 0.6..14.0 &&
            end.speedAccuracyMps != null && end.speedAccuracyMps in 0.0..0.8
        // Search the shortest convincing suffix so a reversal can replace the old
        // direction without waiting for the whole window to expire.
        for (i in samples.lastIndex - 1 downTo 0) {
            val start = samples[i]
            val duration = end.elapsedMs - start.elapsedMs
            walked += start.point.distanceTo(samples[i + 1].point)
            accuracy = max(accuracy, start.accuracyM)
            if (i + 1 == samples.lastIndex || duration < 2_000L) continue
            val displacement = start.point.distanceTo(end.point)
            if (displacement < (accuracy * 1.25).coerceIn(3.5, 10.0) ||
                displacement < duration * 0.00055 || walked > 1.65 * displacement
            ) continue
            // Both ends can still be within one stationary receiver's error circle.
            if (!movingSpeed && displacement < 2 * accuracy && !steadyProgress(i, displacement)) continue
            // A single jump with stationary samples on either side cannot establish movement.
            val middle = samples[(i + samples.lastIndex) / 2].point
            val heading = start.point.headingTo(end.point)
            if (start.point.distanceTo(middle) < 0.2 * displacement ||
                middle.distanceTo(end.point) < 0.2 * displacement ||
                abs(bearingChange(start.point.headingTo(middle), heading)) > 60.0 ||
                abs(bearingChange(middle.headingTo(end.point), heading)) > 60.0
            ) continue
            return heading
        }
        return null
    }

    private fun steadyProgress(i: Int, metres: Double): Boolean {
        val from = samples[i]
        val to = samples.last()
        val duration = to.elapsedMs - from.elapsedMs
        if (duration < 3_000L || samples.lastIndex - i < 3) return false
        val margin = (metres * 0.12).coerceIn(0.5, 1.2)
        for (j in i + 1 until samples.lastIndex) {
            val fraction = (samples[j].elapsedMs - from.elapsedMs).toDouble() / duration
            if (from.point.along(to.point, fraction).distanceTo(samples[j].point) > margin) return false
        }
        return true
    }

    private companion object {
        const val GAP_MS = 5_000L
        const val STALL_MS = 4_000L
        const val WINDOW_MS = 8_000L
    }
}
