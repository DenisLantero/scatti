package it.scatti.service

import it.scatti.core.GeoPoint
import it.scatti.core.GpsFix
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MapLocationTest {
    private val now = 1_000_000L
    private val current = GpsFix(GeoPoint(45.0, 9.0), now, 35.0)

    @Test
    fun cacheDoesNotHideAFresherAreaOrOutliveTenMinutes() {
        val old = GpsFix(GeoPoint(45.1, 9.1), now - 180_000, 3.0)
        assertEquals(current.point, chooseArea(listOf(current, old), now)?.point)
        assertEquals(180, chooseArea(listOf(old), now)?.ageSec)
        assertEquals(600, chooseArea(listOf(old), now + 420_000)?.ageSec)
        assertNull(chooseArea(listOf(old), now + 420_001))
    }

    @Test
    fun invalidFutureAndUnboundedHintsCannotCenterTheMap() {
        val invalid = listOf(
            current.copy(point = GeoPoint(Double.NaN, 0.0)),
            current.copy(point = GeoPoint(45.0, 190.0)),
            current.copy(accuracyM = Double.NaN),
            current.copy(accuracyM = -1.0),
            current.copy(accuracyM = 2000.01),
            current.copy(elapsedMs = now + 1),
        )
        assertNull(chooseArea(invalid, now))
        assertEquals(current.point, chooseArea(invalid + current, now)?.point)
    }
}
