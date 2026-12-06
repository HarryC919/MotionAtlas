package com.android.motionatlas.ui

import com.android.motionatlas.data.ProfileSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JourneyProfileChartTest {
    @Test
    fun splitsSegmentsAtSegmentBoundariesAndMissingReadings() {
        val samples = listOf(
            ProfileSample(1, 0L, 10.0, 50.0),
            ProfileSample(1, 1_000_000_000L, 20.0, 55.0),
            ProfileSample(1, 2_000_000_000L, null, 60.0),
            ProfileSample(1, 3_000_000_000L, 30.0, 62.0),
            ProfileSample(2, 10_000_000_000L, 80.0, null),
            ProfileSample(2, 11_000_000_000L, 85.0, 70.0),
        )

        val speed = requireNotNull(buildProfileSeries(samples, zeroBaseline = true, minimumSpan = 1.0) { it.speedMetersPerSecond })
        assertEquals(3, speed.segments.size)
        assertEquals(listOf(2, 1, 2), speed.segments.map { it.size })
        assertEquals(10.0, speed.minValue, 1e-6)
        assertEquals(85.0, speed.maxValue, 1e-6)
        assertEquals(0.0, speed.axisMin, 1e-6)
        assertTrue(speed.axisMax > 85.0)
        assertTrue(speed.hasGaps)

        val altitude = requireNotNull(buildProfileSeries(samples, zeroBaseline = false, minimumSpan = 10.0) { it.altitudeMeters })
        assertEquals(2, altitude.segments.size)
        assertEquals(listOf(4, 1), altitude.segments.map { it.size })
        assertEquals(50.0, altitude.minValue, 1e-6)
        assertEquals(70.0, altitude.maxValue, 1e-6)
        assertTrue(altitude.hasGaps)
    }

    @Test
    fun returnsNullWhenAllReadingsAreMissing() {
        val samples = listOf(
            ProfileSample(1, 0L, null, null),
            ProfileSample(1, 1_000_000_000L, null, null),
        )
        assertNull(buildProfileSeries(samples, zeroBaseline = true, minimumSpan = 1.0) { it.speedMetersPerSecond })
        assertNull(buildProfileSeries(samples, zeroBaseline = false, minimumSpan = 10.0) { it.altitudeMeters })
    }

    @Test
    fun flatContinuousReadingsKeepNonZeroAxisSpanWithoutGaps() {
        val samples = listOf(
            ProfileSample(1, 0L, 0.0, 42.0),
            ProfileSample(1, 5_000_000_000L, 0.0, 42.0),
        )
        val altitude = requireNotNull(buildProfileSeries(samples, zeroBaseline = false, minimumSpan = 10.0) { it.altitudeMeters })
        assertEquals(1, altitude.segments.size)
        assertFalse(altitude.hasGaps)
        assertTrue(altitude.axisMax - altitude.axisMin >= 10.0)
    }
}
