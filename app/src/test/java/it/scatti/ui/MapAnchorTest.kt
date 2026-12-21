package it.scatti.ui

import it.scatti.AppState
import it.scatti.AreaHint
import it.scatti.GpsStatus
import it.scatti.LocationIssue
import it.scatti.core.GeoPoint
import it.scatti.core.GpsFix
import it.scatti.core.Phase
import it.scatti.core.SessionState
import it.scatti.core.WorkoutConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapAnchorTest {
    private val point = GeoPoint(45.0, 9.0)
    private val walked = GeoPoint(45.0001, 9.0)
    private val config = WorkoutConfig.presets.first()
    private val hint = AreaHint(point, 5.0, 4)

    @Test
    fun aBriefDropoutKeepsTheHintLabelledAndDoesNotInventAGpsFix() {
        val state = AppState(preview = config, areaHint = hint)
        val frame = state.mapAnchor()
        assertTrue(frame.canFollowRoad)
        assertNotNull(frame.label)
        assertNull(state.gps.point)
        assertNull(state.session)
        assertFalse(state.copy(areaHint = hint.copy(ageSec = 10)).mapAnchor().canFollowRoad)
        assertFalse(state.copy(areaHint = hint.copy(accuracyM = 40.0)).mapAnchor().canFollowRoad)
        assertFalse(state.copy(gps = GpsStatus(issue = LocationIssue.DISABLED)).mapAnchor().canFollowRoad)
        assertFalse(state.copy(areaHint = null).mapAnchor().canFollowRoad)
    }

    @Test
    fun reversingAfterAnArrivalCanOverrideThePriorSprintButNotANewManualChoice() {
        val first = SessionState(config, phase = Phase.SPRINT)
        val session = AppState(session = first, bearing = 90.0, lastMovementBearing = 97.0, mapEnabled = true)
        for (phase in listOf(Phase.RECOVERY, Phase.COUNTDOWN)) {
            val second = first.copy(phase = phase, currentRep = 2)
            val automatic = session.withSession(second)
            assertNull(automatic.bearing)
            assertEquals(97.0, automatic.lastMovementBearing)
            assertEquals(270.0, automatic.copy(bearing = 270.0).withSession(second).bearing)
            assertEquals(90.0, session.copy(followRoads = false).withSession(second).bearing)
        }
    }

    @Test
    fun previewRecoveryAndCountdownUseTheLatestWalkedPositionAndSprintKeepsItsOrigin() {
        val preview = AppState(preview = config, areaHint = hint, gps = GpsStatus(point = walked, accuracyM = 6.0))
        assertEquals(walked, preview.mapAnchor().point)
        val waiting = SessionState(config, lastFix = GpsFix(walked, 1000, 4.0))
        for (phase in listOf(Phase.RECOVERY, Phase.COUNTDOWN)) {
            val state = AppState(session = waiting.copy(phase = phase), areaHint = hint)
            assertEquals(walked, state.mapAnchor().point)
        }
        val run = waiting.copy(phase = Phase.SPRINT, livePath = listOf(point, walked))
        assertEquals(point, AppState(session = run).mapAnchor().point)
    }
}
