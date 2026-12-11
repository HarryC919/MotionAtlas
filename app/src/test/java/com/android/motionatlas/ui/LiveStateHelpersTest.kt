package com.android.motionatlas.ui

import com.android.motionatlas.data.TrackCoordinate
import com.android.motionatlas.domain.FIX_GAP_NANOS
import com.android.motionatlas.domain.JourneyMetrics
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.LocationSourceKind
import com.android.motionatlas.domain.NETWORK_FIX_GAP_NANOS
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.map.LiveMapPosition
import com.android.motionatlas.tracking.LocationAccess
import com.android.motionatlas.tracking.RecordingPhase
import com.android.motionatlas.tracking.RecordingSnapshot
import java.util.concurrent.TimeUnit.SECONDS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveStateHelpersTest {
    @Test
    fun liveRecordedDurationDoesNotResetWhenRecomposedAcrossTabSwitches() {
        val openAt = SECONDS.toNanos(100)
        val snapshot = RecordingSnapshot(
            phase = RecordingPhase.RECORDING,
            metrics = JourneyMetrics(
                mode = TransportMode.RAIL,
                acceptedPoints = 0,
                segmentCount = 0,
                recordedDurationNanos = 0L,
                observedDurationNanos = 0L,
                measuredDistanceMeters = null,
                maxSpeedMetersPerSecond = null,
            ),
            capturedAtElapsedRealtimeNanos = openAt,
        )

        // User switches to Atlas and returns to Live 125 seconds later with no new GPS snapshot;
        // the composable's local fallbackSinceNanos resets to `now`, yet duration must stay 125 s.
        val now = SECONDS.toNanos(225)
        assertEquals(SECONDS.toNanos(125), liveRecordedDurationNanos(snapshot, now, fallbackSinceNanos = now))

        // While paused, duration stops advancing.
        val paused = snapshot.copy(
            phase = RecordingPhase.PAUSED,
            metrics = snapshot.metrics?.copy(recordedDurationNanos = SECONDS.toNanos(125)),
        )
        assertEquals(SECONDS.toNanos(125), liveRecordedDurationNanos(paused, SECONDS.toNanos(300), fallbackSinceNanos = now))
    }

    @Test
    fun liveMapPositionNeverSnapsBackToStartFallbackWhenSignalDropsInTunnel() {
        val startFallback = LocationSample(
            utcTimeMillis = 1_000,
            elapsedRealtimeNanos = SECONDS.toNanos(1),
            latitudeDegrees = 31.2200,
            longitudeDegrees = 121.4400,
            horizontalAccuracyMeters = 30.0,
            sourceKind = LocationSourceKind.NETWORK,
        )
        val tunnelEntryFix = LocationSample(
            utcTimeMillis = 60_000,
            elapsedRealtimeNanos = SECONDS.toNanos(60),
            latitudeDegrees = 31.2500,
            longitudeDegrees = 121.4100,
            horizontalAccuracyMeters = 5.0,
            sourceKind = LocationSourceKind.GNSS,
        )

        // 20 seconds after entering the underground tunnel, the GNSS fix is stale, yet the map must
        // stay at the tunnel entry position instead of snapping back to the trip's starting point.
        val staleNow = SECONDS.toNanos(80)
        val resolved = resolveLiveMapPosition(
            deviceAccess = LocationAccess.PRECISE,
            providerEnabled = true,
            fix = tunnelEntryFix,
            usePreview = false,
            readingAccepted = true,
            latestRecordedSample = tunnelEntryFix,
            lastTrailPoint = TrackCoordinate(1, tunnelEntryFix.latitudeDegrees, tunnelEntryFix.longitudeDegrees),
            lastLivePosition = null,
            mapCenterFallback = startFallback,
            nowElapsedRealtimeNanos = staleNow,
        )
        assertEquals(LiveMapPosition(31.2500, 121.4100, 5.0), resolved)

        // Cold start with no live fixes still uses the initial map-center fallback.
        val coldStart = resolveLiveMapPosition(
            deviceAccess = LocationAccess.PRECISE,
            providerEnabled = true,
            fix = null,
            usePreview = true,
            readingAccepted = true,
            latestRecordedSample = null,
            lastTrailPoint = null,
            lastLivePosition = null,
            mapCenterFallback = startFallback,
            nowElapsedRealtimeNanos = staleNow,
        )
        assertEquals(LiveMapPosition(31.2200, 121.4400, 30.0), coldStart)

        // Missing permission clears the puck.
        assertNull(
            resolveLiveMapPosition(
                deviceAccess = LocationAccess.NONE,
                providerEnabled = true,
                fix = tunnelEntryFix,
                usePreview = false,
                readingAccepted = true,
                latestRecordedSample = tunnelEntryFix,
                lastTrailPoint = null,
                lastLivePosition = null,
                mapCenterFallback = startFallback,
                nowElapsedRealtimeNanos = staleNow,
            ),
        )
    }

    @Test
    fun freshnessAndQualityThresholdsRespectSourceKind() {
        val gnss = LocationSample(1_000, 0L, 31.2, 121.4, horizontalAccuracyMeters = 20.0, sourceKind = LocationSourceKind.GNSS)
        val network = LocationSample(1_000, 0L, 31.2, 121.4, horizontalAccuracyMeters = 80.0, sourceKind = LocationSourceKind.NETWORK)

        assertTrue(gpsFixIsGood(gnss, FIX_GAP_NANOS - 1))
        assertFalse(gpsFixIsFresh(gnss, FIX_GAP_NANOS))

        assertTrue(gpsFixIsGood(network, FIX_GAP_NANOS + 1))
        assertTrue(gpsFixIsGood(network, NETWORK_FIX_GAP_NANOS - 1))
        assertFalse(gpsFixIsFresh(network, NETWORK_FIX_GAP_NANOS))
    }
}
