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
        val rail = JourneyAccumulator(TransportMode.RAIL) { MILLISECONDS.toNanos(elapsedMillis) }
        elapsedMillis = 1_000
        assertEquals(
            FixResult.Rejected(FixRejection.WEAK_ACCURACY),
            rail.record(networkFix(1_000, longitude = 0.0, accuracy = 200.1)),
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
