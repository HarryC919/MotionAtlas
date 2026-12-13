package com.android.motionatlas.ui

import com.android.motionatlas.data.JourneyEntity
import com.android.motionatlas.data.JourneyModeTotals
import com.android.motionatlas.data.JourneySpan
import com.android.motionatlas.data.PassportStamp
import com.android.motionatlas.data.StatisticsSnapshot
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.tracking.JourneySource
import java.io.File
import java.nio.file.Files
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatisticsPosterTest {
    private val zone = ZoneId.of("UTC")

    @Test
    fun summarizeStatisticsTotalsHandlesEmptyMissingAndLargeData() {
        val empty = summarizeStatisticsTotals(emptyList())
        assertEquals(0.0, empty.measuredDistanceMeters)
        assertEquals(0L, empty.journeyCount)
        assertEquals(0L, empty.incompleteCount)
        assertEquals(0L, empty.recordedDurationNanos)
        assertEquals(0.0, empty.longestDistanceMeters)

        val unmeasured = summarizeStatisticsTotals(
            listOf(JourneyModeTotals("air", journeyCount = 2, measuredDistanceMeters = null, incompleteCount = 2, recordedDurationNanos = 1_000L)),
        )
        assertNull(unmeasured.measuredDistanceMeters)
        assertEquals(2L, unmeasured.journeyCount)
        assertEquals(2L, unmeasured.incompleteCount)
        assertNull(unmeasured.longestDistanceMeters)

        val large = summarizeStatisticsTotals(
            listOf(
                JourneyModeTotals("road", 4_500, 125_000_000.0, 12, Duration.ofHours(2_500).toNanos(), 950_000.0),
                JourneyModeTotals("rail", 1_200, 340_000_000.0, 5, Duration.ofHours(1_800).toNanos(), 1_450_000.0),
            ),
        )
        assertEquals(465_000_000.0, requireNotNull(large.measuredDistanceMeters), 0.01)
        assertEquals(5_700L, large.journeyCount)
        assertEquals(17L, large.incompleteCount)
        assertEquals(Duration.ofHours(4_300).toNanos(), large.recordedDurationNanos)
        assertEquals(1_450_000.0, requireNotNull(large.longestDistanceMeters), 0.01)
    }

    @Test
    fun resolveHighlightSelectsExpectedVariant() {
        val splitSnapshot = StatisticsSnapshot(
            totals = listOf(
                JourneyModeTotals("road", 4, 16_620.0, 0, 3_000_000_000L, 11_060.0),
                JourneyModeTotals("rail", 3, 54_300.0, 0, 2_000_000_000L, 47_570.0),
            ),
            stamps = emptyList(),
            span = JourneySpan(null, null),
            longest = null,
            fastest = null,
            duration = null,
        )
        val split = resolveHighlight(splitSnapshot)
        assertTrue(split is HighlightSummary.Split)
        split as HighlightSummary.Split
        assertEquals("road", split.mostModeId)
        assertEquals("rail", split.farModeId)
        assertEquals(70_920.0, split.totalDistanceMeters, 0.01)

        val leaderSnapshot = splitSnapshot.copy(
            totals = listOf(
                JourneyModeTotals("road", 2, 10_000.0, 0),
                JourneyModeTotals("rail", 6, 82_400.0, 0),
            ),
        )
        val leader = resolveHighlight(leaderSnapshot)
        assertTrue(leader is HighlightSummary.Leader)
        leader as HighlightSummary.Leader
        assertEquals("rail", leader.modeId)
        assertEquals(6L, leader.modeCount)
        assertEquals(8L, leader.totalCount)

        val singleMode = splitSnapshot.copy(
            totals = listOf(JourneyModeTotals("road", 3, 16_620.0, 0, longestDistanceMeters = 11_060.0)),
        )
        val single = resolveHighlight(singleMode)
        assertTrue(single is HighlightSummary.SingleMode)

        val firstJourney = JourneyEntity(
            id = "first-rail",
            modeId = "rail",
            subtypeId = "high_speed_rail",
            source = JourneySource.LIVE,
            startedAtUtcMillis = 1_000L,
            checkpointAtUtcMillis = 2_000L,
        )
        val firstSnapshot = splitSnapshot.copy(
            totals = listOf(JourneyModeTotals("rail", 1, 5_000.0, 0)),
            stamps = listOf(PassportStamp("rail", 1, "first-rail", 1_000L)),
            duration = firstJourney,
        )
        assertEquals(HighlightSummary.FirstJourney("rail"), resolveHighlight(firstSnapshot))

        // Tied count and distance should hide Highlights.
        val tieSnapshot = splitSnapshot.copy(
            totals = listOf(
                JourneyModeTotals("road", 2, 10_000.0, 0),
                JourneyModeTotals("rail", 2, 10_000.0, 0),
            ),
        )
        assertNull(resolveHighlight(tieSnapshot))
        assertNull(resolveHighlight(splitSnapshot.copy(totals = emptyList())))
    }

    @Test
    fun formatPosterDateRangeFormatsAllPeriodsAndBoundaries() {
        val now = LocalDate.of(2026, 12, 13).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val dec4 = LocalDate.of(2026, 12, 4).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val dec12 = LocalDate.of(2026, 12, 12).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        val prevYear = LocalDate.of(2025, 11, 20).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()

        assertNull(
            formatPosterDateRange(
                JourneyPeriod.ALL,
                JourneyPeriod.ALL.window(now, zone),
                JourneySpan(null, null),
                now,
                zone,
                Locale.US,
            ),
        )
        assertEquals(
            "Dec 12, 2026",
            formatPosterDateRange(
                JourneyPeriod.ALL,
                JourneyPeriod.ALL.window(now, zone),
                JourneySpan(dec12, dec12),
                now,
                zone,
                Locale.US,
            ),
        )
        assertEquals(
            "Dec 4 – Dec 12, 2026",
            formatPosterDateRange(
                JourneyPeriod.ALL,
                JourneyPeriod.ALL.window(now, zone),
                JourneySpan(dec4, dec12),
                now,
                zone,
                Locale.US,
            ),
        )
        assertEquals(
            "Nov 20, 2025 – Dec 12, 2026",
            formatPosterDateRange(
                JourneyPeriod.ALL,
                JourneyPeriod.ALL.window(now, zone),
                JourneySpan(prevYear, dec12),
                now,
                zone,
                Locale.US,
            ),
        )
        assertEquals(
            "Dec 6 – Dec 13, 2026",
            formatPosterDateRange(
                JourneyPeriod.WEEK,
                JourneyPeriod.WEEK.window(now, zone),
                JourneySpan(null, null),
                now,
                zone,
                Locale.US,
            ),
        )
        assertEquals(
            "Nov 13 – Dec 13, 2026",
            formatPosterDateRange(
                JourneyPeriod.MONTH,
                JourneyPeriod.MONTH.window(now, zone),
                JourneySpan(null, null),
                now,
                zone,
                Locale.US,
            ),
        )
        assertEquals(
            "Jan 1 – Dec 13, 2026",
            formatPosterDateRange(
                JourneyPeriod.YEAR,
                JourneyPeriod.YEAR.window(now, zone),
                JourneySpan(null, null),
                now,
                zone,
                Locale.US,
            ),
        )
    }

    @Test
    fun posterFileNameIsPrivacySafeAndFormattedConsistently() {
        val ts = LocalDate.of(2026, 12, 13).atTime(3, 54, 58).atZone(zone).toInstant().toEpochMilli()
        val name = posterFileName(ts, zone)
        assertEquals("MotionAtlas_Statistics_20261213_035458.png", name)
    }

    @Test
    fun cleanupSharedPosterFilesRemovesExpiredOrphanedAndExcessFiles() {
        val dir = Files.createTempDirectory("motionatlas-poster-cleanup").toFile()
        try {
            val now = 1_700_000_000_000L
            val newest = File(dir, "newest.png").apply { writeBytes(byteArrayOf(1)); setLastModified(now - 1_000L) }
            val second = File(dir, "second.png").apply { writeBytes(byteArrayOf(2)); setLastModified(now - 5_000L) }
            val expired = File(dir, "expired.png").apply { writeBytes(byteArrayOf(3)); setLastModified(now - 7_200_000L) }
            val orphanTmp = File(dir, "staging.png.tmp").apply { writeBytes(byteArrayOf(4)); setLastModified(now) }

            cleanupSharedPosterFiles(dir, nowUtcMillis = now, maxAgeMillis = 3_600_000L, keepLatest = 1)

            assertTrue(newest.exists())
            assertFalse(second.exists())
            assertFalse(expired.exists())
            assertFalse(orphanTmp.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun journeySceneSpecCoversAllModesAndDayNightThemes() {
        val modes = listOf<TransportMode?>(null) + TransportMode.entries
        val daySpecs = modes.map { journeySceneSpec(it, night = false) }
        val nightSpecs = modes.map { journeySceneSpec(it, night = true) }

        daySpecs.forEach { spec ->
            assertTrue(spec.layers.isNotEmpty())
            assertTrue(spec.stars.isEmpty())
        }
        nightSpecs.forEach { spec ->
            assertTrue(spec.layers.isNotEmpty())
            assertEquals(3, spec.stars.size)
        }
        // Each transport mode and neutral horizon must produce distinct path sets.
        assertEquals(5, daySpecs.map { it.layers.map(JourneySceneLayer::pathData) }.distinct().size)
        assertNotEquals(daySpecs.first().celestialColor, nightSpecs.first().celestialColor)
    }

    @Test
    fun resolveCalendarMonthBoundsClampsDefaultToTodayAndEarliest() {
        val today = LocalDate.of(2026, 12, 13)
        val now = today.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val earlier = LocalDate.of(2026, 10, 5).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
        val future = LocalDate.of(2027, 2, 1).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()

        val bounds = resolveCalendarMonthBounds(JourneySpan(earlier, future), now, zone)
        assertEquals(today, bounds.today)
        assertEquals(YearMonth.of(2026, 10), bounds.first)
        assertEquals(YearMonth.of(2026, 12), bounds.last)
        assertEquals(YearMonth.of(2026, 12), bounds.defaultMonth)

        val emptyBounds = resolveCalendarMonthBounds(JourneySpan(null, null), now, zone)
        assertNotNull(emptyBounds)
        assertEquals(YearMonth.of(2026, 12), emptyBounds.defaultMonth)
    }
}
