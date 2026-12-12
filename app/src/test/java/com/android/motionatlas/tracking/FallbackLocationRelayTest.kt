package com.android.motionatlas.tracking

import com.android.motionatlas.domain.FixResult
import com.android.motionatlas.domain.JourneyAccumulator
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.LocationSourceKind
import com.android.motionatlas.domain.SegmentBoundary
import com.android.motionatlas.domain.TransportMode
import java.util.concurrent.TimeUnit.MILLISECONDS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FallbackLocationRelayTest {
    @Test
    fun fallbackProviderDisabledBreaksContinuityAndAddsNoDistanceAcrossOutage() {
        var nowMillis = 0L
        val emitted = mutableListOf<LocationSample>()
        var attachedGeneration: Long? = null
        val relay = FallbackLocationRelay(
            useFallback = true,
            elapsedRealtimeNanos = { MILLISECONDS.toNanos(nowMillis) },
            onFix = emitted::add,
            onAttachFallback = { gen ->
                attachedGeneration = gen
                true
            },
            onDetachFallback = { attachedGeneration = null },
            onScheduleCheck = {},
            onCancelCheck = {},
        )
        val rail = JourneyAccumulator(TransportMode.RAIL) { MILLISECONDS.toNanos(nowMillis) }

        nowMillis = 5_000
        relay.onFallbackCheck()
        val firstGen = requireNotNull(attachedGeneration)
        relay.onFallbackLocation(firstGen, networkSample(5_000, longitude = 0.0, accuracy = 80.0))

        // Fallback provider disconnects, then reattaches 8 s later (< 15 s network gap) 667 m away.
        nowMillis = 7_000
        relay.onFallbackProviderDisabled(firstGen)
        assertEquals(null, attachedGeneration)

        nowMillis = 13_000
        relay.onFallbackCheck()
        val secondGen = requireNotNull(attachedGeneration)
        relay.onFallbackLocation(secondGen, networkSample(13_000, longitude = 0.006, accuracy = 80.0))

        assertEquals(2, emitted.size)
        assertFalse(emitted[0].followsProviderLoss)
        assertTrue(emitted[1].followsProviderLoss)

        nowMillis = 13_000
        val p1 = (rail.record(emitted[0]) as FixResult.Accepted).point
        val p2 = (rail.record(emitted[1]) as FixResult.Accepted).point
        assertEquals(1, p1.segmentOrdinal)
        assertEquals(2, p2.segmentOrdinal)
        assertEquals(SegmentBoundary.PROVIDER_LOST, p2.boundary)
        assertEquals(0.0, requireNotNull(rail.snapshot().measuredDistanceMeters), 0.0)
        assertEquals(0L, rail.snapshot().observedDurationNanos)
    }

    @Test
    fun primaryProviderLossReachesFallbackAndSurvivesSuppressedWeakGnss() {
        var nowMillis = 0L
        val emitted = mutableListOf<LocationSample>()
        var attachedGeneration: Long? = null
        val relay = FallbackLocationRelay(
            useFallback = true,
            elapsedRealtimeNanos = { MILLISECONDS.toNanos(nowMillis) },
            onFix = emitted::add,
            onAttachFallback = { gen ->
                attachedGeneration = gen
                true
            },
            onDetachFallback = { attachedGeneration = null },
            onScheduleCheck = {},
            onCancelCheck = {},
        )

        nowMillis = 1_000
        relay.onPrimaryProviderDisabled()
        relay.onFallbackCheck()
        val fallbackGen = requireNotNull(attachedGeneration)

        // Weak GNSS is suppressed while fallback is active and must not consume providerLost.
        nowMillis = 2_000
        relay.onPrimaryLocation(gnssSample(2_000, accuracy = 60.0))
        assertTrue(emitted.isEmpty())

        nowMillis = 3_000
        relay.onFallbackLocation(fallbackGen, networkSample(3_000, longitude = 0.001, accuracy = 50.0))
        assertEquals(1, emitted.size)
        assertTrue(emitted[0].followsProviderLoss)

        // Once good GNSS returns, providerLost has already been consumed and stale fallback callbacks are ignored.
        nowMillis = 4_000
        relay.onPrimaryLocation(gnssSample(4_000, accuracy = 5.0))
        assertEquals(null, attachedGeneration)
        assertEquals(2, emitted.size)
        assertFalse(emitted[1].followsProviderLoss)

        nowMillis = 5_000
        relay.onFallbackProviderDisabled(fallbackGen)
        relay.onFallbackLocation(fallbackGen, networkSample(5_000, longitude = 0.002, accuracy = 50.0))
        relay.onPrimaryLocation(gnssSample(5_000, accuracy = 5.0))
        assertEquals(3, emitted.size)
        assertFalse(emitted[2].followsProviderLoss)
    }

    @Test
    fun modeAwareRelayEmitsAcceptableWeakGnssAndDetachesFallback() {
        var nowMillis = 0L
        val emitted = mutableListOf<LocationSample>()
        var attachedGeneration: Long? = null
        val relay = FallbackLocationRelay(
            useFallback = true,
            elapsedRealtimeNanos = { MILLISECONDS.toNanos(nowMillis) },
            onFix = emitted::add,
            onAttachFallback = { gen ->
                attachedGeneration = gen
                true
            },
            onDetachFallback = { attachedGeneration = null },
            onScheduleCheck = {},
            onCancelCheck = {},
            mode = { TransportMode.RAIL },
        )

        nowMillis = 5_000
        relay.onFallbackCheck()
        assertTrue(attachedGeneration != null)

        // Beyond Rail's 150 m GNSS limit stays suppressed while fallback is active.
        nowMillis = 6_000
        relay.onPrimaryLocation(gnssSample(6_000, accuracy = 180.0))
        assertTrue(emitted.isEmpty())
        assertTrue(attachedGeneration != null)

        // Within Rail's 150 m GNSS limit detaches network fallback and emits the GNSS fix.
        nowMillis = 7_000
        relay.onPrimaryLocation(gnssSample(7_000, accuracy = 90.0))
        assertEquals(null, attachedGeneration)
        assertEquals(1, emitted.size)
        assertEquals(90.0, requireNotNull(emitted[0].horizontalAccuracyMeters), 0.0)
    }

    @Test
    fun delayedOrOutOfOrderWeakGnssDoesNotDetachActiveNetworkFallback() {
        var nowMillis = 0L
        val emitted = mutableListOf<LocationSample>()
        var attachedGeneration: Long? = null
        val relay = FallbackLocationRelay(
            useFallback = true,
            elapsedRealtimeNanos = { MILLISECONDS.toNanos(nowMillis) },
            onFix = emitted::add,
            onAttachFallback = { gen ->
                attachedGeneration = gen
                true
            },
            onDetachFallback = { attachedGeneration = null },
            onScheduleCheck = {},
            onCancelCheck = {},
            mode = { TransportMode.RAIL },
        )

        nowMillis = 5_000
        relay.onFallbackCheck()
        val activeGen = requireNotNull(attachedGeneration)
        relay.onFallbackLocation(activeGen, networkSample(5_000, longitude = 0.0, accuracy = 80.0))

        nowMillis = 25_000
        relay.onFallbackLocation(activeGen, networkSample(25_000, longitude = 0.015, accuracy = 80.0))
        assertEquals(2, emitted.size)

        // 19-second-delayed Rail GNSS fix (90 m accuracy, t = 6 s) must not detach fallback or emit.
        relay.onPrimaryLocation(gnssSample(6_000, accuracy = 90.0))
        assertEquals(activeGen, attachedGeneration)
        assertEquals(2, emitted.size)

        // Fresh-age (< 5 s) but out-of-order GNSS fix (t = 23 s <= last emitted 25 s) must also stay ignored.
        relay.onPrimaryLocation(gnssSample(23_000, accuracy = 90.0))
        assertEquals(activeGen, attachedGeneration)
        assertEquals(2, emitted.size)

        // Subsequent network callbacks keep flowing uninterrupted.
        nowMillis = 27_000
        relay.onFallbackLocation(activeGen, networkSample(27_000, longitude = 0.0165, accuracy = 80.0))
        assertEquals(3, emitted.size)
        assertEquals(LocationSourceKind.NETWORK, emitted.last().sourceKind)
    }

    @Test
    fun implausibleGnssJumpAndInvalidCoordinatesDoNotDetachActiveNetworkFallback() {
        var nowMillis = 0L
        val emitted = mutableListOf<LocationSample>()
        var attachedGeneration: Long? = null
        val relay = FallbackLocationRelay(
            useFallback = true,
            elapsedRealtimeNanos = { MILLISECONDS.toNanos(nowMillis) },
            onFix = emitted::add,
            onAttachFallback = { gen ->
                attachedGeneration = gen
                true
            },
            onDetachFallback = { attachedGeneration = null },
            onScheduleCheck = {},
            onCancelCheck = {},
            mode = { TransportMode.RAIL },
        )

        nowMillis = 20_000
        relay.onFallbackCheck()
        val activeGen = requireNotNull(attachedGeneration)
        relay.onFallbackLocation(
            activeGen,
            LocationSample(
                utcTimeMillis = 20_000,
                elapsedRealtimeNanos = MILLISECONDS.toNanos(20_000),
                latitudeDegrees = 31.2500,
                longitudeDegrees = 121.4100,
                horizontalAccuracyMeters = 80.0,
                sourceKind = LocationSourceKind.NETWORK,
            ),
        )
        assertEquals(1, emitted.size)

        // 5 km jump in 1 s with ±90 m accuracy must not detach fallback or emit.
        nowMillis = 21_000
        relay.onPrimaryLocation(
            LocationSample(
                utcTimeMillis = 21_000,
                elapsedRealtimeNanos = MILLISECONDS.toNanos(21_000),
                latitudeDegrees = 31.2950,
                longitudeDegrees = 121.4100,
                horizontalAccuracyMeters = 90.0,
                sourceKind = LocationSourceKind.GNSS,
            ),
        )
        assertEquals(activeGen, attachedGeneration)
        assertEquals(1, emitted.size)

        // Invalid NaN coordinates must also stay suppressed while fallback is active.
        nowMillis = 21_500
        relay.onPrimaryLocation(
            LocationSample(
                utcTimeMillis = 21_500,
                elapsedRealtimeNanos = MILLISECONDS.toNanos(21_500),
                latitudeDegrees = Double.NaN,
                longitudeDegrees = 121.4100,
                horizontalAccuracyMeters = 10.0,
                sourceKind = LocationSourceKind.GNSS,
            ),
        )
        assertEquals(activeGen, attachedGeneration)
        assertEquals(1, emitted.size)

        // Subsequent network fallback callback keeps flowing normally.
        nowMillis = 22_000
        relay.onFallbackLocation(
            activeGen,
            LocationSample(
                utcTimeMillis = 22_000,
                elapsedRealtimeNanos = MILLISECONDS.toNanos(22_000),
                latitudeDegrees = 31.2515,
                longitudeDegrees = 121.4100,
                horizontalAccuracyMeters = 80.0,
                sourceKind = LocationSourceKind.NETWORK,
            ),
        )
        assertEquals(2, emitted.size)
        assertEquals(LocationSourceKind.NETWORK, emitted.last().sourceKind)

        // A genuine, plausible GNSS fix cleanly detaches fallback and takes over.
        nowMillis = 23_000
        relay.onPrimaryLocation(
            LocationSample(
                utcTimeMillis = 23_000,
                elapsedRealtimeNanos = MILLISECONDS.toNanos(23_000),
                latitudeDegrees = 31.2520,
                longitudeDegrees = 121.4100,
                horizontalAccuracyMeters = 90.0,
                sourceKind = LocationSourceKind.GNSS,
            ),
        )
        assertEquals(null, attachedGeneration)
        assertEquals(3, emitted.size)
        assertEquals(LocationSourceKind.GNSS, emitted.last().sourceKind)
    }

    @Test
    fun inaccurateNetworkFixDoesNotBecomeJumpReferenceForImplausibleGnss() {
        var nowMillis = 0L
        val emitted = mutableListOf<LocationSample>()
        var attachedGeneration: Long? = null
        val relay = FallbackLocationRelay(
            useFallback = true,
            elapsedRealtimeNanos = { MILLISECONDS.toNanos(nowMillis) },
            onFix = emitted::add,
            onAttachFallback = { gen ->
                attachedGeneration = gen
                true
            },
            onDetachFallback = { attachedGeneration = null },
            onScheduleCheck = {},
            onCancelCheck = {},
            mode = { TransportMode.RAIL },
        )

        nowMillis = 20_000
        relay.onFallbackCheck()
        val activeGen = requireNotNull(attachedGeneration)
        relay.onFallbackLocation(
            activeGen,
            LocationSample(
                utcTimeMillis = 20_000,
                elapsedRealtimeNanos = MILLISECONDS.toNanos(20_000),
                latitudeDegrees = 31.2500,
                longitudeDegrees = 121.4100,
                horizontalAccuracyMeters = 80.0,
                sourceKind = LocationSourceKind.NETWORK,
            ),
        )

        // Coarse network fix exceeding Rail's 1,000 m limit (e.g. ±5,000 m) must NOT become the
        // jump-plausibility reference for subsequent GNSS callbacks.
        nowMillis = 20_500
        relay.onFallbackLocation(
            activeGen,
            LocationSample(
                utcTimeMillis = 20_500,
                elapsedRealtimeNanos = MILLISECONDS.toNanos(20_500),
                latitudeDegrees = 31.2500,
                longitudeDegrees = 121.4100,
                horizontalAccuracyMeters = 5_000.0,
                sourceKind = LocationSourceKind.NETWORK,
            ),
        )

        // A 5 km GNSS jump at ±90 m must still be rejected against the valid ±80 m reference fix.
        nowMillis = 21_000
        relay.onPrimaryLocation(
            LocationSample(
                utcTimeMillis = 21_000,
                elapsedRealtimeNanos = MILLISECONDS.toNanos(21_000),
                latitudeDegrees = 31.2950,
                longitudeDegrees = 121.4100,
                horizontalAccuracyMeters = 90.0,
                sourceKind = LocationSourceKind.GNSS,
            ),
        )
        assertEquals(activeGen, attachedGeneration)
        assertEquals(2, emitted.size)

        // Normal network fallback continues uninterrupted.
        nowMillis = 22_000
        relay.onFallbackLocation(
            activeGen,
            LocationSample(
                utcTimeMillis = 22_000,
                elapsedRealtimeNanos = MILLISECONDS.toNanos(22_000),
                latitudeDegrees = 31.2515,
                longitudeDegrees = 121.4100,
                horizontalAccuracyMeters = 80.0,
                sourceKind = LocationSourceKind.NETWORK,
            ),
        )
        assertEquals(3, emitted.size)
        assertEquals(LocationSourceKind.NETWORK, emitted.last().sourceKind)
    }

    @Test
    fun strongGnssMustPassTheJumpCheckWhileTheNetworkReferenceIsFresh() {
        var nowMillis = 0L
        var attached: Long? = null
        val trip = JourneyAccumulator(TransportMode.RAIL) { MILLISECONDS.toNanos(nowMillis) }
        val relay = FallbackLocationRelay(
            useFallback = true,
            elapsedRealtimeNanos = { MILLISECONDS.toNanos(nowMillis) },
            onFix = { assertTrue(trip.record(it) is FixResult.Accepted) },
            onAttachFallback = {
                attached = it
                true
            },
            onDetachFallback = { attached = null },
            onScheduleCheck = {},
            onCancelCheck = {},
            mode = { TransportMode.RAIL },
        )
        nowMillis = 20_000
        relay.onFallbackCheck()
        val generation = requireNotNull(attached)
        relay.onFallbackLocation(generation, networkSample(nowMillis, 0.0, 80.0))
        nowMillis = 26_000
        relay.onPrimaryLocation(gnssSample(nowMillis, 5.0).copy(longitudeDegrees = 5_000.0 / 111_195.0))
        assertEquals(generation, attached)
        assertEquals(1L, trip.snapshot().acceptedPoints)
        nowMillis = 27_000
        relay.onFallbackLocation(generation, networkSample(nowMillis, 0.001, 80.0))
        assertEquals(2L, trip.snapshot().acceptedPoints)
        assertEquals(1, trip.snapshot().segmentCount)

        // A plausible handoff can start a fresh GNSS segment after the five-second gap.
        nowMillis = 33_000
        relay.onPrimaryLocation(gnssSample(nowMillis, 5.0).copy(longitudeDegrees = 0.002))
        assertEquals(null, attached)
        assertEquals(3L, trip.snapshot().acceptedPoints)
        assertEquals(2, trip.snapshot().segmentCount)

        // Once the network reference expires, it must no longer block reacquisition.
        nowMillis = 38_000
        relay.onFallbackCheck()
        relay.onFallbackLocation(requireNotNull(attached), networkSample(nowMillis, 0.002, 80.0))
        nowMillis = 52_999
        relay.onPrimaryLocation(gnssSample(nowMillis, 5.0).copy(longitudeDegrees = 0.1))
        assertTrue(attached != null)
        nowMillis = 53_000
        relay.onPrimaryLocation(gnssSample(nowMillis, 5.0).copy(longitudeDegrees = 0.1))
        assertEquals(null, attached)
        assertEquals(5L, trip.snapshot().acceptedPoints)
    }

    private fun gnssSample(elapsedMillis: Long, accuracy: Double) = LocationSample(
        utcTimeMillis = elapsedMillis,
        elapsedRealtimeNanos = MILLISECONDS.toNanos(elapsedMillis),
        latitudeDegrees = 0.0,
        longitudeDegrees = 0.0,
        horizontalAccuracyMeters = accuracy,
        sourceKind = LocationSourceKind.GNSS,
    )

    private fun networkSample(elapsedMillis: Long, longitude: Double, accuracy: Double) = LocationSample(
        utcTimeMillis = elapsedMillis,
        elapsedRealtimeNanos = MILLISECONDS.toNanos(elapsedMillis),
        latitudeDegrees = 0.0,
        longitudeDegrees = longitude,
        horizontalAccuracyMeters = accuracy,
        sourceKind = LocationSourceKind.NETWORK,
    )
}
