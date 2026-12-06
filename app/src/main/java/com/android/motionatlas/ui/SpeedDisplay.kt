package com.android.motionatlas.ui

import androidx.annotation.StringRes
import com.android.motionatlas.R
import com.android.motionatlas.domain.TransportMode
import java.util.Locale

internal enum class SpeedUnit(
    @param:StringRes @get:StringRes val shortLabel: Int,
    @param:StringRes @get:StringRes val fullLabel: Int,
    val metersPerSecondPerUnit: Double,
) {
    KMH(R.string.unit_kmh_short, R.string.unit_kmh_full, 1.0 / 3.6),
    MS(R.string.unit_ms_short, R.string.unit_ms_full, 1.0),
    MPH(R.string.unit_mph_short, R.string.unit_mph_full, 0.44704),
    KN(R.string.unit_kn_short, R.string.unit_kn_full, 1852.0 / 3600.0),
}

internal data class GaugeScale(val value: Double, val unit: SpeedUnit) {
    init {
        require(value.isFinite() && value > 0.0)
    }

    val maximumMetersPerSecond: Double
        get() = value * unit.metersPerSecondPerUnit
}

internal fun defaultSpeedUnit(mode: TransportMode): SpeedUnit = when (mode) {
    TransportMode.WATER -> SpeedUnit.KN
    else -> SpeedUnit.KMH
}

internal fun convertSpeed(metersPerSecond: Double, unit: SpeedUnit): Double =
    metersPerSecond / unit.metersPerSecondPerUnit

internal fun gaugeFraction(metersPerSecond: Double?, scale: GaugeScale): Float? {
    if (metersPerSecond == null || !metersPerSecond.isFinite()) return null
    return (metersPerSecond / scale.maximumMetersPerSecond).toFloat().coerceIn(0f, 1f)
}

internal fun formatGaugeValue(metersPerSecond: Double, unit: SpeedUnit): String =
    String.format(Locale.ROOT, "%.1f", convertSpeed(metersPerSecond, unit)).removeSuffix(".0")
