package it.scatti.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.*

class WalkingHeadingTest {
    private fun sample(t: Int, east: Number = 0, north: Number = 0, accuracy: Double = 3.0) =
        fix(t * 1_000L, east.toDouble(), north.toDouble(), accuracy)

    private fun assertHeading(value: Double?, expected: Double, tolerance: Double = 0.1) {
        assertNotNull(value)
        assertTrue(value >= 0.0 && value < 360.0)
        assertTrue(abs(bearingChange(value, expected)) < tolerance, "expected $expected, got $value")
    }

    @Test
    fun suggestsEastAfterSeveralStepsThenSwitchesToWestOnReversal() {
        val heading = WalkingHeading()
        assertNull(heading.add(sample(0)))
        assertNull(heading.add(sample(1, 1.5)))
        assertNull(heading.add(sample(2, 3.0)))
        assertHeading(heading.add(sample(3, 4.5)), 90.0)
        assertHeading(heading.add(sample(4, 6.0)), 90.0)
        assertHeading(heading.add(sample(5, 4.5)), 90.0)
        heading.add(sample(6, 3.0))
        assertHeading(heading.add(sample(7, 1.5)), 270.0)
    }

    @Test
    fun repeatedBackAndForthNoiseAndAnIsolatedSpikeDoNotChooseASide() {
        val heading = WalkingHeading()
        for (i in 0..40) {
            val east = if (i % 2 == 0) 2.9 else -2.9
            assertNull(heading.add(sample(i, east, i % 3)))
        }
        for (i in 41..60) assertNull(heading.add(sample(i, if (i == 49) 10 else 0)))
    }

    @Test
    fun scatterInsideTheReportedErrorCircleIsNotEvidenceOfWalking() {
        val heading = WalkingHeading()
        val random = Random(53)
        repeat(180) { i ->
            val angle = random.nextDouble() * 2 * PI
            val r = sqrt(random.nextDouble()) * 3.0
            assertNull(heading.add(sample(i, r * cos(angle), r * sin(angle))))
        }
    }

    @Test
    fun neverDerivesHeadingFromAStoppedReceiverWithPreciseSpeed() {
        val heading = WalkingHeading()
        for (i in 0..20) {
            val drift = sample(i, i * 1.5).copy(speedMps = 0.15, speedAccuracyMps = 0.1)
            assertNull(heading.add(drift))
        }
    }

    @Test
    fun keepsDirectionForABriefStopThenWaitsForMovementAgain() {
        val heading = WalkingHeading()
        for (i in 0..4) heading.add(sample(i, 0, i * 1.5))
        assertHeading(heading.add(sample(5, 0, 6)), 0.0)
        for (i in 6..8) heading.add(sample(i, 0, 6))
        assertNull(heading.add(sample(9, 0, 6)))
        for (i in 10..12) heading.add(sample(i, 0, 6 - (i - 9) * 1.5))
        assertHeading(heading.add(sample(13, 0, 0)), 180.0)
    }

    @Test
    fun gapsBadFixesAndImplausibleJumpsClearTheSuggestion() {
        for (next in listOf(
            sample(9, 20),
            sample(5, 10, accuracy = 35.0),
            sample(5, 100),
            sample(5, 10).copy(point = GeoPoint(Double.NaN, 0.0)),
        )) {
            val heading = WalkingHeading()
            for (i in 0..3) heading.add(sample(i, i * 2))
            assertHeading(heading.add(sample(4, 8)), 90.0)
            assertNull(heading.add(next))
            assertNull(heading.add(sample(10, 21)))
        }
    }

    @Test
    fun ignoresReplayedAndOutOfOrderFixesWithoutChangingTheBearing() {
        val heading = WalkingHeading()
        for (i in 0..4) heading.add(sample(i, i, i))
        assertHeading(heading.add(sample(4, -10)), 45.0)
        assertHeading(heading.add(sample(2, 9)), 45.0)
        assertHeading(heading.add(sample(5, 5, 5)), 45.0)
    }

    @Test
    fun lowAccuracyRequiresMoreDisplacementAndSmoothingHandlesNorth() {
        val heading = WalkingHeading()
        for (i in 0..5) assertNull(heading.add(sample(i, 0, i * 1.5, accuracy = 8.0)))
        for (i in 6..11) {
            val suggestion = heading.add(sample(i, if (i % 2 == 0) 0.4 else -0.4, i * 1.5, accuracy = 8.0))
            if (i >= 7) assertHeading(suggestion, 0.0, 8.0)
        }
    }

    @Test
    fun fastCallbacksNeedRealTimeAndConsistentProgress() {
        val heading = WalkingHeading()
        for (i in 0..19) assertNull(heading.add(fix(i * 100L, i * 0.2)))
        for (i in 20..29) heading.add(fix(i * 100L, i * 0.2))
        assertHeading(heading.add(fix(3_000, east = 6.0)), 90.0)
    }
}
