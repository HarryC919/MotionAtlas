package com.android.motionatlas.ui

import com.android.motionatlas.data.PROFILE_POINT_LIMIT
import com.android.motionatlas.data.ProfileRow
import com.android.motionatlas.data.ProfileSample
import com.android.motionatlas.data.downsampleProfile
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

    @Test
    fun downsampling513PointJourneyPreservesSpeedPeakAndAltitudeGap() {
        val rows = (1L..513L).map { seq ->
            ProfileRow(
                sequence = seq,
                segmentOrdinal = 1,
                elapsedRealtimeNanos = seq * 1_000_000_000L,
                speedMetersPerSecond = if (seq == 257L) 22.0 else 10.0,
                altitudeMeters = if (seq == 259L) null else 50.0,
            )
        }
        val sampled = downsampleProfile(totalPoints = rows.size.toLong(), limit = PROFILE_POINT_LIMIT) { emit ->
            rows.chunked(200).forEach(emit)
        }
        assertTrue(sampled.size <= PROFILE_POINT_LIMIT)

        val speed = requireNotNull(buildProfileSeries(sampled, zeroBaseline = true, minimumSpan = 1.0) { it.speedMetersPerSecond })
        assertEquals(22.0, speed.maxValue, 1e-6)
        assertFalse(speed.hasGaps)

        val altitude = requireNotNull(buildProfileSeries(sampled, zeroBaseline = false, minimumSpan = 10.0) { it.altitudeMeters })
        assertEquals(2, altitude.segments.size)
        assertTrue(altitude.hasGaps)
    }

    @Test
    fun downsamplingNeverBridgesMultipleMissingReadingsInsideOneBucket() {
        val rows = (1L..513L).map { seq ->
            ProfileRow(
                sequence = seq,
                segmentOrdinal = 1,
                elapsedRealtimeNanos = seq * 1_000_000_000L,
                speedMetersPerSecond = 12.0,
                altitudeMeters = when (seq) {
                    2L, 4L, 6L -> null
                    3L -> 40.0
                    5L -> 60.0
                    else -> 50.0
                },
            )
        }
        val sampled = downsampleProfile(totalPoints = rows.size.toLong(), limit = PROFILE_POINT_LIMIT) { emit ->
            rows.chunked(256).forEach(emit)
        }
        assertTrue(sampled.size <= PROFILE_POINT_LIMIT)

        // Points 1 (50m), 3 (40m), 5 (60m) and 7+ (50m) are separated by missing readings at 2, 4 and 6.
        val altitude = requireNotNull(buildProfileSeries(sampled, zeroBaseline = false, minimumSpan = 10.0) { it.altitudeMeters })
        assertEquals(4, altitude.segments.size)
        assertEquals(listOf(50.0), altitude.segments[0].map { it.value })
        assertEquals(listOf(40.0), altitude.segments[1].map { it.value })
        assertEquals(listOf(60.0), altitude.segments[2].map { it.value })
        assertEquals(40.0, altitude.minValue, 1e-6)
        assertEquals(60.0, altitude.maxValue, 1e-6)
        assertTrue(altitude.hasGaps)

        // Speed had no missing readings and must remain one continuous curve.
        val speed = requireNotNull(buildProfileSeries(sampled, zeroBaseline = true, minimumSpan = 1.0) { it.speedMetersPerSecond })
        assertEquals(1, speed.segments.size)
        assertFalse(speed.hasGaps)
    }

    @Test
    fun downsamplingBoundsIntermediateMemoryAcross32kFragmentedSegments() {
        val totalPoints = 32_768L
        val pageSize = 512
        var maxRetained = 0
        val sampled = downsampleProfile(
            totalPoints = totalPoints,
            limit = PROFILE_POINT_LIMIT,
            onRetainedCount = { retained -> maxRetained = maxOf(maxRetained, retained) },
        ) { emit ->
            var seq = 1L
            while (seq <= totalPoints) {
                val end = minOf(seq + pageSize - 1, totalPoints)
                val page = (seq..end).map { current ->
                    ProfileRow(
                        sequence = current,
                        segmentOrdinal = ((current - 1L) / 2L).toInt() + 1,
                        elapsedRealtimeNanos = current * 1_000_000_000L,
                        speedMetersPerSecond = if (current == 16_385L) 95.0 else 20.0,
                        altitudeMeters = when (current) {
                            10_001L -> 12.0
                            20_001L -> 185.0
                            else -> 80.0
                        },
                    )
                }
                emit(page)
                seq = end + 1
            }
        }

        assertTrue("Intermediate retained list exceeded limit: $maxRetained", maxRetained <= PROFILE_POINT_LIMIT)
        assertTrue(sampled.size <= PROFILE_POINT_LIMIT)

        val speed = requireNotNull(buildProfileSeries(sampled, zeroBaseline = true, minimumSpan = 1.0) { it.speedMetersPerSecond })
        assertEquals(95.0, speed.maxValue, 1e-6)
        assertTrue(speed.hasGaps)
        // Each segment has at most 2 raw points, so no rendered segment may contain more than 2 points.
        assertTrue(speed.segments.all { it.size <= 2 })

        val altitude = requireNotNull(buildProfileSeries(sampled, zeroBaseline = false, minimumSpan = 10.0) { it.altitudeMeters })
        assertEquals(12.0, altitude.minValue, 1e-6)
        assertEquals(185.0, altitude.maxValue, 1e-6)
        assertTrue(altitude.hasGaps)
        assertTrue(altitude.segments.all { it.size <= 2 })
    }

    @Test
    fun downsamplingCompactsHighSegmentJourneysWithinLimitWhileKeepingExtremaAndGaps() {
        val rows = (1L..1_500L).map { seq ->
            ProfileRow(
                sequence = seq,
                segmentOrdinal = ((seq - 1L) / 15L).toInt() + 1,
                elapsedRealtimeNanos = seq * 1_000_000_000L,
                speedMetersPerSecond = when (seq) {
                    777L -> 95.0
                    888L -> null
                    else -> 20.0
                },
                altitudeMeters = when (seq) {
                    333L -> 12.0
                    999L -> 185.0
                    1_111L -> null
                    else -> 80.0
                },
            )
        }
        val sampled = downsampleProfile(totalPoints = rows.size.toLong(), limit = 128) { emit ->
            rows.chunked(250).forEach(emit)
        }
        assertTrue(sampled.size <= 128)

        val speed = requireNotNull(buildProfileSeries(sampled, zeroBaseline = true, minimumSpan = 1.0) { it.speedMetersPerSecond })
        assertEquals(95.0, speed.maxValue, 1e-6)
        assertTrue(speed.hasGaps)

        val altitude = requireNotNull(buildProfileSeries(sampled, zeroBaseline = false, minimumSpan = 10.0) { it.altitudeMeters })
        assertEquals(12.0, altitude.minValue, 1e-6)
        assertEquals(185.0, altitude.maxValue, 1e-6)
        assertTrue(altitude.hasGaps)
    }
}
