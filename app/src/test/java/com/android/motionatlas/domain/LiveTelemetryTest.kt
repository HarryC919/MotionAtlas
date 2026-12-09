package com.android.motionatlas.domain

import java.util.concurrent.TimeUnit.MILLISECONDS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTelemetryTest {
    @Test
    fun longitudinalAccelerationComputesSignedRateAndRejectsInvalidIntervals() {
        val accel = computeLongitudinalAcceleration(
            previousSpeedMetersPerSecond = 10.0,
            previousElapsedNanos = 0L,
            currentSpeedMetersPerSecond = 12.5,
            currentElapsedNanos = MILLISECONDS.toNanos(1_000),
        )
        assertEquals(2.5, requireNotNull(accel), 1e-6)

        val decel = computeLongitudinalAcceleration(
            previousSpeedMetersPerSecond = 20.0,
            previousElapsedNanos = MILLISECONDS.toNanos(1_000),
            currentSpeedMetersPerSecond = 16.0,
            currentElapsedNanos = MILLISECONDS.toNanos(3_000),
        )
        assertEquals(-2.0, requireNotNull(decel), 1e-6)

        // Too short (< 500 ms), gap (>= 5 s), missing speed, or implausible spike (> 50 m/s^2)
        assertNull(computeLongitudinalAcceleration(10.0, 0L, 11.0, MILLISECONDS.toNanos(499)))
        assertNull(computeLongitudinalAcceleration(10.0, 0L, 15.0, FIX_GAP_NANOS))
        assertNull(computeLongitudinalAcceleration(null, 0L, 15.0, MILLISECONDS.toNanos(1_000)))
        assertNull(computeLongitudinalAcceleration(0.0, 0L, 60.0, MILLISECONDS.toNanos(1_000)))
    }

    @Test
    fun accumulatorTracksAccelerationWithinASegmentAndClearsAcrossBreaks() {
        var nowMillis = 0L
        val accumulator = JourneyAccumulator(TransportMode.RAIL) { MILLISECONDS.toNanos(nowMillis) }
        fun fix(ms: Long, lon: Double, speed: Double?) = LocationSample(
            utcTimeMillis = ms,
            elapsedRealtimeNanos = MILLISECONDS.toNanos(ms),
            latitudeDegrees = 31.3,
            longitudeDegrees = lon,
            horizontalAccuracyMeters = 4.0,
            speedMetersPerSecond = speed,
        )

        accumulator.record(fix(0, 120.9, 10.0))
        assertNull(accumulator.latestAccelerationMetersPerSecondSquared)

        nowMillis = 1_000
        accumulator.record(fix(1_000, 120.9001, 13.0))
        assertEquals(3.0, requireNotNull(accumulator.latestAccelerationMetersPerSecondSquared), 1e-6)

        accumulator.pause()
        assertNull(accumulator.latestAccelerationMetersPerSecondSquared)

        nowMillis = 2_000
        accumulator.resume()
        nowMillis = 3_000
        accumulator.record(fix(3_000, 120.9002, 15.0))
        assertNull(accumulator.latestAccelerationMetersPerSecondSquared)

        nowMillis = 4_000
        accumulator.record(fix(4_000, 120.9003, 14.0))
        assertEquals(-1.0, requireNotNull(accumulator.latestAccelerationMetersPerSecondSquared), 1e-6)
    }

    @Test
    fun liveTrailBufferStaysBoundedAndPreservesSegmentBoundariesAndLatestPoint() {
        val buffer = LiveTrailBuffer(maxPoints = 16)
        for (index in 0 until 25) {
            buffer.add(TrailPoint(segmentOrdinal = 1, latitudeDegrees = 31.0 + index * 0.001, longitudeDegrees = 120.0))
        }
        for (index in 0 until 25) {
            buffer.add(TrailPoint(segmentOrdinal = 2, latitudeDegrees = 31.1 + index * 0.001, longitudeDegrees = 120.5))
        }

        val trail = buffer.snapshot()
        assertTrue("Expected bounded size <= 16, was ${trail.size}", trail.size <= 16)
        assertEquals(TrailPoint(1, 31.0, 120.0), trail.first())
        assertEquals(TrailPoint(2, 31.1 + 24 * 0.001, 120.5), trail.last())
        assertTrue("Segment 1 must be represented", trail.any { it.segmentOrdinal == 1 })
        assertTrue("Segment 2 must be represented", trail.any { it.segmentOrdinal == 2 })
        // Segment 1 end and segment 2 start stay intact.
        val lastSeg1 = trail.last { it.segmentOrdinal == 1 }
        val firstSeg2 = trail.first { it.segmentOrdinal == 2 }
        assertEquals(31.0 + 24 * 0.001, lastSeg1.latitudeDegrees, 1e-9)
        assertEquals(31.1, firstSeg2.latitudeDegrees, 1e-9)
    }
}
