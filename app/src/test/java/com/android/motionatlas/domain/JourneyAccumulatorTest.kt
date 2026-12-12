package com.android.motionatlas.domain

import java.util.concurrent.TimeUnit.MILLISECONDS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JourneyAccumulatorTest {
    private var elapsedMillis = 0L
    private val journey = JourneyAccumulator(TransportMode.ROAD) { MILLISECONDS.toNanos(elapsedMillis) }

    @Test
    fun invalidSamplesLeaveTheAcceptedSequenceIntact() {
        elapsedMillis = 100
        accepted(fix(100))
        elapsedMillis = 1_000
        val sample = fix(1_000)
        val cases = listOf(
            sample.copy(latitudeDegrees = Double.NaN) to FixRejection.INVALID_COORDINATES,
            sample.copy(longitudeDegrees = 181.0) to FixRejection.INVALID_COORDINATES,
            sample.copy(horizontalAccuracyMeters = null) to FixRejection.INVALID_ACCURACY,
            sample.copy(horizontalAccuracyMeters = -1.0) to FixRejection.INVALID_ACCURACY,
            sample.copy(horizontalAccuracyMeters = 25.01) to FixRejection.WEAK_ACCURACY,
            fix(100) to FixRejection.NON_INCREASING_TIME,
            fix(99) to FixRejection.NON_INCREASING_TIME,
            fix(1_001) to FixRejection.OUTSIDE_RECORDING_WINDOW,
            sample.copy(longitudeDegrees = 1.0) to FixRejection.IMPLAUSIBLE_JUMP,
        )

        for ((invalid, reason) in cases) {
            assertEquals(FixResult.Rejected(reason), journey.record(invalid))
        }
        assertEquals(2L, accepted(sample).sequence)
        assertEquals(2L, journey.snapshot().acceptedPoints)
    }

    @Test
    fun stationaryJitterPreservesPointsWithoutAddingDistance() {
        accepted(fix(0, speed = 0.1))
        elapsedMillis = 1_000
        accepted(fix(1_000, longitude = 0.00002, speed = 0.4))
        assertEquals(2L, journey.snapshot().acceptedPoints)
        assertEquals(0.0, requireNotNull(journey.snapshot().measuredDistanceMeters), 0.0)

        elapsedMillis = 5_000
        accepted(fix(5_000, longitude = 0.00007, speed = 1.4))
        val snapshot = journey.snapshot()
        assertEquals(5.560, requireNotNull(snapshot.measuredDistanceMeters), 0.01)
        assertEquals(1.112, requireNotNull(snapshot.observedAverageSpeedMetersPerSecond), 0.01)
    }

    @Test
    fun fiveSecondGapBeginsANewSegmentWithoutDerivedSpeed() {
        accepted(fix(0))
        elapsedMillis = 4_999
        assertEquals(1, accepted(fix(4_999, longitude = 0.0001)).segmentOrdinal)
        elapsedMillis = 9_999
        val firstAfterGap = accepted(fix(9_999, longitude = 1.0))

        val snapshot = journey.snapshot()
        assertEquals(2, firstAfterGap.segmentOrdinal)
        assertEquals(SegmentBoundary.FIX_GAP, firstAfterGap.boundary)
        assertNull(firstAfterGap.speed)
        assertEquals(MILLISECONDS.toNanos(4_999), snapshot.observedDurationNanos)
        assertEquals(MILLISECONDS.toNanos(9_999), snapshot.recordedDurationNanos)
        assertEquals(11.120, requireNotNull(snapshot.measuredDistanceMeters), 0.01)
    }

    @Test
    fun sourceDropBreaksContinuityEvenWhenFixesResumeImmediately() {
        accepted(fix(0))
        journey.breakContinuity(SegmentBoundary.SOURCE_DROP)
        journey.breakContinuity(SegmentBoundary.SOURCE_DROP)
        elapsedMillis = 1_000
        val next = accepted(fix(1_000, longitude = 0.001))

        assertEquals(2, next.segmentOrdinal)
        assertEquals(SegmentBoundary.SOURCE_DROP, next.boundary)
        assertEquals(0L, journey.snapshot().observedDurationNanos)
        assertEquals(0.0, requireNotNull(journey.snapshot().measuredDistanceMeters), 0.0)
    }

    @Test
    fun providerLossKeepsTheBoundaryWhenTheFirstReturningFixIsWeak() {
        accepted(fix(0))
        elapsedMillis = 1_000
        val weak = fix(1_000).copy(horizontalAccuracyMeters = 80.0, followsProviderLoss = true)
        assertEquals(FixResult.Rejected(FixRejection.WEAK_ACCURACY), journey.record(weak))
        elapsedMillis = 2_000
        val next = accepted(fix(2_000, longitude = 0.0001))

        assertEquals(2, next.segmentOrdinal)
        assertEquals(SegmentBoundary.PROVIDER_LOST, next.boundary)
        assertEquals(0L, journey.snapshot().observedDurationNanos)
    }

    @Test
    fun stoppingWhilePausedKeepsNoFixMetricsUnavailable() {
        elapsedMillis = 2_000
        journey.pause()
        elapsedMillis = 8_000
        val result = journey.finish()

        assertEquals(MILLISECONDS.toNanos(2_000), result.recordedDurationNanos)
        assertEquals(0L, result.acceptedPoints)
        assertEquals(0, result.segmentCount)
        assertNull(result.measuredDistanceMeters)
        assertNull(result.maxSpeedMetersPerSecond)
        assertNull(result.observedAverageSpeedMetersPerSecond)
        assertEquals(FixResult.Rejected(FixRejection.NOT_RECORDING), journey.record(fix(8_000)))
        assertEquals(result, journey.finish())
    }

    @Test
    fun resumeAcceptsOnlyFixesInTheNewRecordingInterval() {
        accepted(fix(0))
        elapsedMillis = 1_000
        journey.pause()
        assertEquals(FixResult.Rejected(FixRejection.NOT_RECORDING), journey.record(fix(1_000)))
        elapsedMillis = 2_000
        journey.resume()
        assertEquals(FixResult.Rejected(FixRejection.OUTSIDE_RECORDING_WINDOW), journey.record(fix(1_999)))
        val resumed = accepted(fix(2_000))

        assertEquals(2, resumed.segmentOrdinal)
        assertEquals(SegmentBoundary.PAUSE, resumed.boundary)
    }

    @Test
    fun elapsedClockOrdersFixesEvenWhenUtcMovesBackward() {
        accepted(fix(0).copy(utcTimeMillis = 20_000))
        elapsedMillis = 1_000
        val sample = fix(1_000, speed = 2.5).copy(
            utcTimeMillis = 10_000,
            speedAccuracyMetersPerSecond = 0.3,
        )
        val point = accepted(sample)

        assertEquals(10_000L, point.sample.utcTimeMillis)
        assertEquals(TrackSpeed(2.5, SpeedSource.PROVIDER, 0.3), point.speed)
        assertNull(point.sample.courseDegrees)
        assertEquals(MILLISECONDS.toNanos(1_000), journey.snapshot().observedDurationNanos)
    }

    @Test
    fun networkFallbackSupportsCoarseFixesSuppressesJitterAndKeepsMovingRailContinuous() {
        val road = JourneyAccumulator(TransportMode.ROAD) { MILLISECONDS.toNanos(elapsedMillis) }
        val rail = JourneyAccumulator(TransportMode.RAIL) { MILLISECONDS.toNanos(elapsedMillis) }
        elapsedMillis = 1_000
        assertEquals(
            FixResult.Rejected(FixRejection.WEAK_ACCURACY),
            road.record(networkFix(1_000, longitude = 0.0, accuracy = 200.1)),
        )
        assertEquals(
            FixResult.Rejected(FixRejection.WEAK_ACCURACY),
            rail.record(networkFix(1_000, longitude = 0.0, accuracy = 1_000.1)),
        )

        val p1 = (rail.record(networkFix(1_000, longitude = 0.0, accuracy = 80.0)) as FixResult.Accepted).point
        assertEquals(1, p1.segmentOrdinal)

        // Indoor/station jitter within the 80 m uncertainty radius adds no fake distance.
        elapsedMillis = 5_000
        val p2 = (rail.record(networkFix(5_000, longitude = 0.0002, accuracy = 80.0)) as FixResult.Accepted).point
        assertEquals(1, p2.segmentOrdinal)
        assertEquals(0.0, requireNotNull(rail.snapshot().measuredDistanceMeters), 0.0)
        assertNull(p2.speed)

        // 8 seconds later (> 5 s GNSS gap, < 15 s network gap), genuine high-speed rail motion
        // stays continuous, counts full displacement from the anchor (0.0 -> 0.0062, ~689.4 m) and derives speed.
        elapsedMillis = 13_000
        val p3 = (rail.record(networkFix(13_000, longitude = 0.0062, accuracy = 80.0)) as FixResult.Accepted).point
        assertEquals(1, p3.segmentOrdinal)
        assertNull(p3.boundary)
        val measured = requireNotNull(rail.snapshot().measuredDistanceMeters)
        assertEquals(689.4, measured, 2.0)
        assertEquals(SpeedSource.DERIVED, p3.speed?.source)
        assertEquals(83.4, requireNotNull(p3.speed?.metersPerSecond), 1.0)

        // A 15-second gap between network fixes opens a new segment.
        elapsedMillis = 28_000
        val p4 = (rail.record(networkFix(28_000, longitude = 0.0162, accuracy = 80.0)) as FixResult.Accepted).point
        assertEquals(2, p4.segmentOrdinal)
        assertEquals(SegmentBoundary.FIX_GAP, p4.boundary)
    }

    @Test
    fun networkFallbackAccumulatesSteadyMovingTripDespiteSubRadiusSteps() {
        // 54 km/h (15 m/s) over 60 s = 900 m at 2 s network intervals (30 m/step <= 50 m accuracy).
        val stepDegrees = 30.0 / 111_195.0
        for (withProviderSpeed in listOf(true, false)) {
            elapsedMillis = 0
            val metro = JourneyAccumulator(TransportMode.RAIL) { MILLISECONDS.toNanos(elapsedMillis) }
            for (step in 0..30) {
                val timeMs = step * 2_000L
                elapsedMillis = timeMs
                val sample = networkFix(
                    elapsedMillis = timeMs,
                    longitude = step * stepDegrees,
                    accuracy = 50.0,
                    speed = if (withProviderSpeed) 15.0 else null,
                )
                val result = metro.record(sample)
                assertEquals(FixResult.Accepted::class.java, result.javaClass)
            }
            val snapshot = metro.snapshot()
            assertEquals(31L, snapshot.acceptedPoints)
            assertEquals(1, snapshot.segmentCount)
            assertEquals(900.0, requireNotNull(snapshot.measuredDistanceMeters), 2.0)
            assertEquals(15.0, requireNotNull(snapshot.maxSpeedMetersPerSecond), 0.2)
            assertEquals(15.0, requireNotNull(snapshot.observedAverageSpeedMetersPerSecond), 0.2)
        }
    }

    @Test
    fun networkFallbackSuppressesOscillatingStationaryJitterAroundAnchor() {
        elapsedMillis = 0
        val rail = JourneyAccumulator(TransportMode.RAIL) { MILLISECONDS.toNanos(elapsedMillis) }
        val offsetsMeters = listOf(0.0, 50.0, -50.0, 60.0, -60.0, 40.0, -30.0)
        offsetsMeters.forEachIndexed { index, offsetMeters ->
            val timeMs = index * 2_000L
            elapsedMillis = timeMs
            val result = rail.record(
                networkFix(timeMs, longitude = offsetMeters / 111_195.0, accuracy = 80.0),
            )
            assertEquals(FixResult.Accepted::class.java, result.javaClass)
        }
        val snapshot = rail.snapshot()
        assertEquals(0.0, requireNotNull(snapshot.measuredDistanceMeters), 0.0)
        assertNull(snapshot.maxSpeedMetersPerSecond)
    }

    @Test
    fun briefNetworkFallbackBetweenGnssFixesPreservesGnssDistance() {
        elapsedMillis = 0
        val rail = JourneyAccumulator(TransportMode.RAIL) { MILLISECONDS.toNanos(elapsedMillis) }
        rail.record(fix(0, longitude = 0.0, speed = 10.0))
        elapsedMillis = 3_000
        rail.record(networkFix(3_000, longitude = 30.0 / 111_195.0, accuracy = 60.0))
        elapsedMillis = 6_000
        rail.record(fix(6_000, longitude = 60.0 / 111_195.0, speed = 10.0))

        assertEquals(60.0, requireNotNull(rail.snapshot().measuredDistanceMeters), 0.5)
    }

    @Test
    fun railAndAirAcceptWeakGnssWithDopplerSpeedAndSuppressStationaryDrift() {
        elapsedMillis = 0
        val rail = JourneyAccumulator(TransportMode.RAIL) { MILLISECONDS.toNanos(elapsedMillis) }
        assertEquals(
            FixResult.Rejected(FixRejection.WEAK_ACCURACY),
            rail.record(fix(0, speed = 83.0).copy(horizontalAccuracyMeters = 150.1)),
        )

        val p1 = (rail.record(fix(0, longitude = 0.0, speed = 83.0).copy(horizontalAccuracyMeters = 120.0)) as FixResult.Accepted).point
        assertEquals(TrackSpeed(83.0, SpeedSource.PROVIDER), p1.speed)

        // 8 seconds later (< 15 s weak-GNSS gap), another weak window GNSS fix stays continuous
        // and reports Doppler speed while stationary jitter without speed adds no distance.
        elapsedMillis = 8_000
        val p2 = (rail.record(fix(8_000, longitude = 0.006, speed = 84.0).copy(horizontalAccuracyMeters = 120.0)) as FixResult.Accepted).point
        assertEquals(1, p2.segmentOrdinal)
        assertNull(p2.boundary)
        assertEquals(TrackSpeed(84.0, SpeedSource.PROVIDER), p2.speed)

        // Stationary cabin jitter (40 m <= 120 m) with no provider speed adds no fake distance.
        elapsedMillis = 10_000
        val beforeJitterDistance = requireNotNull(rail.snapshot().measuredDistanceMeters)
        val p3 = (rail.record(fix(10_000, longitude = 0.006 + 40.0 / 111_195.0, speed = null).copy(horizontalAccuracyMeters = 120.0)) as FixResult.Accepted).point
        assertNull(p3.speed)
        assertEquals(beforeJitterDistance, requireNotNull(rail.snapshot().measuredDistanceMeters), 0.0)

        // Air accepts cabin-window GNSS up to 250 m and rejects beyond 250 m.
        elapsedMillis = 0
        val air = JourneyAccumulator(TransportMode.AIR) { MILLISECONDS.toNanos(elapsedMillis) }
        assertEquals(
            FixResult.Rejected(FixRejection.WEAK_ACCURACY),
            air.record(fix(0, speed = 235.0).copy(horizontalAccuracyMeters = 250.1)),
        )
        val airPoint = (air.record(fix(0, speed = 235.0).copy(horizontalAccuracyMeters = 220.0)) as FixResult.Accepted).point
        assertEquals(TrackSpeed(235.0, SpeedSource.PROVIDER), airPoint.speed)
    }

    @Test
    fun railNetworkFallbackHoldsDerivedSpeedBetweenSubRadiusStepsAndExpiresWhenStopped() {
        // 300 km/h (83.33 m/s) on suburban 4G/5G network fallback with 400 m accuracy at 2 s intervals.
        val stepMeters = 166.6667
        val stepDegrees = stepMeters / 111_195.0
        elapsedMillis = 0
        val rail = JourneyAccumulator(TransportMode.RAIL) { MILLISECONDS.toNanos(elapsedMillis) }

        var lastPoint: TrackPoint? = null
        for (step in 0..6) {
            val timeMs = step * 2_000L
            elapsedMillis = timeMs
            val result = rail.record(networkFix(timeMs, longitude = step * stepDegrees, accuracy = 400.0))
            lastPoint = (result as FixResult.Accepted).point
        }
        // Step 3 (6 s, 500 m > 400 m) and step 6 (12 s, 1000 m) advance the anchor and derive ~83.3 m/s.
        assertEquals(83.3, requireNotNull(lastPoint?.speed?.metersPerSecond), 0.5)

        // Step 7 (14 s) is an intermediate sub-radius step (166.7 m <= 400 m): point.speed is null,
        // yet resolveLiveTrackSpeed keeps the recent derived speed without flickering to unavailable.
        elapsedMillis = 14_000
        val step7 = (rail.record(networkFix(14_000, longitude = 7 * stepDegrees, accuracy = 400.0)) as FixResult.Accepted).point
        assertNull(step7.speed)
        val displayedMoving = resolveLiveTrackSpeed(
            fix = step7.sample,
            mode = TransportMode.RAIL,
            accepted = true,
            directSpeed = step7.speed,
            heldSpeed = rail.latestSpeed,
            heldSpeedElapsedRealtimeNanos = rail.latestSpeedElapsedRealtimeNanos,
            heldSpeedValidUntilElapsedRealtimeNanos = rail.latestSpeedValidUntilElapsedRealtimeNanos,
            nowElapsedRealtimeNanos = MILLISECONDS.toNanos(14_000),
        )
        assertEquals(SpeedSource.DERIVED, displayedMoving?.source)
        assertEquals(83.3, requireNotNull(displayedMoving?.metersPerSecond), 0.5)

        // Train stops at step 7; once 15 s elapse after the last speed update (t = 12 s), held speed expires.
        elapsedMillis = 27_000
        val stopped = (rail.record(networkFix(27_000, longitude = 7 * stepDegrees, accuracy = 400.0)) as FixResult.Accepted).point
        assertNull(stopped.speed)
        val displayedStopped = resolveLiveTrackSpeed(
            fix = stopped.sample,
            mode = TransportMode.RAIL,
            accepted = true,
            directSpeed = stopped.speed,
            heldSpeed = rail.latestSpeed,
            heldSpeedElapsedRealtimeNanos = rail.latestSpeedElapsedRealtimeNanos,
            heldSpeedValidUntilElapsedRealtimeNanos = rail.latestSpeedValidUntilElapsedRealtimeNanos,
            nowElapsedRealtimeNanos = MILLISECONDS.toNanos(27_000),
        )
        assertNull(displayedStopped)
    }

    @Test
    fun expiredStrongGnssSpeedNeverReappearsAfterSwitchingToWeakGnss() {
        elapsedMillis = 0
        val rail = JourneyAccumulator(TransportMode.RAIL) { MILLISECONDS.toNanos(elapsedMillis) }

        // t = 0 s: strong GNSS with 288 km/h (80 m/s) has a 5 s validity window.
        val p0 = (rail.record(fix(0, longitude = 0.0, speed = 80.0)) as FixResult.Accepted).point
        assertEquals(80.0, requireNotNull(p0.speed?.metersPerSecond), 0.0)

        // t = 2 s, 4 s, 6 s: strong GNSS fixes without speed (no 5 s gap) clear held speed.
        for (sec in listOf(2_000L, 4_000L, 6_000L)) {
            elapsedMillis = sec
            val p = (rail.record(fix(sec, longitude = 0.0, speed = null)) as FixResult.Accepted).point
            assertNull(
                resolveLiveTrackSpeed(
                    fix = p.sample,
                    mode = TransportMode.RAIL,
                    accepted = true,
                    directSpeed = p.speed,
                    heldSpeed = rail.latestSpeed,
                    heldSpeedElapsedRealtimeNanos = rail.latestSpeedElapsedRealtimeNanos,
                    heldSpeedValidUntilElapsedRealtimeNanos = rail.latestSpeedValidUntilElapsedRealtimeNanos,
                    nowElapsedRealtimeNanos = MILLISECONDS.toNanos(sec),
                ),
            )
        }

        // t = 7 s and 14 s: weak GNSS fixes (15 s freshness) must not resurrect the expired 80 m/s speed.
        for (sec in listOf(7_000L, 14_000L)) {
            elapsedMillis = sec
            val weak = (rail.record(fix(sec, longitude = 0.0, speed = null).copy(horizontalAccuracyMeters = 90.0)) as FixResult.Accepted).point
            assertNull(
                resolveLiveTrackSpeed(
                    fix = weak.sample,
                    mode = TransportMode.RAIL,
                    accepted = true,
                    directSpeed = weak.speed,
                    heldSpeed = rail.latestSpeed,
                    heldSpeedElapsedRealtimeNanos = rail.latestSpeedElapsedRealtimeNanos,
                    heldSpeedValidUntilElapsedRealtimeNanos = rail.latestSpeedValidUntilElapsedRealtimeNanos,
                    nowElapsedRealtimeNanos = MILLISECONDS.toNanos(sec),
                ),
            )
        }

        // Even transitioning directly from strong GNSS (t = 20 s) to weak GNSS (t = 22 s) keeps the
        // original 5 s validity ceiling (expires at t = 25 s, not stretched to 35 s).
        elapsedMillis = 20_000
        rail.record(fix(20_000, longitude = 0.0, speed = 80.0))
        elapsedMillis = 22_000
        val earlyWeak = (rail.record(fix(22_000, longitude = 0.0, speed = null).copy(horizontalAccuracyMeters = 90.0)) as FixResult.Accepted).point
        assertEquals(
            80.0,
            requireNotNull(
                resolveLiveTrackSpeed(
                    fix = earlyWeak.sample,
                    mode = TransportMode.RAIL,
                    accepted = true,
                    directSpeed = earlyWeak.speed,
                    heldSpeed = rail.latestSpeed,
                    heldSpeedElapsedRealtimeNanos = rail.latestSpeedElapsedRealtimeNanos,
                    heldSpeedValidUntilElapsedRealtimeNanos = rail.latestSpeedValidUntilElapsedRealtimeNanos,
                    nowElapsedRealtimeNanos = MILLISECONDS.toNanos(24_000),
                )?.metersPerSecond,
            ),
            0.0,
        )
        assertNull(
            resolveLiveTrackSpeed(
                fix = earlyWeak.sample,
                mode = TransportMode.RAIL,
                accepted = true,
                directSpeed = earlyWeak.speed,
                heldSpeed = rail.latestSpeed,
                heldSpeedElapsedRealtimeNanos = rail.latestSpeedElapsedRealtimeNanos,
                heldSpeedValidUntilElapsedRealtimeNanos = rail.latestSpeedValidUntilElapsedRealtimeNanos,
                nowElapsedRealtimeNanos = MILLISECONDS.toNanos(25_000),
            ),
        )
    }

    @Test
    fun stationDwellDoesNotDiluteDerivedSpeedAfterDeparture() {
        // Identical 16-second departure trajectory (128 m in 16 s = 8.0 m/s = 28.80 km/h, hAcc = 120 m)
        // after 0 s vs 120 s dwell (both with explicit 0 m/s provider speed and with null network speed).
        val stepMeters = 16.0 // 8 m/s at 2 s intervals
        val stepDegrees = stepMeters / 111_195.0

        fun departureSpeed(dwellSeconds: Int, zeroProviderSpeedDuringDwell: Boolean): Double {
            elapsedMillis = 0
            val rail = JourneyAccumulator(TransportMode.RAIL) { MILLISECONDS.toNanos(elapsedMillis) }
            for (sec in 0..dwellSeconds step 2) {
                elapsedMillis = sec * 1_000L
                val dwellFix = networkFix(
                    elapsedMillis = elapsedMillis,
                    longitude = 0.0,
                    accuracy = 120.0,
                    speed = if (zeroProviderSpeedDuringDwell) 0.0 else null,
                )
                rail.record(dwellFix)
            }
            var departedPoint: TrackPoint? = null
            for (step in 1..8) {
                elapsedMillis = (dwellSeconds + step * 2) * 1_000L
                val res = rail.record(
                    networkFix(
                        elapsedMillis = elapsedMillis,
                        longitude = step * stepDegrees,
                        accuracy = 120.0,
                        speed = null,
                    ),
                )
                departedPoint = (res as FixResult.Accepted).point
            }
            return requireNotNull(departedPoint?.speed?.metersPerSecond)
        }

        val noDwell = departureSpeed(dwellSeconds = 0, zeroProviderSpeedDuringDwell = false)
        val dwellWithZeroSpeed = departureSpeed(dwellSeconds = 120, zeroProviderSpeedDuringDwell = true)
        val dwellWithoutProviderSpeed = departureSpeed(dwellSeconds = 120, zeroProviderSpeedDuringDwell = false)

        assertEquals(8.0, noDwell, 0.05)
        assertEquals(8.0, dwellWithZeroSpeed, 0.05)
        assertEquals(8.0, dwellWithoutProviderSpeed, 0.05)
    }

    @Test
    fun sustainedLowSpeedBeyondBoundedWindowStillDerivesSpeedAndMaxSpeed() {
        // Case 1: Road at 1.4 m/s, ±200 m network accuracy, 2 s sampling (> 64 samples to cross 200 m).
        elapsedMillis = 0
        val road = JourneyAccumulator(TransportMode.ROAD) { MILLISECONDS.toNanos(elapsedMillis) }
        val roadStepDegrees = (1.4 * 2.0) / 111_195.0
        var roadDerivedSpeed: Double? = null
        for (step in 0..160) {
            elapsedMillis = step * 2_000L
            val accepted = road.record(networkFix(elapsedMillis, longitude = step * roadStepDegrees, accuracy = 200.0)) as FixResult.Accepted
            if (accepted.point.speed != null) roadDerivedSpeed = accepted.point.speed?.metersPerSecond
        }
        assertEquals(1.4, requireNotNull(roadDerivedSpeed), 0.05)
        assertEquals(1.4, requireNotNull(road.snapshot().maxSpeedMetersPerSecond), 0.05)
        assertEquals(403.2, requireNotNull(road.snapshot().measuredDistanceMeters), 3.0)

        // Case 2: Rail at 6.0 m/s, ±1,000 m network accuracy, 2 s sampling (> 64 samples to cross 1,000 m).
        elapsedMillis = 0
        val rail = JourneyAccumulator(TransportMode.RAIL) { MILLISECONDS.toNanos(elapsedMillis) }
        val railStepDegrees = (6.0 * 2.0) / 111_195.0
        var railDerivedSpeed: Double? = null
        for (step in 0..100) {
            elapsedMillis = step * 2_000L
            val accepted = rail.record(networkFix(elapsedMillis, longitude = step * railStepDegrees, accuracy = 1_000.0)) as FixResult.Accepted
            if (accepted.point.speed != null) railDerivedSpeed = accepted.point.speed?.metersPerSecond
        }
        assertEquals(6.0, requireNotNull(railDerivedSpeed), 0.1)
        assertEquals(6.0, requireNotNull(rail.snapshot().maxSpeedMetersPerSecond), 0.1)
    }

    @Test
    fun dwellOffsetFollowedBySlowWalkStillDerivesSpeedAndMaxSpeed() {
        // Road, ±200 m accuracy: starts at 0 m, drifts to +120 m while stationary (providerSpeed = 0),
        // then walks 280 m (+120 m -> +400 m) at 1.4 m/s with 2 s network fixes (no provider speed).
        elapsedMillis = 0
        val road = JourneyAccumulator(TransportMode.ROAD) { MILLISECONDS.toNanos(elapsedMillis) }
        val metersToDegrees = 1.0 / 111_195.0

        road.record(networkFix(0, longitude = 0.0, accuracy = 200.0))
        for (step in 1..60) {
            elapsedMillis = step * 2_000L
            road.record(networkFix(elapsedMillis, longitude = 120.0 * metersToDegrees, accuracy = 200.0, speed = 0.0))
        }

        var derivedSpeed: Double? = null
        for (step in 1..100) {
            elapsedMillis = 120_000L + step * 2_000L
            val distanceMeters = 120.0 + step * 2.8
            val accepted = road.record(
                networkFix(elapsedMillis, longitude = distanceMeters * metersToDegrees, accuracy = 200.0),
            ) as FixResult.Accepted
            if (accepted.point.speed != null) {
                derivedSpeed = accepted.point.speed?.metersPerSecond
            }
        }
        assertEquals(1.4, requireNotNull(derivedSpeed), 0.05)
        assertEquals(1, road.snapshot().segmentCount)
        assertEquals(1.4, requireNotNull(road.snapshot().maxSpeedMetersPerSecond), 0.05)
    }

    @Test
    fun onePoorFixDoesNotSuppressSpeedsAfterAccuracyRecovers() {
        for ((mode, speed) in listOf(TransportMode.RAIL to 6.0, TransportMode.ROAD to 1.4)) {
            val worst = maxAccuracyMetersFor(LocationSourceKind.NETWORK, mode)
            fun replay(secondAccuracy: Double): List<Long> {
                elapsedMillis = 0
                val trip = JourneyAccumulator(mode) { MILLISECONDS.toNanos(elapsedMillis) }
                val preview = LivePreviewTracker(mode)
                val readings = mutableListOf<Long>()
                for (second in 0..124 step 2) {
                    elapsedMillis = second * 1_000L
                    val sample = networkFix(
                        elapsedMillis,
                        longitude = (second - 4).coerceAtLeast(0) * speed / 111_195.0,
                        accuracy = if (second == 2) secondAccuracy else 30.0,
                    )
                    val point = (trip.record(sample) as FixResult.Accepted).point
                    assertEquals(point.speed, preview.onSample(sample).directSpeed)
                    point.speed?.let {
                        assertEquals(speed, it.metersPerSecond, 0.01)
                        readings.add(elapsedMillis)
                    }
                }
                assertEquals(1, trip.snapshot().segmentCount)
                assertEquals(speed, requireNotNull(trip.snapshot().maxSpeedMetersPerSecond), 0.01)
                return readings
            }
            assertEquals(replay(30.0), replay(worst))
        }
    }

    @Test
    fun morePreciseFixWithinInitialUncertaintyRestoresDistanceAndSpeed() {
        val rail = JourneyAccumulator(TransportMode.RAIL) { MILLISECONDS.toNanos(elapsedMillis) }
        val preview = LivePreviewTracker(TransportMode.RAIL)
        for (second in 0..124 step 2) {
            elapsedMillis = second * 1_000L
            val meters = if (second == 0) 0.0 else 10.0 + (second - 4).coerceAtLeast(0) * 6.0
            val sample = networkFix(elapsedMillis, meters / 111_195.0, if (second == 0) 1_000.0 else 30.0)
            val point = (rail.record(sample) as FixResult.Accepted).point
            assertEquals(point.speed, preview.onSample(sample).directSpeed)
            if (second <= 4) assertNull(point.speed)
        }
        // The 10 m correction was inside the initial uncertainty and adds no distance.
        assertEquals(720.0, requireNotNull(rail.snapshot().measuredDistanceMeters), 0.1)
        assertEquals(6.0, requireNotNull(rail.snapshot().maxSpeedMetersPerSecond), 0.01)
    }

    @Test
    fun continuousOffsetDwellWithoutProviderSpeedDoesNotDiluteDeparture() {
        for (dwellSeconds in listOf(120, 600)) {
            elapsedMillis = 0
            val road = JourneyAccumulator(TransportMode.ROAD) { MILLISECONDS.toNanos(elapsedMillis) }
            val preview = LivePreviewTracker(TransportMode.ROAD)
            for (second in 0..(dwellSeconds + 200) step 2) {
                elapsedMillis = second * 1_000L
                val meters = if (second == 0) 0.0 else 10.0 + (second - dwellSeconds).coerceAtLeast(0) * 1.4
                val sample = networkFix(elapsedMillis, meters / 111_195.0, accuracy = 200.0)
                val point = (road.record(sample) as FixResult.Accepted).point
                assertEquals(point.speed, preview.onSample(sample).directSpeed)
                if (second <= dwellSeconds) assertNull(point.speed)
                point.speed?.let { assertEquals(1.4, it.metersPerSecond, 0.05) }
            }
            assertEquals(1, road.snapshot().segmentCount)
            assertEquals(1.4, requireNotNull(road.snapshot().maxSpeedMetersPerSecond), 0.05)
        }
    }

    @Test
    fun stationaryMicroDriftDoesNotDiluteSlowWalkSpeedAcrossLongDwells() {
        // Road, ±200 m accuracy, 2 s sampling: ±0.5 m stationary drift for 0 s, 120 s, and 600 s
        // followed by a 1.4 m/s walk must report ~1.4 m/s in all three cases.
        val metersToDegrees = 1.0 / 111_195.0

        fun walkSpeedAfterDwell(dwellSeconds: Int): Double {
            elapsedMillis = 0
            val road = JourneyAccumulator(TransportMode.ROAD) { MILLISECONDS.toNanos(elapsedMillis) }
            for (sec in 0..dwellSeconds step 2) {
                elapsedMillis = sec * 1_000L
                val jitterMeters = if ((sec / 2) % 2 == 0) 0.5 else -0.5
                road.record(networkFix(elapsedMillis, longitude = jitterMeters * metersToDegrees, accuracy = 200.0))
            }
            var derived: Double? = null
            for (step in 1..100) {
                elapsedMillis = (dwellSeconds + step * 2) * 1_000L
                val accepted = road.record(
                    networkFix(elapsedMillis, longitude = (step * 2.8) * metersToDegrees, accuracy = 200.0),
                ) as FixResult.Accepted
                if (accepted.point.speed != null) derived = accepted.point.speed?.metersPerSecond
            }
            return requireNotNull(derived)
        }

        assertEquals(1.4, walkSpeedAfterDwell(0), 0.05)
        assertEquals(1.4, walkSpeedAfterDwell(120), 0.05)
        assertEquals(1.4, walkSpeedAfterDwell(600), 0.05)
    }

    private fun accepted(sample: LocationSample): TrackPoint {
        val result = journey.record(sample)
        check(result is FixResult.Accepted) { "Expected an accepted fix, got $result" }
        return result.point
    }

    private fun fix(elapsedMillis: Long, longitude: Double = 0.0, speed: Double? = null) = LocationSample(
        utcTimeMillis = elapsedMillis,
        elapsedRealtimeNanos = MILLISECONDS.toNanos(elapsedMillis),
        latitudeDegrees = 0.0,
        longitudeDegrees = longitude,
        horizontalAccuracyMeters = 5.0,
        speedMetersPerSecond = speed,
    )

    private fun networkFix(
        elapsedMillis: Long,
        longitude: Double,
        accuracy: Double,
        speed: Double? = null,
    ) = LocationSample(
        utcTimeMillis = elapsedMillis,
        elapsedRealtimeNanos = MILLISECONDS.toNanos(elapsedMillis),
        latitudeDegrees = 0.0,
        longitudeDegrees = longitude,
        horizontalAccuracyMeters = accuracy,
        speedMetersPerSecond = speed,
        sourceKind = LocationSourceKind.NETWORK,
    )
}
