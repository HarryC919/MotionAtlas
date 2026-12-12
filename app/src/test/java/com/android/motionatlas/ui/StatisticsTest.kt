package com.android.motionatlas.ui

import com.android.motionatlas.data.JourneyModeTotals
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class StatisticsTest {
    private val zone = ZoneId.of("America/New_York")
    private val all = JourneyWindow(Long.MIN_VALUE, Long.MAX_VALUE)

    @Test
    fun localDayLengthsIncludeBothClockChanges() {
        for ((date, hours) in listOf("2026-03-08" to 23L, "2026-11-01" to 25L)) {
            val day = LocalDate.parse(date)
            val days = monthRanges(YearMonth.from(day), zone, all, day.plusDays(1))
            val range = days.getValue(day.toEpochDay())
            assertEquals(Duration.ofHours(hours).toMillis(), range.last - range.first + 1)
            assertEquals(range.last + 1, days.getValue(day.plusDays(1).toEpochDay()).first)
            assertFalse(days.containsKey(day.plusDays(2).toEpochDay()))
        }
    }

    @Test
    fun partialDaysUseTheExactFilterEndpoints() {
        val today = LocalDate.parse("2026-12-12")
        val now = today.atTime(14, 20).atZone(zone).toInstant().toEpochMilli()
        val window = JourneyPeriod.WEEK.window(now, zone)
        val ranges = monthRanges(YearMonth.from(today), zone, window, today)
        assertEquals(8, ranges.size)
        assertEquals(window.sinceUtcMillis, ranges.values.first().first)
        assertEquals(now - 1, ranges.values.last().last)
        assertEquals(Duration.ofDays(7).toMillis(), ranges.values.sumOf { it.last - it.first + 1 })
    }

    @Test
    fun artworkHasNoWinnerForTiesOrUnmeasuredTrips() {
        val road = JourneyModeTotals("road", 2, null, 2)
        val rail = JourneyModeTotals("rail", 1, 0.0, 0)
        assertNull(distanceLeader(listOf(road, rail)))
        assertNull(distanceLeader(listOf(road.copy(measuredDistanceMeters = 1.0), rail.copy(measuredDistanceMeters = 1.0))))
        val best = rail.copy(measuredDistanceMeters = 1.001)
        assertEquals(best, distanceLeader(listOf(road.copy(measuredDistanceMeters = 1.0), best)))
    }
}
