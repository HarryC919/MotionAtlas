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

    @Test
    fun previewTrackerDerivesAndHoldsCoarseRailSpeedWhileSuppressingStationaryJitter() {
        val tracker = LivePreviewTracker(TransportMode.RAIL)
        val stepDegrees = 166.6667 / 111_195.0

        fun netFix(ms: Long, lon: Double, accuracy: Double = 400.0) = LocationSample(
            utcTimeMillis = ms,
            elapsedRealtimeNanos = MILLISECONDS.toNanos(ms),
            latitudeDegrees = 0.0,
            longitudeDegrees = lon,
            horizontalAccuracyMeters = accuracy,
            sourceKind = LocationSourceKind.NETWORK,
        )

        // Stationary jitter within 400 m yields no fake speed.
        val jitterTracker = LivePreviewTracker(TransportMode.RAIL)
        val j0 = jitterTracker.onSample(netFix(0, 0.0))
        val j1 = jitterTracker.onSample(netFix(2_000, 100.0 / 111_195.0))
        val j2 = jitterTracker.onSample(netFix(4_000, -100.0 / 111_195.0))
        assertTrue(j0.accepted && j1.accepted && j2.accepted)
        assertNull(j1.directSpeed)
        assertNull(j2.directSpeed)
        assertNull(j2.latestSpeed)

        // Steady 300 km/h motion crosses the 400 m anchor and derives ~83.3 m/s, then holds smoothly.
        val s0 = tracker.onSample(netFix(0, 0.0))
        val s1 = tracker.onSample(netFix(2_000, stepDegrees))
        assertTrue(s0.accepted && s1.accepted)
        assertNull(s1.directSpeed)
        tracker.onSample(netFix(4_000, 2 * stepDegrees))
        val crossing = tracker.onSample(netFix(6_000, 3 * stepDegrees))
        assertEquals(SpeedSource.DERIVED, crossing.directSpeed?.source)
        assertEquals(83.3, requireNotNull(crossing.directSpeed?.metersPerSecond), 0.5)

        val intermediate = tracker.onSample(netFix(8_000, 4 * stepDegrees))
        assertNull(intermediate.directSpeed)
        val resolved = resolveLiveTrackSpeed(
            fix = intermediate.fix,
            mode = TransportMode.RAIL,
            accepted = intermediate.accepted,
            directSpeed = intermediate.directSpeed,
            heldSpeed = intermediate.latestSpeed,
            heldSpeedElapsedRealtimeNanos = intermediate.latestSpeedElapsedRealtimeNanos,
            heldSpeedValidUntilElapsedRealtimeNanos = intermediate.latestSpeedValidUntilElapsedRealtimeNanos,
            nowElapsedRealtimeNanos = MILLISECONDS.toNanos(8_000),
        )
        assertEquals(83.3, requireNotNull(resolved?.metersPerSecond), 0.5)
    }

    @Test
    fun previewTrackerDoesNotResurrectExpiredStrongGnssSpeedOrDiluteAfterDwell() {
        val tracker = LivePreviewTracker(TransportMode.RAIL)

        // Bug 1 in preview: 0 s strong GNSS (80 m/s) -> 6 s strong GNSS (null) -> 7 s & 14 s weak GNSS (null).
        val t0 = tracker.onSample(
            LocationSample(0, 0L, 0.0, 0.0, horizontalAccuracyMeters = 5.0, speedMetersPerSecond = 80.0),
        )
        assertEquals(80.0, requireNotNull(t0.directSpeed?.metersPerSecond), 0.0)
        for (sec in listOf(2_000L, 4_000L, 6_000L)) {
            val strongNull = tracker.onSample(
                LocationSample(sec, MILLISECONDS.toNanos(sec), 0.0, 0.0, horizontalAccuracyMeters = 5.0, speedMetersPerSecond = null),
            )
            assertNull(
                resolveLiveTrackSpeed(
                    fix = strongNull.fix,
                    mode = TransportMode.RAIL,
                    accepted = strongNull.accepted,
                    directSpeed = strongNull.directSpeed,
                    heldSpeed = strongNull.latestSpeed,
                    heldSpeedElapsedRealtimeNanos = strongNull.latestSpeedElapsedRealtimeNanos,
                    heldSpeedValidUntilElapsedRealtimeNanos = strongNull.latestSpeedValidUntilElapsedRealtimeNanos,
                    nowElapsedRealtimeNanos = MILLISECONDS.toNanos(sec),
                ),
            )
        }
        for (sec in listOf(7_000L, 14_000L)) {
            val weakNull = tracker.onSample(
                LocationSample(sec, MILLISECONDS.toNanos(sec), 0.0, 0.0, horizontalAccuracyMeters = 90.0, speedMetersPerSecond = null),
            )
            assertNull(
                resolveLiveTrackSpeed(
                    fix = weakNull.fix,
                    mode = TransportMode.RAIL,
                    accepted = weakNull.accepted,
                    directSpeed = weakNull.directSpeed,
                    heldSpeed = weakNull.latestSpeed,
                    heldSpeedElapsedRealtimeNanos = weakNull.latestSpeedElapsedRealtimeNanos,
                    heldSpeedValidUntilElapsedRealtimeNanos = weakNull.latestSpeedValidUntilElapsedRealtimeNanos,
                    nowElapsedRealtimeNanos = MILLISECONDS.toNanos(sec),
                ),
            )
        }

        // Bug 2 in preview: 120 s dwell with explicit zero speed followed by 16 s departure (128 m = 8.0 m/s).
        val dwellTracker = LivePreviewTracker(TransportMode.RAIL)
        val stepDegrees = 16.0 / 111_195.0
        for (sec in 0..120 step 2) {
            val ms = sec * 1_000L
            dwellTracker.onSample(
                LocationSample(ms, MILLISECONDS.toNanos(ms), 0.0, 0.0, horizontalAccuracyMeters = 120.0, speedMetersPerSecond = 0.0, sourceKind = LocationSourceKind.NETWORK),
            )
        }
        var last = PreviewTelemetry()
        for (step in 1..8) {
            val ms = (120 + step * 2) * 1_000L
            last = dwellTracker.onSample(
                LocationSample(ms, MILLISECONDS.toNanos(ms), 0.0, step * stepDegrees, horizontalAccuracyMeters = 120.0, speedMetersPerSecond = null, sourceKind = LocationSourceKind.NETWORK),
            )
        }
        assertEquals(8.0, requireNotNull(last.directSpeed?.metersPerSecond), 0.05)
    }

    @Test
    fun previewTrackerDerivesSustainedLowSpeedBeyondBoundedWindow() {
        val roadTracker = LivePreviewTracker(TransportMode.ROAD)
        val roadStepDegrees = (1.4 * 2.0) / 111_195.0
        var roadDerived: Double? = null
        for (step in 0..80) {
            val ms = step * 2_000L
            val telemetry = roadTracker.onSample(
                LocationSample(
                    utcTimeMillis = ms,
                    elapsedRealtimeNanos = MILLISECONDS.toNanos(ms),
                    latitudeDegrees = 0.0,
                    longitudeDegrees = step * roadStepDegrees,
                    horizontalAccuracyMeters = 200.0,
                    sourceKind = LocationSourceKind.NETWORK,
                ),
            )
            if (telemetry.directSpeed != null) roadDerived = telemetry.directSpeed?.metersPerSecond
        }
        assertEquals(1.4, requireNotNull(roadDerived), 0.05)

        val railTracker = LivePreviewTracker(TransportMode.RAIL)
        val railStepDegrees = (6.0 * 2.0) / 111_195.0
        var railDerived: Double? = null
        for (step in 0..90) {
            val ms = step * 2_000L
            val telemetry = railTracker.onSample(
                LocationSample(
                    utcTimeMillis = ms,
                    elapsedRealtimeNanos = MILLISECONDS.toNanos(ms),
                    latitudeDegrees = 0.0,
                    longitudeDegrees = step * railStepDegrees,
                    horizontalAccuracyMeters = 1_000.0,
                    sourceKind = LocationSourceKind.NETWORK,
                ),
            )
            if (telemetry.directSpeed != null) railDerived = telemetry.directSpeed?.metersPerSecond
        }
        assertEquals(6.0, requireNotNull(railDerived), 0.1)
    }

    @Test
    fun previewTrackerHandlesDwellOffsetAndMicroDriftBeforeSlowWalk() {
        val metersToDegrees = 1.0 / 111_195.0

        // Dwell offset (+120 m with 0 speed) followed by 280 m walk at 1.4 m/s.
        val offsetTracker = LivePreviewTracker(TransportMode.ROAD)
        offsetTracker.onSample(
            LocationSample(0, 0L, 0.0, 0.0, horizontalAccuracyMeters = 200.0, sourceKind = LocationSourceKind.NETWORK),
        )
        for (step in 1..60) {
            val ms = step * 2_000L
            offsetTracker.onSample(
                LocationSample(
                    ms,
                    MILLISECONDS.toNanos(ms),
                    0.0,
                    120.0 * metersToDegrees,
                    horizontalAccuracyMeters = 200.0,
                    speedMetersPerSecond = 0.0,
                    sourceKind = LocationSourceKind.NETWORK,
                ),
            )
        }
        var offsetDerived: Double? = null
        for (step in 1..100) {
            val ms = 120_000L + step * 2_000L
            val telemetry = offsetTracker.onSample(
                LocationSample(
                    ms,
                    MILLISECONDS.toNanos(ms),
                    0.0,
                    (120.0 + step * 2.8) * metersToDegrees,
                    horizontalAccuracyMeters = 200.0,
                    sourceKind = LocationSourceKind.NETWORK,
                ),
            )
            if (telemetry.directSpeed != null) offsetDerived = telemetry.directSpeed?.metersPerSecond
        }
        assertEquals(1.4, requireNotNull(offsetDerived), 0.05)

        // 600 s dwell with ±0.5 m micro-drift followed by 1.4 m/s walk.
        val driftTracker = LivePreviewTracker(TransportMode.ROAD)
        for (sec in 0..600 step 2) {
            val ms = sec * 1_000L
            val jitter = if ((sec / 2) % 2 == 0) 0.5 else -0.5
            driftTracker.onSample(
                LocationSample(
                    ms,
                    MILLISECONDS.toNanos(ms),
                    0.0,
                    jitter * metersToDegrees,
                    horizontalAccuracyMeters = 200.0,
                    sourceKind = LocationSourceKind.NETWORK,
                ),
            )
        }
        var driftDerived: Double? = null
        for (step in 1..100) {
            val ms = (600 + step * 2) * 1_000L
            val telemetry = driftTracker.onSample(
                LocationSample(
                    ms,
                    MILLISECONDS.toNanos(ms),
                    0.0,
                    (step * 2.8) * metersToDegrees,
                    horizontalAccuracyMeters = 200.0,
                    sourceKind = LocationSourceKind.NETWORK,
                ),
            )
            if (telemetry.directSpeed != null) driftDerived = telemetry.directSpeed?.metersPerSecond
        }
        assertEquals(1.4, requireNotNull(driftDerived), 0.05)
    }
}
