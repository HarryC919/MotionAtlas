package com.android.motionatlas.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.android.motionatlas.R
import com.android.motionatlas.domain.TransportMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** Display-only distance units. Stored distances stay in metres. */
internal enum class DistanceUnit(
    @param:StringRes @get:StringRes val label: Int,
    @param:StringRes @get:StringRes val smallLabel: Int,
    val metersPerUnit: Double,
    val metersPerSmallUnit: Double,
) {
    KILOMETER(R.string.unit_km_short, R.string.unit_m_short, 1_000.0, 1.0),
    MILE(R.string.unit_mi_short, R.string.unit_ft_short, 1_609.344, 0.3048),
    NAUTICAL_MILE(R.string.unit_nmi_short, R.string.unit_m_short, 1_852.0, 1.0),
}

/** The distance unit follows the subtype's speed unit so one trip never mixes unit systems. */
internal fun distanceUnitFor(speedUnit: SpeedUnit): DistanceUnit = when (speedUnit) {
    SpeedUnit.KMH, SpeedUnit.MS -> DistanceUnit.KILOMETER
    SpeedUnit.MPH -> DistanceUnit.MILE
    SpeedUnit.KN -> DistanceUnit.NAUTICAL_MILE
}

/** A shared unit for several subtypes, or kilometres when their preferences disagree. */
internal fun commonDistanceUnit(units: Iterable<SpeedUnit>): DistanceUnit =
    units.map(::distanceUnitFor).distinct().singleOrNull() ?: DistanceUnit.KILOMETER

internal data class FormattedMeasurement(val value: String, @param:StringRes @get:StringRes val unit: Int)

/**
 * Short distances use metres or feet; longer ones use the main unit with precision that shrinks as
 * the value grows (1.24 km, 12.4 km, 124 km, 1,240 km).
 */
internal fun formatDistance(meters: Double, unit: DistanceUnit, locale: Locale = Locale.getDefault()): FormattedMeasurement {
    val magnitude = abs(meters)
    val smallThreshold = if (unit == DistanceUnit.KILOMETER) 1_000.0 else unit.metersPerUnit * 0.1
    if (magnitude < smallThreshold) {
        val small = (meters / unit.metersPerSmallUnit).roundToLong()
        return FormattedMeasurement(String.format(locale, "%,d", small), unit.smallLabel)
    }
    val value = meters / unit.metersPerUnit
    val pattern = when {
        abs(value) < 10.0 -> "%,.2f"
        abs(value) < 100.0 -> "%,.1f"
        else -> "%,.0f"
    }
    return FormattedMeasurement(String.format(locale, pattern, value), unit.label)
}

/** Minutes and seconds per kilometre or mile, or null when the pace is not meaningful. */
internal fun formatPace(metersPerSecond: Double?, unit: DistanceUnit): FormattedMeasurement? {
    if (metersPerSecond == null || !metersPerSecond.isFinite() || metersPerSecond < MIN_PACE_SPEED) return null
    val paceUnit = if (unit == DistanceUnit.MILE) DistanceUnit.MILE else DistanceUnit.KILOMETER
    val seconds = (paceUnit.metersPerUnit / metersPerSecond).roundToLong()
    if (seconds >= MAX_PACE_SECONDS) return null
    return FormattedMeasurement(String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60), paceUnit.paceLabel)
}

private val DistanceUnit.paceLabel: Int
    get() = if (this == DistanceUnit.MILE) R.string.unit_pace_per_mi else R.string.unit_pace_per_km

/** Below 0.5 m/s a pace would read as hours per kilometre, which is noise rather than a pace. */
private const val MIN_PACE_SPEED = 0.5
private const val MAX_PACE_SECONDS = 100L * 60L

internal fun usesPace(mode: TransportMode, subtypeId: String): Boolean =
    mode == TransportMode.ROAD && (subtypeId == "walk" || subtypeId == "run")

internal fun transportModeOf(id: String): TransportMode? = TransportMode.entries.firstOrNull { it.id == id }

@Composable
internal fun measurementText(measurement: FormattedMeasurement): String =
    stringResource(R.string.measurement_value, measurement.value, stringResource(measurement.unit))

@Composable
internal fun distanceText(meters: Double, unit: DistanceUnit): String = measurementText(formatDistance(meters, unit))

/** Cardinal direction for a course in degrees, used next to the numeric value. */
@StringRes
internal fun cardinalDirection(degrees: Double): Int {
    val index = (((degrees % 360.0) + 360.0) % 360.0 / 45.0 + 0.5).toInt() % 8
    return CARDINALS[index]
}

private val CARDINALS = intArrayOf(
    R.string.direction_n,
    R.string.direction_ne,
    R.string.direction_e,
    R.string.direction_se,
    R.string.direction_s,
    R.string.direction_sw,
    R.string.direction_w,
    R.string.direction_nw,
)

/** Signed longitudinal acceleration in SI units (m/s²), avoiding "-0.0". */
internal fun formatAcceleration(
    metersPerSecondSquared: Double,
    locale: Locale = Locale.getDefault(),
): FormattedMeasurement {
    val text = if (abs(metersPerSecondSquared) < 0.05) {
        String.format(locale, "%.1f", 0.0)
    } else {
        String.format(locale, "%+,.1f", metersPerSecondSquared)
    }
    return FormattedMeasurement(text, R.string.unit_mps2_short)
}

internal data class FormattedCoordinate(val degrees: String, @param:StringRes @get:StringRes val hemisphere: Int)

internal fun formatLatitude(latitudeDegrees: Double, locale: Locale = Locale.getDefault()): FormattedCoordinate =
    FormattedCoordinate(
        degrees = String.format(locale, "%.5f", abs(latitudeDegrees)),
        hemisphere = if (latitudeDegrees >= 0.0) R.string.direction_n else R.string.direction_s,
    )

internal fun formatLongitude(longitudeDegrees: Double, locale: Locale = Locale.getDefault()): FormattedCoordinate =
    FormattedCoordinate(
        degrees = String.format(locale, "%.5f", abs(longitudeDegrees)),
        hemisphere = if (longitudeDegrees >= 0.0) R.string.direction_e else R.string.direction_w,
    )

@Composable
internal fun coordinateText(coordinate: FormattedCoordinate): String =
    stringResource(R.string.location_coordinate_value, coordinate.degrees, stringResource(coordinate.hemisphere))
