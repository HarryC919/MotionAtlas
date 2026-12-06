package com.android.motionatlas.ui

import com.android.motionatlas.R
import com.android.motionatlas.domain.TransportMode
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MeasurementFormatTest {
    private val locale = Locale.US

    @Test
    fun metricDistancesSwitchFromMetresToKilometresWithShrinkingPrecision() {
        assertEquals(FormattedMeasurement("0", R.string.unit_m_short), formatDistance(0.0, DistanceUnit.KILOMETER, locale))
        assertEquals(FormattedMeasurement("999", R.string.unit_m_short), formatDistance(999.4, DistanceUnit.KILOMETER, locale))
        assertEquals(FormattedMeasurement("1.24", R.string.unit_km_short), formatDistance(1_240.0, DistanceUnit.KILOMETER, locale))
        assertEquals(FormattedMeasurement("12.4", R.string.unit_km_short), formatDistance(12_400.0, DistanceUnit.KILOMETER, locale))
        assertEquals(FormattedMeasurement("300", R.string.unit_km_short), formatDistance(300_000.0, DistanceUnit.KILOMETER, locale))
        assertEquals(FormattedMeasurement("1,240", R.string.unit_km_short), formatDistance(1_240_000.0, DistanceUnit.KILOMETER, locale))
    }

    @Test
    fun imperialAndNauticalDistancesUseTheirOwnUnits() {
        assertEquals(FormattedMeasurement("328", R.string.unit_ft_short), formatDistance(100.0, DistanceUnit.MILE, locale))
        assertEquals(FormattedMeasurement("1.00", R.string.unit_mi_short), formatDistance(1_609.344, DistanceUnit.MILE, locale))
        assertEquals(FormattedMeasurement("150", R.string.unit_m_short), formatDistance(150.0, DistanceUnit.NAUTICAL_MILE, locale))
        assertEquals(FormattedMeasurement("2.00", R.string.unit_nmi_short), formatDistance(3_704.0, DistanceUnit.NAUTICAL_MILE, locale))
    }

    @Test
    fun distanceUnitFollowsTheSpeedUnit() {
        assertEquals(DistanceUnit.KILOMETER, distanceUnitFor(SpeedUnit.KMH))
        assertEquals(DistanceUnit.KILOMETER, distanceUnitFor(SpeedUnit.MS))
        assertEquals(DistanceUnit.MILE, distanceUnitFor(SpeedUnit.MPH))
        assertEquals(DistanceUnit.NAUTICAL_MILE, distanceUnitFor(SpeedUnit.KN))
        assertEquals(DistanceUnit.MILE, commonDistanceUnit(listOf(SpeedUnit.MPH, SpeedUnit.MPH)))
        assertEquals(DistanceUnit.KILOMETER, commonDistanceUnit(listOf(SpeedUnit.MPH, SpeedUnit.KN)))
    }

    @Test
    fun paceIsMinutesPerKilometreOrMileAndOmittedWhenStill() {
        assertEquals(FormattedMeasurement("6:00", R.string.unit_pace_per_km), formatPace(1_000.0 / 360.0, DistanceUnit.KILOMETER))
        assertEquals(FormattedMeasurement("8:03", R.string.unit_pace_per_mi), formatPace(1_609.344 / 483.0, DistanceUnit.MILE))
        assertNull(formatPace(0.1, DistanceUnit.KILOMETER))
        assertNull(formatPace(null, DistanceUnit.KILOMETER))
        assertTrue(usesPace(TransportMode.ROAD, "walk"))
        assertFalse(usesPace(TransportMode.ROAD, "car"))
    }

    @Test
    fun courseMapsToTheNearestCardinalDirection() {
        assertEquals(R.string.direction_n, cardinalDirection(0.0))
        assertEquals(R.string.direction_n, cardinalDirection(359.0))
        assertEquals(R.string.direction_e, cardinalDirection(90.0))
        assertEquals(R.string.direction_sw, cardinalDirection(225.0))
    }

    @Test
    fun thisYearStartsOnTheFirstOfJanuary() {
        val now = LocalDate.of(2026, 12, 6).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val window = JourneyPeriod.YEAR.window(now, ZoneOffset.UTC)
        assertEquals(LocalDate.of(2026, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), window.sinceUtcMillis)
        assertEquals(now, window.untilUtcMillis)
    }
}
