package it.scatti.core

import kotlin.math.*

/** A single attempt. A discarded attempt never contributes coordinates or elapsed time. */
internal class SprintTrack(
    val startMs: Long,
    origin: GpsFix,
    var weakGps: Boolean,
    private var stillAtStart: Boolean,
) {
    private var previous = origin
    private var beforePrevious: GeoPoint? = null
    private var approachStart: GeoPoint? = null
    private var anchor = origin
    private var precedingAnchor: GeoPoint? = null
    private var anchorDistanceM = 0.0
    private var moving = false
    private val speed = SpeedEstimate()
    private var positionM = 0.0
    // Replace the snapshot only on a real position change. Older UI states keep
    // their original trace, and the clock can reuse the same list between fixes.
    var livePath: List<GeoPoint> = listOf(origin.point)
        private set
    var distanceM = 0.0
        private set

    fun add(fix: GpsFix, targetM: Int, number: Int): SprintResult? {
        // A sample recorded before the cue can arrive after it. Use it only to refine
        // the start. Interpolate a moving start so the recovery stays outside the track.
        if (fix.elapsedMs <= startMs) {
            stillAtStart = fix.stationary(previous)
            previous = fix
            anchor = fix
            livePath = listOf(fix.point)
            return null
        }
        if (previous.elapsedMs < startMs) {
            val weight = (startMs - previous.elapsedMs).toDouble() / (fix.elapsedMs - previous.elapsedMs)
            val point = if (stillAtStart) previous.point else previous.point.interpolate(fix.point, weight)
            previous = previous.copy(point = point, elapsedMs = startMs)
            anchor = previous
            if (point != livePath.first()) livePath = listOf(point)
        }

        val previousPosition = positionM
        positionM = measure(fix)
        val nextDistance = speed.estimate(previous, fix, positionM, previousPosition, distanceM)
        if (speed.inconsistent) weakGps = true
        if (nextDistance + 1e-5 >= targetM) {
            val weight = ((targetM - distanceM) / (nextDistance - distanceM)).coerceIn(0.0, 1.0)
            val crossing = previous.elapsedMs + ((fix.elapsedMs - previous.elapsedMs) * weight).roundToLong()
            val end = previous.point.interpolate(fix.point, weight)
            return SprintResult(number, crossing - startMs, weakGps, livePath + end)
        }
        if (nextDistance > distanceM && livePath.last().distanceTo(fix.point) >= 1.0) livePath += fix.point
        distanceM = nextDistance
        approachStart = beforePrevious
        beforePrevious = previous.point
        previous = fix
        return null
    }

    private fun measure(fix: GpsFix): Double {
        // A measured zero with a tight speed uncertainty is more useful than two
        // slightly different positions. A missing speed (or missing uncertainty) is fine.
        if (previous.stationary() && fix.stationary()) {
            moving = false
            precedingAnchor = null
            anchor = fix
            anchorDistanceM = positionM
            return positionM
        }

        // Measure chords from a stable point instead of accumulating GPS jitter. On a
        // straight, a fix coming back towards the anchor does not add another step.
        // Commit a new chord every ~16 m or at a pronounced change of direction.
        val noise = maxOf(anchor.accuracyM, previous.accuracyM, fix.accuracyM, 2.0)
        val prior = anchor.point.distanceTo(previous.point)
        val step = previous.point.distanceTo(fix.point)
        var chord = anchor.point.distanceTo(fix.point)
        // A recent anchor can be too close to the turn to establish a heading.
        // Look back one chord, but require a coherent approach over several samples.
        val minApproach = max(8.0, noise * 4)
        val start = if (prior >= minApproach) anchor.point else precedingAnchor
        if (start != null && step >= noise && isTurn(start, fix.point, step, noise, minApproach)) {
            precedingAnchor = null
            anchor = previous
            anchorDistanceM = positionM
            chord = step
        }
        // After movement is established, a new anchor must not delay the finish until
        // the runner has moved another full error radius past it.
        if (chord >= min(noise, 8.0)) moving = true
        val next = if (moving) max(positionM, anchorDistanceM + chord) else positionM
        // Require an approach before committing a long chord. Otherwise an isolated
        // outlier can become a new anchor and its return can double the distance.
        if (chord >= max(16.0, 4.5 * noise) && prior >= 0.4 * chord &&
            prior + step <= chord + noise
        ) {
            precedingAnchor = anchor.point
            anchor = fix
            anchorDistanceM = next
        }
        return next
    }

    // A turn requires an approach along the old leg. A single spurious position
    // followed by a return to the original location cannot establish that approach.
    private fun isTurn(start: GeoPoint, end: GeoPoint, step: Double, noise: Double, minApproach: Double): Boolean {
        val prior = start.distanceTo(previous.point)
        if (prior < minApproach) return false
        val chord = start.distanceTo(end)
        if (chord * chord >= prior * prior + step * step + prior * step) return false // turn ≤ 60°
        val support = beforePrevious ?: return false
        val before = start.distanceTo(support)
        val lastStep = support.distanceTo(previous.point)
        val earlier = approachStart ?: return false
        val approach = earlier.distanceTo(support)
        val direct = earlier.distanceTo(previous.point)
        return before >= prior * 0.3 && lastStep <= prior * 0.75 &&
            before + lastStep <= prior + noise * 0.25 &&
            approach + lastStep <= direct + noise * 0.2 &&
            start.distanceTo(earlier) < before
    }
}

internal fun GpsFix.stationary(prior: GpsFix? = null): Boolean {
    if (speedMps != null && speedAccuracyMps != null && speedAccuracyMps in 0.0..0.8) {
        return speedMps in 0.0..0.6
    }
    // At the start only, infer a standing start from consecutive quiet fixes if
    // Android supplies no useful speed. Preserve the whole first running stride.
    if (prior == null) return false
    val intervalMs = elapsedMs - prior.elapsedMs
    return intervalMs in 300L..2_500L && point.distanceTo(prior.point) <= 0.6 * intervalMs / 1_000.0
}

internal fun GpsFix.isJumpFrom(previous: GpsFix): Boolean {
    // Allow a 14 m/s sprinter plus a bounded allowance for position uncertainty.
    val seconds = (elapsedMs - previous.elapsedMs) / 1000.0
    val allowance = ((previous.accuracyM + accuracyM) / 2.0).coerceIn(2.0, 7.0)
    return previous.point.distanceTo(point) > 14.0 * seconds + allowance
}

internal fun GeoPoint.distanceTo(other: GeoPoint): Double {
    val lat1 = Math.toRadians(latitude)
    val lat2 = Math.toRadians(other.latitude)
    val halfLon = Math.toRadians(other.longitude - longitude) / 2
    val h = sin((lat2 - lat1) / 2).pow(2) + cos(lat1) * cos(lat2) * sin(halfLon).pow(2)
    return 2 * 6_371_008.8 * asin(sqrt(h.coerceIn(0.0, 1.0)))
}

private fun GeoPoint.interpolate(to: GeoPoint, weight: Double): GeoPoint {
    val delta = (to.longitude - longitude + 540.0) % 360.0 - 180.0
    return GeoPoint(
        latitude + (to.latitude - latitude) * weight,
        (longitude + delta * weight + 540.0) % 360.0 - 180.0,
    )
}
