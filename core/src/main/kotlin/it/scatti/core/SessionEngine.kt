package it.scatti.core

/**
 * Single-threaded session clock. All times, including the GPS timestamps, use the same
 * elapsed-realtime clock. The start occurs when the engine emits the GO cue.
 */
class SessionEngine(private val config: WorkoutConfig) {
    private var state = SessionState(config)
    private var clockMs = 0L
    private var deadlineMs = 0L
    private var resumedAtMs = 0L
    private val weakCandidates = ArrayDeque<GpsFix>()
    private var goodSinceMs: Long? = null
    private var invalidOrigin = false
    private var stillAtStart = false
    private var track: SprintTrack? = null

    fun tick(nowMs: Long): SessionUpdate = advance(nowMs, null)

    fun onFix(fix: GpsFix, nowMs: Long): SessionUpdate = advance(nowMs, fix)

    fun pause(nowMs: Long): SessionUpdate = suspendSession(nowMs, gps = false)

    fun gpsLost(nowMs: Long): SessionUpdate = suspendSession(nowMs, gps = true)

    fun resume(nowMs: Long): SessionUpdate {
        if (state.phase != Phase.PAUSED) return SessionUpdate(state)
        clockMs = maxOf(clockMs, nowMs)
        // The runner may have moved during a pause. Never reuse the previous start.
        resumedAtMs = clockMs
        state = state.copy(phase = Phase.SEEKING, signal = Signal.SEARCHING, pausedForGps = false)
        return SessionUpdate(state)
    }

    fun finish(nowMs: Long): SessionUpdate {
        clockMs = maxOf(clockMs, nowMs)
        if (state.phase != Phase.FINISHED) {
            discardCurrent()
            state = state.copy(phase = Phase.FINISHED, pausedForGps = false)
        }
        return SessionUpdate(state)
    }

    private fun suspendSession(nowMs: Long, gps: Boolean): SessionUpdate {
        clockMs = maxOf(clockMs, nowMs)
        if (state.phase == Phase.FINISHED || state.phase == Phase.PAUSED) return SessionUpdate(state)
        discardCurrent()
        state = state.copy(
            phase = Phase.PAUSED,
            signal = if (gps) Signal.LOST else Signal.SEARCHING,
            pausedForGps = gps,
        )
        return SessionUpdate(state, if (gps) listOf(Cue.GPS_LOST) else emptyList())
    }

    private fun discardCurrent() {
        weakCandidates.clear()
        goodSinceMs = null
        invalidOrigin = false
        track = null
        state = state.copy(
            secondsLeft = 0, distanceM = 0.0, sprintElapsedMs = 0,
            livePath = emptyList(), lastFix = null,
        )
    }

    private fun advance(nowMs: Long, fix: GpsFix?): SessionUpdate {
        if (state.phase == Phase.FINISHED || state.phase == Phase.PAUSED) return SessionUpdate(state)
        clockMs = maxOf(clockMs, nowMs)

        // Check the gap before accepting a new sample. A delayed callback must not bridge
        // a stretch with no GPS simply because the periodic timer was delayed as well.
        if (state.phase != Phase.SEEKING) {
            val age = state.lastFix?.let { clockMs - it.elapsedMs } ?: 0L
            if (age >= LOST_AFTER_MS) return gpsLost(clockMs)
            if (age > WEAK_AFTER_MS) markWeak()
        }
        val accepted = fix?.takeIf(::accept)

        return when (state.phase) {
            Phase.SEEKING -> {
                if (accepted != null && (state.signal == Signal.GOOD || confirmedWeakStart())) {
                    weakCandidates.clear()
                    deadlineMs = clockMs + COUNTDOWN_MS
                    countdown()
                } else SessionUpdate(state)
            }
            Phase.COUNTDOWN, Phase.RECOVERY -> countdown()
            Phase.SPRINT -> sprint(accepted)
            Phase.PAUSED, Phase.FINISHED -> SessionUpdate(state)
        }
    }

    private fun accept(fix: GpsFix): Boolean {
        val previous = state.lastFix
        if (fix.elapsedMs < resumedAtMs || clockMs - fix.elapsedMs !in 0L..MAX_FIX_AGE_MS ||
            (previous != null && fix.elapsedMs <= previous.elapsedMs)
        ) return false

        val acquiring = state.phase == Phase.SEEKING
        val weak = fix.accuracyM > GOOD_ACCURACY_M
        // In acquisition, a gap restarts confirmation. Compare sample times here,
        // since a consistent delivery delay is not a gap between measurements.
        val recent = previous?.takeUnless { acquiring && fix.elapsedMs - it.elapsedMs > MAX_FIX_AGE_MS }
        if (recent == null) weakCandidates.clear()
        if (!fix.accuracyM.isFinite() || fix.accuracyM <= 0.0 || fix.accuracyM > MAX_ACCURACY_M ||
            fix.point.latitude !in -90.0..90.0 || fix.point.longitude !in -180.0..180.0 ||
            (recent != null && fix.isJumpFrom(recent)) ||
            (acquiring && weak && !fitsCluster(fix))
        ) {
            weakCandidates.clear()
            invalidOrigin = true
            markWeak()
            return false
        }

        invalidOrigin = false
        if (weak) {
            markWeak()
            if (acquiring) weakCandidates.addLast(fix)
        } else if (goodSinceMs == null) {
            goodSinceMs = fix.elapsedMs
        }
        if (state.phase != Phase.SPRINT) stillAtStart = fix.stationary(recent)
        state = state.copy(lastFix = fix, signal = if (weak) Signal.WEAK else Signal.GOOD)
        return true
    }

    // At 1 Hz this takes three consecutive, nearby readings. A burst of callbacks
    // cannot substitute for distinct samples spread over at least two seconds.
    private fun fitsCluster(fix: GpsFix): Boolean {
        while (weakCandidates.isNotEmpty() && clockMs - weakCandidates.first().elapsedMs > WINDOW_MS) {
            weakCandidates.removeFirst()
        }
        return weakCandidates.all { it.point.distanceTo(fix.point) <= CLUSTER_M }
    }

    private fun confirmedWeakStart(): Boolean {
        if (weakCandidates.size < 3) return false
        val first = weakCandidates.first().elapsedMs
        val last = weakCandidates.last().elapsedMs
        return last - first >= CONFIRM_MS &&
            weakCandidates.any { it.elapsedMs - first >= MIN_SEPARATION_MS && last - it.elapsedMs >= MIN_SEPARATION_MS }
    }

    private fun markWeak() {
        goodSinceMs = null
        track?.weakGps = true
        if (state.signal != Signal.WEAK) state = state.copy(signal = Signal.WEAK)
    }

    private fun countdown(): SessionUpdate {
        val remaining = deadlineMs - clockMs
        if (remaining <= 0) {
            val origin = state.lastFix ?: return gpsLost(clockMs)
            if (invalidOrigin || clockMs - origin.elapsedMs > MAX_FIX_AGE_MS) return gpsLost(clockMs)
            // One good reading right at GO does not erase a weak countdown.
            val stableGood = goodSinceMs?.let { origin.elapsedMs - it >= RECOVERED_MS } == true
            val current = SprintTrack(clockMs, origin, !stableGood, stillAtStart)
            track = current
            state = state.copy(phase = Phase.SPRINT, secondsLeft = 0, livePath = current.livePath)
            return SessionUpdate(state, listOf(Cue.GO))
        }

        // Derive the number from a deadline, never from a count of callbacks. Skip missed
        // ticks and suppress a late tick that would collide with the next second or GO.
        val seconds = ((remaining + 999) / 1000).toInt()
        val phase = if (remaining <= COUNTDOWN_MS) Phase.COUNTDOWN else Phase.RECOVERY
        if (state.secondsLeft == seconds && state.phase == phase) return SessionUpdate(state)
        state = state.copy(phase = phase, secondsLeft = seconds)
        val timeToNextTick = remaining - (seconds - 1) * 1000L
        val tick = phase == Phase.COUNTDOWN && timeToNextTick >= MIN_TICK_GAP_MS
        return SessionUpdate(state, if (tick) listOf(Cue.TICK) else emptyList())
    }

    private fun sprint(fix: GpsFix?): SessionUpdate {
        val current = checkNotNull(track)
        val result = fix?.let { current.add(it, config.distanceM, state.currentRep) }
        if (result == null) {
            state = state.copy(
                distanceM = current.distanceM,
                sprintElapsedMs = clockMs - current.startMs,
                livePath = current.livePath,
            )
            return SessionUpdate(state)
        }

        val results = state.results + result
        track = null
        if (results.size == config.repetitions) {
            state = state.copy(
                phase = Phase.FINISHED, results = results, distanceM = config.distanceM.toDouble(),
                sprintElapsedMs = result.elapsedMs, livePath = emptyList(), lastFix = null,
            )
            return SessionUpdate(state, listOf(Cue.COMPLETE))
        }

        // The previous crossing may have occurred between fixes. Rest starts when the
        // runner actually hears the arrival. For a 10 s rest, ARRIVAL is also tick 10.
        deadlineMs = clockMs + config.recoverySec * 1000L
        state = state.copy(
            phase = if (config.recoverySec == 10) Phase.COUNTDOWN else Phase.RECOVERY,
            currentRep = results.size + 1,
            secondsLeft = config.recoverySec,
            distanceM = 0.0,
            sprintElapsedMs = 0L,
            livePath = emptyList(),
            results = results,
        )
        return SessionUpdate(state, listOf(Cue.ARRIVAL))
    }

    private companion object {
        const val COUNTDOWN_MS = 10_000L
        const val MIN_TICK_GAP_MS = 300L

        // Engineering cutoffs for roughly 1 Hz GPS. Consecutive missed samples first
        // flag the result as uncertain. Five seconds without usable data abort the rep.
        const val MAX_FIX_AGE_MS = 2_000L
        const val WEAK_AFTER_MS = 2_500L
        const val LOST_AFTER_MS = 5_000L
        const val GOOD_ACCURACY_M = 8.0
        const val MAX_ACCURACY_M = 20.0
        const val CONFIRM_MS = 2_000L
        const val MIN_SEPARATION_MS = 500L
        const val WINDOW_MS = 3_500L
        const val CLUSTER_M = 12.0
        const val RECOVERED_MS = 1_000L
    }
}
