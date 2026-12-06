package com.android.motionatlas.ui

import com.android.motionatlas.domain.TransportMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeedDisplayTest {
    @Test
    fun everySubtypeHasItsApprovedPhysicalScale() {
        val expected = mapOf(
            TransportMode.ROAD to mapOf(
                "walk" to (12.0 to SpeedUnit.KMH),
                "run" to (24.0 to SpeedUnit.KMH),
                "bicycle" to (60.0 to SpeedUnit.KMH),
                "car" to (240.0 to SpeedUnit.KMH),
                "bus" to (140.0 to SpeedUnit.KMH),
                "other" to (200.0 to SpeedUnit.KMH),
            ),
            TransportMode.RAIL to mapOf(
                "high_speed_rail" to (400.0 to SpeedUnit.KMH),
                "conventional_rail" to (200.0 to SpeedUnit.KMH),
                "metro" to (120.0 to SpeedUnit.KMH),
                "tram" to (100.0 to SpeedUnit.KMH),
                "other" to (240.0 to SpeedUnit.KMH),
            ),
            TransportMode.AIR to mapOf(
                "commercial_flight" to (1200.0 to SpeedUnit.KMH),
                "general_aviation" to (400.0 to SpeedUnit.KMH),
                "other" to (1200.0 to SpeedUnit.KMH),
            ),
            TransportMode.WATER to mapOf(
                "ferry" to (40.0 to SpeedUnit.KN),
                "boat" to (60.0 to SpeedUnit.KN),
                "cruise" to (30.0 to SpeedUnit.KN),
                "other" to (60.0 to SpeedUnit.KN),
            ),
        )

        assertEquals(18, expected.values.sumOf { it.size })
        expected.forEach { (mode, subtypes) ->
            assertEquals(subtypes.keys, transportOptions.getValue(mode).map { it.id }.toSet())
            subtypes.forEach { (subtypeId, scale) ->
                val option = transportOptions.getValue(mode).single { it.id == subtypeId }
                assertEquals("Scale for ${mode.id}/$subtypeId", scale.first, option.gaugeScale.value, 0.0)
                assertEquals("Unit for ${mode.id}/$subtypeId", scale.second, option.gaugeScale.unit)
            }
        }
    }

    @Test
    fun convertsTenMetersPerSecondToEverySupportedUnit() {
        assertEquals(36.0, convertSpeed(10.0, SpeedUnit.KMH), 0.000001)
        assertEquals(10.0, convertSpeed(10.0, SpeedUnit.MS), 0.000001)
        assertEquals(22.36936, convertSpeed(10.0, SpeedUnit.MPH), 0.00001)
        assertEquals(19.43844, convertSpeed(10.0, SpeedUnit.KN), 0.00001)
    }

    @Test
    fun carFractionIsIndependentOfDisplayUnitAndClampsOnlyAtBoundaries() {
        val car = transportOptions.getValue(TransportMode.ROAD).single { it.id == "car" }.gaugeScale
        SpeedUnit.entries.forEach { unit ->
            val halfScale = convertSpeed(120.0 * SpeedUnit.KMH.metersPerSecondPerUnit, unit)
            val fullScale = convertSpeed(240.0 * SpeedUnit.KMH.metersPerSecondPerUnit, unit)
            val aboveScale = convertSpeed(300.0 * SpeedUnit.KMH.metersPerSecondPerUnit, unit)
            assertEquals(0.5f, gaugeFraction(halfScale * unit.metersPerSecondPerUnit, car)!!, 0.0001f)
            assertEquals(1.0f, gaugeFraction(fullScale * unit.metersPerSecondPerUnit, car)!!, 0.0001f)
            assertEquals(1.0f, gaugeFraction(aboveScale * unit.metersPerSecondPerUnit, car)!!, 0.0001f)
        }
        assertNull(gaugeFraction(null, car))
        assertEquals(0.0f, gaugeFraction(-1.0, car)!!, 0.0f)
    }

    @Test
    fun waterScaleUsesExactKnotConversion() {
        val ferry = transportOptions.getValue(TransportMode.WATER).single { it.id == "ferry" }.gaugeScale
        assertEquals(40.0 * 1852.0 / 3600.0, ferry.maximumMetersPerSecond, 0.0000001)
        assertEquals(0.5f, gaugeFraction(20.0 * 1852.0 / 3600.0, ferry)!!, 0.0001f)
    }

    @Test
    fun scaleLabelsUseOneDecimalAtMostWithoutTrailingZeros() {
        val car = transportOptions.getValue(TransportMode.ROAD).single { it.id == "car" }.gaugeScale
        assertEquals("66.7", formatGaugeValue(car.maximumMetersPerSecond, SpeedUnit.MS))
        assertEquals("149.1", formatGaugeValue(car.maximumMetersPerSecond, SpeedUnit.MPH))
        assertEquals("129.6", formatGaugeValue(car.maximumMetersPerSecond, SpeedUnit.KN))
        assertEquals("240", formatGaugeValue(car.maximumMetersPerSecond, SpeedUnit.KMH))
        assertEquals("120", formatGaugeValue(car.maximumMetersPerSecond / 2.0, SpeedUnit.KMH))
        assertEquals("0", formatGaugeValue(0.0, SpeedUnit.KMH))
    }
}
