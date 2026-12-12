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
